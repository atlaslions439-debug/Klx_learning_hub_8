package pt.klx.learninghub.request;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.klx.learninghub.audit.AuditService;
import pt.klx.learninghub.config.ConfigService;
import pt.klx.learninghub.notification.NotificationService;
import pt.klx.learninghub.request.RequestState.Derived;
import pt.klx.learninghub.request.RequestState.State;
import pt.klx.learninghub.shared.DataVersion;
import pt.klx.learninghub.shared.api.ApiException;
import pt.klx.learninghub.shared.model.Model.Activity;
import pt.klx.learninghub.shared.model.Model.Certification;
import pt.klx.learninghub.shared.model.Model.Course;
import pt.klx.learninghub.shared.model.Model.Decision;
import pt.klx.learninghub.shared.model.Model.Employee;
import pt.klx.learninghub.shared.model.Model.Request;
import pt.klx.learninghub.shared.model.Snapshot;
import pt.klx.learninghub.shared.model.SnapshotService;
import pt.klx.learninghub.shared.security.AppRole;
import pt.klx.learninghub.shared.security.CurrentUser;
import pt.klx.learninghub.shared.util.Parse;

/** Training and certification requests with derived approval state (FD §2.9, AT09). */
@Service
public class RequestService {

    public record DecisionDto(int sequence, String role, String decision, LocalDate decisionDate, String actor) {
    }

    public record LearningEvidence(int activityRecords, int completedActivities, BigDecimal observedHours,
                                   int recordsMissingHours, LocalDate latestActivityDate) {
    }

    public record LearningRecommendation(String suggestion, BigDecimal progressPercent, int courses,
                                         int completedCourses, int incompleteRecords, int missingDateRecords,
                                         int missingIdentityRecords, int missingProgressRecords,
                                         LocalDate periodStart, LocalDate periodEnd) {
    }

    /** Finance sees only what a paid approval needs: no learning history. */
    public record RequestDto(String id, long employeeId, String employeeName, String courseId, String courseTitle,
                             String certificationId, String certificationName, LocalDate requestDate,
                             BigDecimal costEur, BigDecimal durationHours, String justification, String costCentre,
                             String state, String nextRole, List<String> stages, List<DecisionDto> decisions,
                             boolean paid, boolean implemented, String seededState, LearningEvidence learningEvidence,
                             LearningRecommendation learningRecommendation) {
    }

    public record NewRequest(String courseId, String certificationId, BigDecimal costEur, BigDecimal durationHours,
                             String justification, String costCentre) {
    }

    public record Approver(String role, long employeeId, String name, String email) {
    }

    private final JdbcTemplate jdbc;
    private final SnapshotService snapshots;
    private final ConfigService config;
    private final NotificationService notifications;
    private final AuditService audit;
    private final DataVersion version;

    public RequestService(JdbcTemplate jdbc, SnapshotService snapshots, ConfigService config,
                          NotificationService notifications, AuditService audit, DataVersion version) {
        this.jdbc = jdbc;
        this.snapshots = snapshots;
        this.config = config;
        this.notifications = notifications;
        this.audit = audit;
        this.version = version;
    }

