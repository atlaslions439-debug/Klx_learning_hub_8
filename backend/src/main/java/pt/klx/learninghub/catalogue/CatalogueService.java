package pt.klx.learninghub.catalogue;

import java.math.BigDecimal;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.klx.learninghub.audit.AuditService;
import pt.klx.learninghub.shared.DataVersion;
import pt.klx.learninghub.shared.api.ApiException;
import pt.klx.learninghub.shared.util.Parse;

/** Training catalogue (FD §2.10, AT10): create, edit, search, filter, deactivate (never delete). */
@Service
public class CatalogueService {

    public record CourseDto(String courseId, String provider, String providerContentId, String title,
                            String description, String category, BigDecimal durationHours, BigDecimal costEur,
                            boolean active, String externalUrl, int version, long openMandatoryObligations) {
    }

    public record CourseInput(String title, String description, String category, BigDecimal durationHours,
                              BigDecimal costEur, String provider, String externalUrl) {
    }

    public record Page<T>(List<T> items, long total, int page, int size) {
    }

    private static final String SELECT = """
        SELECT c.*, (SELECT count(*) FROM assignment a WHERE a.course_id = c.course_id
                     AND a.assignment_type = 'MANDATORY') AS mandatory_count FROM course c""";

    private final JdbcTemplate jdbc;
    private final AuditService audit;
    private final DataVersion version;

