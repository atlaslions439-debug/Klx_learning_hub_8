package pt.klx.learninghub.assignment;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.klx.learninghub.audit.AuditService;
import pt.klx.learninghub.config.ConfigService;
import pt.klx.learninghub.notification.NotificationService;
import pt.klx.learninghub.org.ScopeResolver;
import pt.klx.learninghub.shared.DataVersion;
import pt.klx.learninghub.shared.api.ApiException;
import pt.klx.learninghub.shared.model.Model.Course;
import pt.klx.learninghub.shared.model.Model.Employee;
import pt.klx.learninghub.shared.model.Snapshot;
import pt.klx.learninghub.shared.model.SnapshotService;
import pt.klx.learninghub.shared.security.AppRole;
import pt.klx.learninghub.shared.security.CurrentUser;
import pt.klx.learninghub.shared.util.Parse;

/**
 * Mandatory assignments, recommendations and voluntary enrolment (FD §2.1, AT01).
 * Only mandatory assignments create obligations; recommendations and enrolments stay visible outside compliance.
 */
@Service
public class AssignmentService {

    /** Bulk target: explicit people and/or every active person matching BU, team or role. */
    public record Target(List<Long> employeeIds, String businessUnit, String team, String role) {
    }

    public record BulkResult(String batchRef, int created, int skippedExisting, List<Long> employeeIds) {
    }

    private final JdbcTemplate jdbc;
    private final SnapshotService snapshots;
    private final ScopeResolver scope;
    private final ConfigService config;
    private final NotificationService notifications;
    private final AuditService audit;
    private final DataVersion version;

    public AssignmentService(JdbcTemplate jdbc, SnapshotService snapshots, ScopeResolver scope, ConfigService config,
                             NotificationService notifications, AuditService audit, DataVersion version) {
        this.jdbc = jdbc;
        this.snapshots = snapshots;
        this.scope = scope;
        this.config = config;
        this.notifications = notifications;
        this.audit = audit;
        this.version = version;
    }

    /** Training: anyone (individually or in bulk). Manager: own direct reports only. */
    @Transactional
    public BulkResult assignMandatory(CurrentUser u, String courseId, LocalDate targetDate, Target target) {
        u.require(AppRole.TRAINING, AppRole.MANAGER);
        if (targetDate == null) {
            throw ApiException.invalid("assignment.targetDateRequired", "A mandatory assignment needs a target date");
        }
        Snapshot s = snapshots.get();
        Course c = activeCourse(s, courseId);
        Set<Long> people = resolveTargets(u, s, target);
        LocalDate today = config.settings().referenceDate();
        if (targetDate.isBefore(today)) {
            throw ApiException.invalid("assignment.targetDateInPast", "The target date cannot be before the reference date");
        }
        String batch = "B-" + UUID.randomUUID();
        int created = 0;
        int skipped = 0;
        List<Long> ids = new ArrayList<>();
        for (Long id : people) {
            Integer existing = jdbc.queryForObject("""
                SELECT count(*) FROM assignment WHERE employee_id = ? AND course_id = ? AND assignment_type = 'MANDATORY'
                AND target_date = ?""", Integer.class, id, c.courseId(), targetDate);
            if (existing > 0) {
                skipped++;
                continue;
            }
            Long aid = jdbc.queryForObject("""
                INSERT INTO assignment (employee_id, course_id, assignment_type, assigned_date, target_date, assigned_by,
                  assigned_by_role, batch_ref) VALUES (?,?, 'MANDATORY', ?,?,?,?,?) RETURNING id""", Long.class,
                id, c.courseId(), today, targetDate, u.actor(), u.role().name(), batch);
            audit.record(u.actor(), u.role().name(), "ASSIGNMENT_MANDATORY_CREATED", "assignment", String.valueOf(aid), id,
                null, Map.of("courseId", c.courseId(), "targetDate", targetDate.toString(), "batch", batch));
            notifications.notify(id, AppRole.EMPLOYEE, "ASSIGNMENT_MANDATORY",
                Map.of("courseId", c.courseId(), "course", c.title(), "targetDate", targetDate.toString()), "/me",
                "A:" + aid);
            created++;
            ids.add(id);
        }
        version.bump();
        return new BulkResult(batch, created, skipped, ids);
    }

    @Transactional
    public BulkResult recommend(CurrentUser u, String courseId, List<Long> employeeIds) {
        u.require(AppRole.MANAGER);
        Snapshot s = snapshots.get();
        Course c = activeCourse(s, courseId);
        Set<Long> people = resolveTargets(u, s, new Target(employeeIds, null, null, null));
        LocalDate today = config.settings().referenceDate();
        int created = 0;
        List<Long> ids = new ArrayList<>();
        for (Long id : people) {
            Long aid = jdbc.queryForObject("""
                INSERT INTO assignment (employee_id, course_id, assignment_type, assigned_date, assigned_by, assigned_by_role)
                VALUES (?,?, 'RECOMMENDATION', ?,?,?) RETURNING id""", Long.class, id, c.courseId(), today, u.actor(),
                u.role().name());
            audit.record(u.actor(), u.role().name(), "RECOMMENDATION_CREATED", "assignment", String.valueOf(aid), id,
                null, Map.of("courseId", c.courseId()));
            notifications.notify(id, AppRole.EMPLOYEE, "RECOMMENDATION",
                Map.of("courseId", c.courseId(), "course", c.title()), "/me", "R:" + aid);
            created++;
            ids.add(id);
        }
        version.bump();
        return new BulkResult(null, created, 0, ids);
    }

