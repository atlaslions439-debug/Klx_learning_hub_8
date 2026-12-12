package pt.klx.learninghub.audit;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pt.klx.learninghub.compliance.ComplianceEngine.EmployeeResult;
import pt.klx.learninghub.compliance.ComplianceEngine.Obligation;
import pt.klx.learninghub.compliance.ComplianceService;
import pt.klx.learninghub.org.ScopeResolver;
import pt.klx.learninghub.shared.api.ApiException;
import pt.klx.learninghub.shared.model.Model.Employee;
import pt.klx.learninghub.shared.model.Snapshot;
import pt.klx.learninghub.shared.model.SnapshotService;
import pt.klx.learninghub.shared.security.AppRole;
import pt.klx.learninghub.shared.security.CurrentUser;
import pt.klx.learninghub.shared.util.Csv;
import pt.klx.learninghub.shared.util.Parse;

/** Audit history and scoped exports (FD §2.14, AT14). */
@RestController
@RequestMapping("/api/v1")
public class AuditController {

    public record AuditRow(long id, String occurredAt, String actor, String actorRole, String action, String entityType,
                           String entityId, Long subjectEmployeeId, String sourceFile, Integer sourceRow,
                           String before, String after, String details) {
    }

    private final JdbcTemplate jdbc;
    private final SnapshotService snapshots;
    private final ScopeResolver scope;
    private final ComplianceService compliance;
    private final AuditService audit;

    public AuditController(JdbcTemplate jdbc, SnapshotService snapshots, ScopeResolver scope,
                           ComplianceService compliance, AuditService audit) {
        this.jdbc = jdbc;
        this.snapshots = snapshots;
        this.scope = scope;
        this.compliance = compliance;
        this.audit = audit;
    }

