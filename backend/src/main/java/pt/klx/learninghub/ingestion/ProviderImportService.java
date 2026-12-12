package pt.klx.learninghub.ingestion;

import java.math.BigDecimal;
import java.math.MathContext;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.klx.learninghub.audit.AuditService;
import pt.klx.learninghub.org.IdentityResolver;
import pt.klx.learninghub.org.IdentityResolver.Resolution;
import pt.klx.learninghub.shared.DataVersion;
import pt.klx.learninghub.shared.api.ApiException;
import pt.klx.learninghub.shared.util.Parse;

/**
 * Imports the three provider extracts and the supplementary activity file (FD §2.2, AT02).
 * Idempotent: each row gets a key from its content plus its occurrence number, so a repeated import of the
 * same rows adds nothing while genuine repeated attempts are kept. Unmatched identities stay in diagnostics.
 */
@Service
public class ProviderImportService {

    public enum Provider { IFCAM, LinkedIn, Pluralsight, Supplementary }

    public record ImportResult(long batchId, String provider, String fileName, int read, int created, int duplicates,
                               int unresolved, int rejected, int missingHours) {
    }

    private record Normalized(String email, String contentId, String contentName, String courseId,
                              LocalDate regStart, LocalDate regEnd, LocalDate completion, boolean completed,
                              BigDecimal progress, BigDecimal hours, BigDecimal estimated, LocalDate activityDate,
                              String requestId, String raw) {
    }

    private final JdbcTemplate jdbc;
    private final IdentityResolver identity;
    private final AuditService audit;
    private final DataVersion version;

    public ProviderImportService(JdbcTemplate jdbc, IdentityResolver identity, AuditService audit, DataVersion version) {
        this.jdbc = jdbc;
        this.identity = identity;
        this.audit = audit;
        this.version = version;
    }

    /** Detects the provider from the header row, so a file cannot be imported with the wrong parser. */
    public static Provider detect(byte[] bytes) {
        String head = new String(bytes, 0, Math.min(bytes.length, 2000), StandardCharsets.UTF_8);
        if (head.contains("Grouping code") && head.contains("Temps passé (min)")) {
            return Provider.IFCAM;
        }
        if (head.contains("Hours Viewed") && head.contains("Content ID")) {
            return Provider.LinkedIn;
        }
        if (head.contains("CompletionPercentage") && head.contains("TotalHours")) {
            return Provider.Pluralsight;
        }
        if (head.contains("ActivityID") && head.contains("ProgressPercent")) {
            return Provider.Supplementary;
        }
        throw ApiException.invalid("import.unknownFormat", "The file is not a supported provider extract");
    }