    @Transactional
    public RequestDto submit(CurrentUser u, NewRequest in) {
        u.require(AppRole.EMPLOYEE);
        Snapshot s = snapshots.get();
        boolean course = Parse.text(in.courseId()) != null;
        boolean cert = Parse.text(in.certificationId()) != null;
        if (course == cert) {
            throw ApiException.invalid("request.courseOrCertification", "Choose a course or a certification");
        }
        if (course) {
            Course c = s.courses.get(in.courseId());
            if (c == null) {
                throw ApiException.notFound("Course");
            }
            if (!c.active()) {
                throw ApiException.invalid("course.inactive", "This course is deactivated");
            }
        } else {
            // Read directly: the certification may have been registered in this same transaction.
            List<Long> owner = jdbc.queryForList("SELECT employee_id FROM certification WHERE id = ?", Long.class,
                in.certificationId());
            if (owner.isEmpty() || owner.get(0) != u.employeeId()) {
                throw ApiException.forbidden();
            }
        }
        if (in.costEur() == null || in.costEur().signum() < 0) {
            throw ApiException.invalid("request.costInvalid", "Cost in EUR is required");
        }
        if (Parse.text(in.justification()) == null) {
            throw ApiException.invalid("request.justificationRequired", "A justification is required");
        }
        String id = "R" + jdbc.queryForObject("SELECT nextval('request_seq')", Long.class);
        jdbc.update("""
            INSERT INTO training_request (id, employee_id, course_id, certification_id, request_date, cost_eur,
              duration_hours, justification, cost_centre, provenance) VALUES (?,?,?,?,?,?,?,?,?, 'Submitted in application')""",
            id, u.employeeId(), course ? in.courseId() : null, cert ? in.certificationId() : null,
            config.settings().referenceDate(), in.costEur(), in.durationHours(), in.justification().trim(),
            Parse.text(in.costCentre()));
        audit.record(u.actor(), u.role().name(), "REQUEST_SUBMITTED", "training_request", id, u.employeeId(), null,
            Map.of("cost", in.costEur(), "courseId", String.valueOf(in.courseId()), "certificationId", String.valueOf(in.certificationId())));
        Employee e = s.employees.get(u.employeeId());
        if (e.managerId() != null) {
            notifications.notify(e.managerId(), AppRole.MANAGER, "APPROVAL_PENDING",
                Map.of("requestId", id, "employee", e.fullName(), "stage", "MANAGER"), "/approvals", "P:" + id + ":1");
        }
        version.bump();
        return find(id, false).orElseThrow();
    }

    /** Applies one decision at the current stage, by an actor entitled to that stage. */
    @Transactional
    public RequestDto decide(CurrentUser u, String requestId, boolean approve, String comment) {
        Snapshot s = snapshots.get();
        Request r = s.requests.stream().filter(x -> x.id().equals(requestId)).findFirst()
            .orElseThrow(ApiException::forbidden);
        Derived d = RequestState.derive(r);
        if (d.state() != State.PENDING) {
            throw ApiException.conflict("request.notPending", "This request is already " + d.state().name().toLowerCase());
        }
        if (!canActOnStage(u, s, r, d.nextRole())) {
            // Includes Finance trying to act before Manager and Training approvals.
            throw ApiException.forbidden();
        }
        LocalDate today = config.settings().referenceDate();
        jdbc.update("""
            INSERT INTO approval_decision (request_id, sequence, approval_role, decision, decision_date, actor, comment)
            VALUES (?,?,?,?,?,?,?)""", requestId, d.nextSequence(), d.nextRole(), approve ? "APPROVED" : "REJECTED",
            today, u.actor(), Parse.text(comment));
        audit.record(u.actor(), u.role().name(), approve ? "REQUEST_APPROVED_STAGE" : "REQUEST_REJECTED", "training_request",
            requestId, r.employeeId(), Map.of("state", "PENDING", "stage", d.nextRole()),
            Map.of("decision", approve ? "APPROVED" : "REJECTED", "stage", d.nextRole()));

        List<Decision> decisions = new ArrayList<>(r.decisions());
        decisions.add(new Decision(requestId, d.nextSequence(), d.nextRole(), approve ? "APPROVED" : "REJECTED", today, u.actor()));
        Request updated = new Request(r.id(), r.employeeId(), r.courseId(), r.certificationId(), r.requestDate(),
            r.costEur(), r.durationHours(), r.justification(), r.costCentre(), r.seededState(), decisions);
        Derived after = RequestState.derive(updated);
        String title = r.courseId() != null && s.courses.containsKey(r.courseId()) ? s.courses.get(r.courseId()).title() : requestId;
        if (after.state() == State.REJECTED) {
            notifications.notify(r.employeeId(), AppRole.EMPLOYEE, "REQUEST_REJECTED",
                Map.of("requestId", requestId, "course", title, "stage", d.nextRole()), "/requests", "D:" + requestId);
        } else if (after.state() == State.APPROVED) {
            notifications.notify(r.employeeId(), AppRole.EMPLOYEE, "REQUEST_APPROVED",
                Map.of("requestId", requestId, "course", title), "/requests", "D:" + requestId);
            if (r.courseId() != null) {
                // The approved enrolment; it is "implemented" only once linked activity evidence exists.
                jdbc.update("""
                    INSERT INTO assignment (employee_id, course_id, assignment_type, assigned_date, assigned_by,
                      assigned_by_role, batch_ref) VALUES (?,?, 'VOLUNTARY', ?, ?, 'SYSTEM', ?)""",
                    r.employeeId(), r.courseId(), today, "approval:" + requestId, requestId);
            }
        } else {
            for (Long approver : approversFor(after.nextRole(), s, r)) {
                notifications.notify(approver, AppRole.valueOf(after.nextRole()), "APPROVAL_PENDING",
                    Map.of("requestId", requestId, "employee", s.employees.get(r.employeeId()).fullName(),
                        "stage", after.nextRole()), "/approvals", "P:" + requestId + ":" + after.nextSequence());
            }
        }
        version.bump();
        return find(requestId, u.role() == AppRole.MANAGER).orElseThrow();
    }