    /** Employee accepts one recommendation (own records only; the WHERE clause carries the owner). */
    @Transactional
    public int accept(CurrentUser u, Long assignmentId) {
        u.require(AppRole.EMPLOYEE);
        String sql = """
            UPDATE assignment SET status = 'ACCEPTED', accepted_at = now()
            WHERE employee_id = ? AND assignment_type = 'RECOMMENDATION' AND status = 'OPEN'""";
        int n = assignmentId == null ? jdbc.update(sql, u.employeeId())
            : jdbc.update(sql + " AND id = ?", u.employeeId(), assignmentId);
        if (assignmentId != null && n == 0) {
            throw ApiException.forbidden();
        }
        audit.record(u.actor(), u.role().name(), assignmentId == null ? "RECOMMENDATIONS_ACCEPTED_ALL" : "RECOMMENDATION_ACCEPTED",
            "assignment", assignmentId == null ? "*" : String.valueOf(assignmentId), u.employeeId(), null, Map.of("count", n));
        version.bump();
        return n;
    }

    /** Voluntary self-enrolment: any active free course, no approval (FD §2.1, §2.9). */
    @Transactional
    public long enrol(CurrentUser u, String courseId) {
        u.require(AppRole.EMPLOYEE);
        Snapshot s = snapshots.get();
        Course c = activeCourse(s, courseId);
        if (c.costEur() != null && c.costEur().signum() > 0) {
            throw ApiException.invalid("enrolment.paidCourseNeedsRequest", "Paid courses need an approved request");
        }
        Integer existing = jdbc.queryForObject("""
            SELECT count(*) FROM assignment WHERE employee_id = ? AND course_id = ? AND assignment_type = 'VOLUNTARY'""",
            Integer.class, u.employeeId(), c.courseId());
        if (existing > 0) {
            throw ApiException.conflict("enrolment.alreadyEnrolled", "Already enrolled in this course");
        }
        Long id = jdbc.queryForObject("""
            INSERT INTO assignment (employee_id, course_id, assignment_type, assigned_date, assigned_by, assigned_by_role)
            VALUES (?,?, 'VOLUNTARY', ?,?,?) RETURNING id""", Long.class, u.employeeId(), c.courseId(),
            config.settings().referenceDate(), u.actor(), u.role().name());
        audit.record(u.actor(), u.role().name(), "VOLUNTARY_ENROLMENT", "assignment", String.valueOf(id), u.employeeId(),
            null, Map.of("courseId", c.courseId()));
        version.bump();
        return id;
    }

    private Course activeCourse(Snapshot s, String courseId) {
        Course c = s.courses.get(Parse.text(courseId));
        if (c == null) {
            throw ApiException.notFound("Course");
        }
        if (!c.active()) {
            throw ApiException.invalid("course.inactive", "This course is deactivated: no new enrolment or assignment");
        }
        return c;
    }

    private Set<Long> resolveTargets(CurrentUser u, Snapshot s, Target t) {
        LocalDate ref = config.settings().referenceDate();
        Set<Long> out = new LinkedHashSet<>();
        if (t.employeeIds() != null) {
            for (Long id : t.employeeIds()) {
                scope.requireInScope(u, s, id);
                if (!s.employees.get(id).isActive(ref)) {
                    throw ApiException.invalid("assignment.inactiveEmployee", "Only active employees can be assigned");
                }
                out.add(id);
            }
        }
        boolean filter = Parse.text(t.businessUnit()) != null || Parse.text(t.team()) != null || Parse.text(t.role()) != null;
        if (filter) {
            ScopeResolver.Scope sc = scope.peopleScope(u, s);
            for (Employee e : s.employees.values()) {
                if (e.isActive(ref) && sc.contains(e.id())
                    && (Parse.text(t.businessUnit()) == null || t.businessUnit().equals(e.primaryBu()))
                    && (Parse.text(t.team()) == null || t.team().equals(e.team()))
                    && (Parse.text(t.role()) == null || t.role().equalsIgnoreCase(Parse.nz(e.role())))) {
                    out.add(e.id());
                }
            }
        }
        if (out.isEmpty()) {
            throw ApiException.invalid("assignment.noTargets", "Select at least one active employee");
        }
        if (out.size() > 5000) {
            throw ApiException.invalid("assignment.tooManyTargets", "Too many employees in one assignment");
        }
        return out;
    }
}