    /**
     * Training: whole trail (filterable). Manager: events about their direct reports and their own actions.
     * Employee: events about themselves. Finance: their own actions.
     */
    @GetMapping("/audit")
    public List<AuditRow> audit(@RequestParam(required = false) String action,
                                @RequestParam(required = false) String entityType,
                                @RequestParam(required = false) String entityId,
                                @RequestParam(required = false) Long subject,
                                @RequestParam(defaultValue = "200") int limit) {
        CurrentUser u = CurrentUser.get();
        Snapshot s = snapshots.get();
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>();
        switch (u.role()) {
            case TRAINING -> { }
            case MANAGER -> {
                List<Long> reports = new ArrayList<>(s.directReportsOf(u.employeeId()));
                where.append(" AND (actor = ? OR subject_employee_id = ANY (?))");
                args.add(u.actor());
                args.add(reports.toArray(new Long[0]));
            }
            case EMPLOYEE -> {
                where.append(" AND (subject_employee_id = ? OR (actor = ? AND actor_role = 'EMPLOYEE'))");
                args.add(u.employeeId());
                args.add(u.actor());
            }
            case FINANCE -> {
                where.append(" AND actor = ? AND actor_role = 'FINANCE'");
                args.add(u.actor());
            }
        }
        if (subject != null) {
            scope.requireInScope(u, s, subject);
            where.append(" AND subject_employee_id = ?");
            args.add(subject);
        }
        if (Parse.text(action) != null) {
            where.append(" AND action = ?");
            args.add(action);
        }
        if (Parse.text(entityType) != null) {
            where.append(" AND entity_type = ?");
            args.add(entityType);
        }
        if (Parse.text(entityId) != null) {
            where.append(" AND entity_id = ?");
            args.add(entityId);
        }
        args.add(Math.min(Math.max(limit, 1), 1000));
        return jdbc.query("""
            SELECT id, occurred_at, actor, actor_role, action, entity_type, entity_id, subject_employee_id, source_file,
              source_row, before_value::text, after_value::text, details::text FROM audit_event""" + where
                + " ORDER BY id DESC LIMIT ?",
            (rs, i) -> new AuditRow(rs.getLong(1), rs.getTimestamp(2).toInstant().toString(), rs.getString(3),
                rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7),
                rs.getObject(8) == null ? null : rs.getLong(8), rs.getString(9),
                rs.getObject(10) == null ? null : rs.getInt(10), rs.getString(11), rs.getString(12), rs.getString(13)),
            args.toArray());
    }

    /**
     * Compliance export limited to the caller's scope, with minimal personal data: internal id, BU, category,
     * obligation and state; no e-mail, birth date or free text. CSV cells are protected against formula injection.
     */
    @GetMapping("/exports/compliance.csv")
    public ResponseEntity<byte[]> exportCompliance() {
        CurrentUser u = CurrentUser.get();
        u.require(AppRole.EMPLOYEE, AppRole.MANAGER, AppRole.TRAINING);
        Snapshot s = snapshots.get();
        ScopeResolver.Scope sc = scope.peopleScope(u, s);
        List<List<String>> rows = new ArrayList<>();
        for (EmployeeResult r : compliance.result().employees().values()) {
            if (!sc.contains(r.employeeId())) {
                continue;
            }
            Employee e = s.employees.get(r.employeeId());
            if (r.obligations().isEmpty()) {
                rows.add(List.of(String.valueOf(e.id()), Parse.nz(e.code()), r.buBucket(), e.category(), r.status(),
                    "", "", "", "", "", ""));
            }
            for (Obligation o : r.obligations()) {
                rows.add(List.of(String.valueOf(e.id()), Parse.nz(e.code()), r.buBucket(), e.category(), r.status(),
                    o.kind(), Parse.nz(o.courseId() != null ? o.courseId() : o.certificationId()),
                    o.targetDate() == null ? "" : o.targetDate().toString(),
                    o.completionDate() == null ? "" : o.completionDate().toString(), Parse.nz(o.trainingStatus()), o.state()));
            }
        }
        byte[] csv = Csv.write(List.of("EmployeeId", "Code", "BU", "Category", "EmployeeStatus", "ObligationKind",
            "CourseOrCertification", "TargetOrExpiry", "Completion", "TrainingStatus", "ObligationState"), rows, ',');
        audit.record(new AuditService.Entry(u.actor(), u.role().name(), "EXPORT_COMPLIANCE", "export", "compliance.csv",
            null, null, null, null, null, Map.of("rows", rows.size(), "referenceDate", compliance.result().referenceDate().toString())));
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"compliance.csv\"")
            .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8)).body(csv);
    }

    @GetMapping("/exports/learning.csv")
    public ResponseEntity<byte[]> exportLearning() {
        CurrentUser u = CurrentUser.get();
        u.require(AppRole.EMPLOYEE, AppRole.MANAGER, AppRole.TRAINING);
        Snapshot s = snapshots.get();
        ScopeResolver.Scope sc = scope.peopleScope(u, s);
        List<List<String>> rows = new ArrayList<>();
        s.activities.stream().filter(a -> a.employeeId() != null && sc.contains(a.employeeId())).forEach(a -> rows.add(List.of(
            String.valueOf(a.employeeId()), a.provider(), Parse.nz(a.contentId()), Parse.nz(a.courseId()),
            a.activityDate() == null ? "" : a.activityDate().toString(),
            a.completionDate() == null ? "" : a.completionDate().toString(), String.valueOf(a.completed()),
            a.progress() == null ? "" : a.progress().toPlainString(), a.hours() == null ? "" : a.hours().toPlainString(),
            a.sourceFile(), String.valueOf(a.sourceRow()))));
        byte[] csv = Csv.write(List.of("EmployeeId", "Provider", "ContentId", "CourseId", "ActivityDate", "CompletionDate",
            "Completed", "ProgressPercent", "ObservedHours", "SourceFile", "SourceRow"), rows, ',');
        audit.record(new AuditService.Entry(u.actor(), u.role().name(), "EXPORT_LEARNING", "export", "learning.csv",
            null, null, null, null, null, Map.of("rows", rows.size())));
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"learning.csv\"")
            .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8)).body(csv);
    }

    @GetMapping("/imports")
    public List<Map<String, Object>> imports() {
        CurrentUser.get().require(AppRole.TRAINING);
        return jdbc.queryForList("SELECT * FROM import_batch ORDER BY id DESC");
    }

    @GetMapping("/imports/diagnostics")
    public List<Map<String, Object>> diagnostics(@RequestParam(required = false) Long batchId,
                                                 @RequestParam(required = false) String code,
                                                 @RequestParam(defaultValue = "500") int limit) {
        CurrentUser.get().require(AppRole.TRAINING);
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>();
        if (batchId != null) {
            where.append(" AND batch_id = ?");
            args.add(batchId);
        }
        if (Parse.text(code) != null) {
            where.append(" AND code = ?");
            args.add(code);
        }
        args.add(Math.min(Math.max(limit, 1), 5000));
        return jdbc.queryForList("SELECT * FROM import_diagnostic" + where + " ORDER BY id LIMIT ?", args.toArray());
    }

    @GetMapping("/imports/diagnostics/summary")
    public List<Map<String, Object>> diagnosticSummary() {
        CurrentUser.get().require(AppRole.TRAINING);
        return jdbc.queryForList("""
            SELECT source_file, severity, code, count(*) AS count FROM import_diagnostic
            GROUP BY source_file, severity, code ORDER BY count(*) DESC""");
    }

    static void denyUnless(boolean ok) {
        if (!ok) {
            throw ApiException.forbidden();
        }
    }
}