    public boolean canActOnStage(CurrentUser u, Snapshot s, Request r, String stage) {
        if (stage == null || !u.role().name().equals(stage)) {
            return false;
        }
        return switch (u.role()) {
            case MANAGER -> {
                Employee e = s.employees.get(r.employeeId());
                yield e != null && e.managerId() != null && e.managerId() == u.employeeId();
            }
            case TRAINING, FINANCE -> isConfiguredApprover(u.role(), u.employeeId())
                && (u.role() != AppRole.FINANCE || r.paid());
            default -> false;
        };
    }

    /** Requests the caller may see: own, direct reports', all (Training), paid ones (Finance). */
    public List<RequestDto> visible(CurrentUser u, String stateFilter, boolean onlyActionable) {
        Snapshot s = snapshots.get();
        List<RequestDto> out = new ArrayList<>();
        for (Request r : s.requests) {
            if (!canView(u, s, r)) {
                continue;
            }
            Derived d = RequestState.derive(r);
            if (onlyActionable && (d.state() != State.PENDING || !canActOnStage(u, s, r, d.nextRole()))) {
                continue;
            }
            if (Parse.text(stateFilter) != null && !d.state().name().equalsIgnoreCase(stateFilter)) {
                continue;
            }
            out.add(dto(s, r, u.role() == AppRole.FINANCE, u.role() == AppRole.MANAGER));
        }
        return out;
    }

    public RequestDto get(CurrentUser u, String id) {
        Snapshot s = snapshots.get();
        Request r = s.requests.stream().filter(x -> x.id().equals(id)).findFirst().orElseThrow(ApiException::forbidden);
        if (!canView(u, s, r)) {
            throw ApiException.forbidden();
        }
        return dto(s, r, u.role() == AppRole.FINANCE, u.role() == AppRole.MANAGER);
    }

    boolean canView(CurrentUser u, Snapshot s, Request r) {
        return switch (u.role()) {
            case EMPLOYEE -> r.employeeId() == u.employeeId();
            case MANAGER -> {
                Employee e = s.employees.get(r.employeeId());
                yield e != null && e.managerId() != null && e.managerId() == u.employeeId();
            }
            case TRAINING -> true;
            case FINANCE -> r.paid();
        };
    }

    public List<Approver> approvers() {
        Snapshot s = snapshots.get();
        return jdbc.query("SELECT approval_role, employee_id FROM approver_config ORDER BY approval_role", (rs, i) -> {
            Employee e = s.employees.get(rs.getLong(2));
            return new Approver(rs.getString(1), e.id(), e.fullName(), e.currentEmail());
        });
    }