    @Transactional
    public ImportResult importFile(String fileName, byte[] bytes, String actor, String role) {
        Provider provider = detect(bytes);
        Tabular.Table table = Tabular.csv(bytes, provider == Provider.IFCAM ? ';' : ',');
        String hash = sha256(bytes);
        Long batchId = jdbc.queryForObject(
            "INSERT INTO import_batch (provider, file_name, content_hash, actor) VALUES (?,?,?,?) RETURNING id",
            Long.class, provider.name(), fileName, hash, actor);

        Map<String, String> courseByContent = new HashMap<>();
        jdbc.query("SELECT provider, provider_content_id, course_id FROM course WHERE provider_content_id IS NOT NULL",
            rs -> {
                courseByContent.put(rs.getString(1) + "|" + rs.getString(2), rs.getString(3));
            });
        Set<String> courseIds = new HashSet<>(jdbc.queryForList("SELECT course_id FROM course", String.class));
        Set<String> existing = new HashSet<>(jdbc.queryForList(
            "SELECT source_key FROM learning_activity WHERE provider = ?", String.class, provider.name()));
        IdentityResolver.Index index = identity.index();

        Map<String, Integer> occurrences = new HashMap<>();
        List<Object[]> inserts = new ArrayList<>();
        List<Object[]> diags = new ArrayList<>();
        int read = 0;
        int dup = 0;
        int unresolved = 0;
        int rejected = 0;
        int missingHours = 0;
        int missingDate = 0;
        for (Tabular.Row_ row : table.rows()) {
            read++;
            Normalized n;
            try {
                n = normalize(provider, row, courseByContent, courseIds);
            } catch (RejectedRow e) {
                rejected++;
                diags.add(new Object[] {batchId, fileName, row.row(), "ERROR", e.code, e.getMessage(), null});
                continue;
            }
            String base = sha256(n.raw().getBytes(StandardCharsets.UTF_8));
            int occ = occurrences.merge(base, 1, Integer::sum);
            String key = base + "#" + occ;
            if (existing.contains(key)) {
                dup++;
                continue;
            }
            Resolution r = index.resolve(n.email());
            if (r.status() != IdentityResolver.Status.RESOLVED) {
                unresolved++;
                diags.add(new Object[] {batchId, fileName, row.row(), "WARNING", "IDENTITY_" + r.status().name(),
                    "Row kept in provider history; excluded from employee KPIs until resolved", Parse.email(n.email())});
            }
            if (n.hours() == null) {
                missingHours++;
            }
            if (n.activityDate() == null) {
                missingDate++;
            }
            inserts.add(new Object[] {provider.name(), key, batchId, fileName, row.row(), Parse.email(n.email()),
                r.employeeId(), r.status().name(), n.contentId(), n.contentName(), n.courseId(), n.regStart(),
                n.regEnd(), n.completion(), n.completed(), n.progress(), n.hours(), n.estimated(), n.activityDate(),
                n.requestId()});
        }
        jdbc.batchUpdate("""
            INSERT INTO learning_activity (provider, source_key, batch_id, source_file, source_row, source_email,
              employee_id, identity_status, content_id, content_name, course_id, registration_start, registration_end,
              completion_date, completed, progress, hours, estimated_hours, activity_date, request_id)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)""", inserts);
        if (missingHours > 0) {
            diags.add(new Object[] {batchId, fileName, null, "INFO", "MISSING_HOURS",
                missingHours + " rows have no observed hours; they stay missing, not zero", null});
        }
        if (missingDate > 0) {
            diags.add(new Object[] {batchId, fileName, null, "INFO", "MISSING_ACTIVITY_DATE",
                missingDate + " rows have no activity date and are excluded from interval totals", null});
        }
        jdbc.batchUpdate("""
            INSERT INTO import_diagnostic (batch_id, source_file, source_row, severity, code, message, subject)
            VALUES (?,?,?,?,?,?,?)""", diags);
        jdbc.update("""
            UPDATE import_batch SET rows_read=?, rows_new=?, rows_duplicate=?, rows_unresolved=?, rows_rejected=?
            WHERE id=?""", read, inserts.size(), dup, unresolved, rejected, batchId);
        audit.record(new AuditService.Entry(actor, role, "IMPORT", "import_batch", String.valueOf(batchId), null,
            fileName, null, null, null, Map.of("provider", provider.name(), "read", read, "new", inserts.size(),
                "duplicates", dup, "unresolved", unresolved, "rejected", rejected, "sha256", hash)));
        version.bump();
        return new ImportResult(batchId, provider.name(), fileName, read, inserts.size(), dup, unresolved, rejected,
            missingHours);
    }