    public CatalogueService(JdbcTemplate jdbc, AuditService audit, DataVersion version) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.version = version;
    }

    public Page<CourseDto> search(String q, String category, String provider, Boolean active, Boolean free,
                                  int page, int size) {
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> args = new ArrayList<>();
        String text = Parse.text(q);
        if (text != null) {
            where.append(" AND (c.title ILIKE ? OR c.description ILIKE ? OR c.course_id ILIKE ? OR c.category ILIKE ?)");
            String like = "%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            args.add(like);
            args.add(like);
            args.add(like);
            args.add(like);
        }
        if (Parse.text(category) != null) {
            where.append(" AND c.category = ?");
            args.add(category.trim());
        }
        if (Parse.text(provider) != null) {
            where.append(" AND c.provider = ?");
            args.add(provider.trim());
        }
        if (active != null) {
            where.append(" AND c.active = ?");
            args.add(active);
        }
        if (free != null) {
            where.append(free ? " AND c.cost_eur = 0" : " AND c.cost_eur > 0");
        }
        long total = jdbc.queryForObject("SELECT count(*) FROM course c" + where, Long.class, args.toArray());
        int sz = Math.min(Math.max(size, 1), 100);
        int pg = Math.max(page, 0);
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(sz);
        pageArgs.add((long) pg * sz);
        List<CourseDto> items = jdbc.query(SELECT + where + " ORDER BY c.title, c.course_id LIMIT ? OFFSET ?",
            (rs, i) -> map(rs), pageArgs.toArray());
        return new Page<>(items, total, pg, sz);
    }

    public CourseDto get(String id) {
        List<CourseDto> l = jdbc.query(SELECT + " WHERE c.course_id = ?", (rs, i) -> map(rs), id);
        if (l.isEmpty()) {
            throw ApiException.notFound("Course");
        }
        return l.get(0);
    }

    public List<String> categories() {
        return jdbc.queryForList("SELECT DISTINCT category FROM course WHERE category IS NOT NULL ORDER BY 1", String.class);
    }

    public List<String> providers() {
        return jdbc.queryForList("SELECT DISTINCT provider FROM course ORDER BY 1", String.class);
    }

    @Transactional
    public CourseDto create(CourseInput in, String actor, String role) {
        validate(in, true);
        String id = "C" + jdbc.queryForObject("SELECT nextval('course_seq')", Long.class);
        jdbc.update("""
            INSERT INTO course (course_id, provider, title, description, category, duration_hours, cost_eur, active,
              external_url, url_provenance) VALUES (?,?,?,?,?,?,?,true,?, 'Entered by Training')""",
            id, in.provider().trim(), in.title().trim(), Parse.text(in.description()), Parse.text(in.category()),
            in.durationHours(), in.costEur(), in.externalUrl().trim());
        CourseDto c = get(id);
        audit.record(actor, role, "COURSE_CREATED", "course", id, null, null, c);
        version.bump();
        return c;
    }

    @Transactional
    public CourseDto update(String id, CourseInput in, int expectedVersion, String actor, String role) {
        CourseDto before = get(id);
        validate(in, before.active());
        int n = jdbc.update("""
            UPDATE course SET title=?, description=?, category=?, duration_hours=?, cost_eur=?, provider=?,
              external_url=?, updated_at=now(), version=version+1 WHERE course_id=? AND version=?""",
            in.title().trim(), Parse.text(in.description()), Parse.text(in.category()), in.durationHours(),
            in.costEur(), in.provider().trim(), Parse.text(in.externalUrl()), id, expectedVersion);
        if (n == 0) {
            throw ApiException.conflict("course.staleVersion", "The course was changed by someone else; reload it");
        }
        CourseDto after = get(id);
        audit.record(actor, role, "COURSE_UPDATED", "course", id, null, before, after);
        version.bump();
        return after;
    }

    /**
     * Blocks new enrolments and assignments. Existing mandatory obligations keep their target dates,
     * compliance impact and history, and can still be completed.
     */
    @Transactional
    public CourseDto setActive(String id, boolean active, String actor, String role) {
        CourseDto before = get(id);
        if (active && (Parse.text(before.provider()) == null || Parse.text(before.externalUrl()) == null)) {
            throw ApiException.invalid("course.activeNeedsProviderAndUrl", "An active course needs a provider and URL");
        }
        jdbc.update("UPDATE course SET active = ?, updated_at = now(), version = version + 1 WHERE course_id = ?", active, id);
        CourseDto after = get(id);
        audit.record(actor, role, active ? "COURSE_ACTIVATED" : "COURSE_DEACTIVATED", "course", id, null,
            Map.of("active", before.active()), Map.of("active", active));
        version.bump();
        return after;
    }

    private static void validate(CourseInput in, boolean active) {
        if (Parse.text(in.title()) == null) {
            throw ApiException.invalid("course.titleRequired", "Title is required");
        }
        if (in.durationHours() != null && in.durationHours().signum() < 0) {
            throw ApiException.invalid("course.durationInvalid", "Duration cannot be negative");
        }
        if (in.costEur() == null || in.costEur().signum() < 0) {
            throw ApiException.invalid("course.costInvalid", "Cost in EUR is required and cannot be negative");
        }
        if (active && (Parse.text(in.provider()) == null || Parse.text(in.externalUrl()) == null)) {
            throw ApiException.invalid("course.activeNeedsProviderAndUrl", "An active course needs a provider and URL");
        }
        String url = Parse.text(in.externalUrl());
        if (url != null) {
            try {
                URI u = URI.create(url);
                if (!"https".equalsIgnoreCase(u.getScheme()) && !"http".equalsIgnoreCase(u.getScheme()) || u.getHost() == null) {
                    throw new IllegalArgumentException();
                }
            } catch (IllegalArgumentException e) {
                throw ApiException.invalid("course.urlInvalid", "The URL must be an http(s) address");
            }
        }
    }

    private static CourseDto map(java.sql.ResultSet rs) throws java.sql.SQLException {
        return new CourseDto(rs.getString("course_id"), rs.getString("provider"), rs.getString("provider_content_id"),
            rs.getString("title"), rs.getString("description"), rs.getString("category"),
            rs.getBigDecimal("duration_hours"), rs.getBigDecimal("cost_eur"), rs.getBoolean("active"),
            rs.getString("external_url"), rs.getInt("version"), rs.getLong("mandatory_count"));
    }
}