    /** Only Training configures approver identities (FD §2.9). */
    @Transactional
    public List<Approver> configureApprover(CurrentUser u, String role, long employeeId) {
        u.require(AppRole.TRAINING);
        if (!"TRAINING".equals(role) && !"FINANCE".equals(role)) {
            throw ApiException.invalid("approver.roleInvalid", "Only Training and Finance approvers are configurable");
        }
        Snapshot s = snapshots.get();
        Employee e = s.employees.get(employeeId);
        if (e == null || !e.isActive(config.settings().referenceDate())) {
            throw ApiException.invalid("approver.inactive", "The approver must be an active employee");
        }
        List<Approver> before = approvers();
        jdbc.update("""
            INSERT INTO approver_config (approval_role, employee_id, updated_by) VALUES (?,?,?)
            ON CONFLICT (approval_role) DO UPDATE SET employee_id = EXCLUDED.employee_id, updated_at = now(),
            updated_by = EXCLUDED.updated_by""", role, employeeId, u.actor());
        audit.record(u.actor(), u.role().name(), "APPROVER_CONFIGURED", "approver_config", role, null, before,
            Map.of("role", role, "employeeId", employeeId));
        version.bump();
        return approvers();
    }

    private boolean isConfiguredApprover(AppRole role, long employeeId) {
        return !jdbc.queryForList("SELECT 1 FROM approver_config WHERE approval_role = ? AND employee_id = ?",
            Integer.class, role.name(), employeeId).isEmpty();
    }

    private List<Long> approversFor(String role, Snapshot s, Request r) {
        if ("MANAGER".equals(role)) {
            Employee e = s.employees.get(r.employeeId());
            return e.managerId() == null ? List.of() : List.of(e.managerId());
        }
        return jdbc.queryForList("SELECT employee_id FROM approver_config WHERE approval_role = ?", Long.class, role);
    }

    private java.util.Optional<RequestDto> find(String id, boolean includeLearningEvidence) {
        // Read-your-writes inside the transaction: load the row and decisions directly.
        List<Request> list = jdbc.query("SELECT * FROM training_request WHERE id = ?", (rs, i) -> new Request(
            rs.getString("id"), rs.getLong("employee_id"), rs.getString("course_id"), rs.getString("certification_id"),
            rs.getDate("request_date").toLocalDate(), rs.getBigDecimal("cost_eur"), rs.getBigDecimal("duration_hours"),
            rs.getString("justification"), rs.getString("cost_centre"), rs.getString("seeded_state"),
            jdbc.query("SELECT * FROM approval_decision WHERE request_id = ? ORDER BY sequence", (r2, j) -> new Decision(
                r2.getString("request_id"), r2.getInt("sequence"), r2.getString("approval_role"), r2.getString("decision"),
                r2.getDate("decision_date").toLocalDate(), r2.getString("actor")), id)), id);
        return list.stream().findFirst().map(r -> dto(snapshots.get(), r, false, includeLearningEvidence));
    }

    private RequestDto dto(Snapshot s, Request r, boolean financeView, boolean managerView) {
        Derived d = RequestState.derive(r);
        Employee e = s.employees.get(r.employeeId());
        Course c = r.courseId() == null ? null : s.courses.get(r.courseId());
        Certification cert = r.certificationId() == null ? null
            : s.certifications.stream().filter(x -> x.id().equals(r.certificationId())).findFirst().orElse(null);
        boolean implemented = s.activities.stream().anyMatch(a -> r.id().equals(a.requestId())
            && (a.completed() || (a.progress() != null && a.progress().signum() > 0) || (a.hours() != null && a.hours().signum() > 0)));
        LearningEvidence learningEvidence = managerView && r.paid() && d.state() == State.PENDING
            && "MANAGER".equals(d.nextRole())
                ? summarizeLearningHistory(s.activitiesByEmployee.getOrDefault(r.employeeId(), List.of())) : null;
        LearningRecommendation recommendation = managerView && d.state() == State.PENDING && "MANAGER".equals(d.nextRole())
            ? recommend(s.activitiesByEmployee.getOrDefault(r.employeeId(), List.of()), r.courseId(),
                config.settings().referenceDate()) : null;
        List<DecisionDto> ds = r.decisions().stream().map(x -> new DecisionDto(x.sequence(), x.role(), x.decision(),
            x.decisionDate(), x.actor() == null ? "role-level seeded decision" : x.actor())).toList();
        return new RequestDto(r.id(), r.employeeId(), e == null ? null : e.fullName(), r.courseId(),
            c == null ? null : c.title(), r.certificationId(), cert == null ? null : cert.name(), r.requestDate(),
            r.costEur(), r.durationHours(), r.justification(), r.costCentre(), d.state().name(), d.nextRole(),
            d.stages(), ds, r.paid(), !financeView && implemented, r.seededState(), learningEvidence, recommendation);
    }