    private static Normalized normalize(Provider p, Tabular.Row_ r, Map<String, String> courseByContent,
                                        Set<String> courseIds) {
        String raw = String.join("\u001f", r.values().values());
        switch (p) {
            case IFCAM -> {
                String email = first(r.get("Email address"), r.get("ID"));
                String content = Parse.text(r.get("Grouping code"));
                LocalDate completion = Parse.date(first(r.get("Date de la première complétude"), r.get("1ère complétude")));
                BigDecimal minutes = Parse.decimal(r.get("Temps passé (min)"));
                BigDecimal est = Parse.decimal(r.get("Durée estimée (en minutes)"));
                LocalDate regStart = Parse.date(r.get("Start of registration"));
                LocalDate lastAccess = Parse.date(r.get("Dernier accès"));
                return new Normalized(email, content, Parse.text(r.get("Formation")),
                    courseByContent.get("IFCAM|" + content), regStart, Parse.date(r.get("End of registration")),
                    completion, completion != null, Parse.decimal(r.get("Progression %")), div60(minutes), div60(est),
                    firstDate(lastAccess, completion, regStart), null, raw);
            }
            case LinkedIn -> {
                String content = Parse.text(r.get("Content ID"));
                BigDecimal progress = Parse.decimal(r.get("Percent Completed"));
                LocalDate completedAt = Parse.date(r.get("Completed At (PST/PDT)"));
                LocalDate lastViewed = Parse.date(r.get("Last Viewed During Time Range (PST/PDT)"));
                LocalDate started = Parse.date(r.get("Started (PST/PDT)"));
                boolean done = completedAt != null || (progress != null && progress.compareTo(BigDecimal.valueOf(100)) >= 0);
                LocalDate completion = completedAt != null ? completedAt : (done ? firstDate(lastViewed, started) : null);
                return new Normalized(r.get("Email"), content, Parse.text(r.get("Content Name")),
                    courseByContent.get("LinkedIn|" + content), started, null, completion, done, progress,
                    Parse.hours(r.get("Hours Viewed (LinkedIn Learning and Organization Content Only)")), null,
                    firstDate(lastViewed, completedAt, started), null, raw);
            }
            case Pluralsight -> {
                String content = Parse.text(r.get("ContentId"));
                BigDecimal fraction = Parse.decimal(r.get("CompletionPercentage"));
                if (fraction != null && (fraction.signum() < 0 || fraction.compareTo(BigDecimal.ONE) > 0)) {
                    throw new RejectedRow("OUT_OF_RANGE_COMPLETION", "CompletionPercentage outside 0-1: " + fraction);
                }
                LocalDate lastView = Parse.date(r.get("LastViewDate"));
                boolean done = fraction != null && fraction.compareTo(BigDecimal.ONE) == 0;
                return new Normalized(r.get("Email"), content, Parse.text(r.get("ContentName")),
                    courseByContent.get("Pluralsight|" + content), Parse.date(r.get("StartDate")), null,
                    done ? lastView : null, done, fraction == null ? null : fraction.multiply(BigDecimal.valueOf(100)),
                    Parse.decimal(r.get("TotalHours")), Parse.decimal(r.get("ContentDuration")), lastView, null, raw);
            }
            default -> {
                String courseId = Parse.text(r.get("CourseID"));
                BigDecimal progress = Parse.decimal(r.get("ProgressPercent"));
                if (progress != null && (progress.signum() < 0 || progress.compareTo(BigDecimal.valueOf(100)) > 0)) {
                    throw new RejectedRow("OUT_OF_RANGE_PROGRESS", "ProgressPercent outside 0-100: " + progress);
                }
                LocalDate completion = Parse.date(r.get("CompletionDate"));
                LocalDate activity = Parse.date(r.get("ActivityDate"));
                boolean done = completion != null || (progress != null && progress.compareTo(BigDecimal.valueOf(100)) >= 0);
                return new Normalized(r.get("EmployeeEmail"),
                    Parse.nz(r.get("Provider")).trim() + "|" + Parse.nz(r.get("ProviderContentID")).trim(),
                    null, courseIds.contains(courseId) ? courseId : null, null, null,
                    completion != null ? completion : (done ? activity : null), done, progress,
                    Parse.decimal(r.get("Hours")), null, activity, Parse.text(r.get("RequestID")), raw);
            }
        }
    }

    private static BigDecimal div60(BigDecimal minutes) {
        return minutes == null ? null : minutes.divide(BigDecimal.valueOf(60), MathContext.DECIMAL64);
    }

    private static String first(String a, String b) {
        return Parse.text(a) != null ? a : b;
    }

    private static LocalDate firstDate(LocalDate... dates) {
        for (LocalDate d : dates) {
            if (d != null) {
                return d;
            }
        }
        return null;
    }

    static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static final class RejectedRow extends RuntimeException {
        private final String code;

        RejectedRow(String code, String message) {
            super(message);
            this.code = code;
        }
    }
}