    static LearningRecommendation recommend(List<Activity> activities, String requestedCourse, LocalDate referenceDate) {
        LocalDate start = referenceDate.minusYears(1).plusDays(1);
        Map<String, Activity> latest = new HashMap<>();
        int missingDate = 0;
        int missingIdentity = 0;
        int missingProgress = 0;
        for (Activity activity : activities) {
            if (requestedCourse != null && requestedCourse.equals(activity.courseId())) {
                continue;
            }
            LocalDate date = observationDate(activity);
            if (date == null) {
                missingDate++;
                continue;
            }
            if (date.isBefore(start) || date.isAfter(referenceDate)) {
                continue;
            }
            String courseId = Parse.text(activity.courseId());
            String provider = Parse.text(activity.provider());
            String contentId = Parse.text(activity.contentId());
            String key = courseId != null ? "course:" + courseId
                : provider != null && contentId != null ? "content:" + activity.contentKey() : null;
            BigDecimal progress = activity.progress();
            if (key == null) {
                missingIdentity++;
                continue;
            }
            if (!(activity.completed() || activity.completionDate() != null)
                && (progress == null || progress.signum() < 0 || progress.compareTo(BigDecimal.valueOf(100)) > 0)) {
                missingProgress++;
                continue;
            }
            latest.merge(key, activity, (first, second) -> {
                int order = observationDate(first).compareTo(observationDate(second));
                return order > 0 || (order == 0 && first.id() > second.id()) ? first : second;
            });
        }
        BigDecimal total = BigDecimal.ZERO;
        int completed = 0;
        for (Activity activity : latest.values()) {
            if (activity.completed() || activity.completionDate() != null) {
                total = total.add(BigDecimal.valueOf(100));
                completed++;
            } else {
                total = total.add(activity.progress());
            }
        }
        int count = latest.size();
        BigDecimal average = count == 0 ? null : total.divide(BigDecimal.valueOf(count), 2, RoundingMode.DOWN);
        String suggestion = count > 0 && total.compareTo(BigDecimal.valueOf(80L * count)) >= 0 ? "APPROVE" : "REVIEW";
        return new LearningRecommendation(suggestion, average, count, completed,
            missingDate + missingIdentity + missingProgress, missingDate, missingIdentity, missingProgress, start, referenceDate);
    }

    private static LocalDate observationDate(Activity activity) {
        LocalDate date = activity.activityDate();
        LocalDate completion = activity.completionDate();
        return date == null || (completion != null && completion.isAfter(date)) ? completion : date;
    }

    static LearningEvidence summarizeLearningHistory(List<Activity> activities) {
        int missingHours = (int) activities.stream().filter(activity -> activity.hours() == null).count();
        BigDecimal knownHours = activities.stream().map(Activity::hours).filter(hours -> hours != null)
            .reduce(BigDecimal.ZERO, BigDecimal::add);
        LocalDate latestActivityDate = activities.stream()
            .map(activity -> activity.activityDate() != null ? activity.activityDate() : activity.completionDate())
            .filter(date -> date != null)
            .max(Comparator.naturalOrder()).orElse(null);
        int completedActivities = (int) activities.stream()
            .filter(activity -> activity.completed() || activity.completionDate() != null).count();
        BigDecimal observedHours = missingHours == activities.size() ? null : knownHours;
        return new LearningEvidence(activities.size(), completedActivities, observedHours, missingHours, latestActivityDate);
    }
}
