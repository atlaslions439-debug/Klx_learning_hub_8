package pt.klx.learninghub.dashboard;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pt.klx.learninghub.audit.AuditService;
import pt.klx.learninghub.compliance.ComplianceEngine;
import pt.klx.learninghub.compliance.ComplianceEngine.EmployeeResult;
import pt.klx.learninghub.compliance.ComplianceEngine.Obligation;
import pt.klx.learninghub.compliance.ComplianceService;
import pt.klx.learninghub.compliance.ComplianceService.BuSummary;
import pt.klx.learninghub.compliance.ComplianceService.Summary;
import pt.klx.learninghub.compliance.ComplianceService.TrainingRate;
import pt.klx.learninghub.config.ConfigService;
import pt.klx.learninghub.notification.NotificationService;
import pt.klx.learninghub.org.ScopeResolver;
import pt.klx.learninghub.shared.api.ApiException;
import pt.klx.learninghub.shared.model.Model.Employee;
import pt.klx.learninghub.shared.model.Snapshot;
import pt.klx.learninghub.shared.model.SnapshotService;
import pt.klx.learninghub.shared.security.AppRole;
import pt.klx.learninghub.shared.security.CurrentUser;
import pt.klx.learninghub.shared.util.Parse;

/** People dashboards (FD §2.7, AT07): own profile, Manager team view, Training company view. */
@RestController
@RequestMapping("/api/v1")
public class PeopleController {

    public record PersonRow(long id, String name, String primaryBu, String buBucket, String category, String team,
                            String status, int obligations, int atRisk, int overdue, LocalDate nextDeadline,
                            String nextDeadlineTitle) {
    }

    public record TeamView(Summary summary, List<PersonRow> members, LocalDate referenceDate) {
    }

    public record CompanyView(Summary summary, List<BuSummary> byBu, List<TrainingRate> byTraining,
                              List<PersonRow> people, long totalPeople, int page, int size, LocalDate referenceDate,
                              List<String> businessUnits) {
    }

    private final ProfileService profiles;
    private final ComplianceService compliance;
    private final SnapshotService snapshots;
    private final ScopeResolver scope;
    private final ConfigService config;
    private final NotificationService notifications;
    private final AuditService audit;

    public PeopleController(ProfileService profiles, ComplianceService compliance, SnapshotService snapshots,
                            ScopeResolver scope, ConfigService config, NotificationService notifications,
                            AuditService audit) {
        this.profiles = profiles;
        this.compliance = compliance;
        this.snapshots = snapshots;
        this.scope = scope;
        this.config = config;
        this.notifications = notifications;
        this.audit = audit;
    }

    @GetMapping("/me/profile")
    public ProfileService.Profile me() {
        CurrentUser u = CurrentUser.get();
        u.require(AppRole.EMPLOYEE);
        return profiles.profile(u, u.employeeId());
    }

    /** Drill-down: Manager only for direct reports, Training for anyone; everyone else is denied. */
    @GetMapping("/employees/{id}/profile")
    public ProfileService.Profile profile(@PathVariable long id) {
        CurrentUser u = CurrentUser.get();
        u.require(AppRole.EMPLOYEE, AppRole.MANAGER, AppRole.TRAINING);
        try {
            return profiles.profile(u, id);
        } catch (ApiException e) {
            audit.record(u.actor(), u.role().name(), "ACCESS_DENIED", "employee_profile", String.valueOf(id), null, null, null);
            throw e;
        }
    }

    @GetMapping("/team")
    public TeamView team() {
        CurrentUser u = CurrentUser.get();
        u.require(AppRole.MANAGER);
        Snapshot s = snapshots.get();
        List<EmployeeResult> results = scoped(u, s);
        List<PersonRow> rows = results.stream().map(r -> row(r, s)).sorted(riskOrder()).toList();
        return new TeamView(compliance.summarize(results), rows, config.settings().referenceDate());
    }

    @GetMapping("/company")
    public CompanyView company(@RequestParam(required = false) String bu,
                               @RequestParam(required = false) String category,
                               @RequestParam(required = false) String status,
                               @RequestParam(required = false) String q,
                               @RequestParam(defaultValue = "0") int page,
                               @RequestParam(defaultValue = "25") int size) {
        CurrentUser u = CurrentUser.get();
        u.require(AppRole.TRAINING);
        Snapshot s = snapshots.get();
        List<EmployeeResult> filtered = compliance.result().employees().values().stream()
            .filter(r -> Parse.text(bu) == null || bu.equals(r.buBucket()))
            .filter(r -> Parse.text(category) == null || category.equals(s.employees.get(r.employeeId()).category()))
            .toList();
        List<PersonRow> people = filtered.stream()
            .filter(r -> Parse.text(status) == null || status.equals(r.status()))
            .filter(r -> Parse.text(q) == null || s.employees.get(r.employeeId()).fullName().toLowerCase().contains(q.toLowerCase().trim()))
            .map(r -> row(r, s)).sorted(riskOrder()).toList();
        int sz = Math.min(Math.max(size, 1), 200);
        int from = Math.min(Math.max(page, 0) * sz, people.size());
        List<String> bus = compliance.result().employees().values().stream().map(EmployeeResult::buBucket).distinct().sorted().toList();
        return new CompanyView(compliance.summarize(filtered), compliance.byBu(filtered), compliance.byTraining(filtered),
            people.subList(from, Math.min(from + sz, people.size())), people.size(), page, sz,
            config.settings().referenceDate(), bus);
    }

    /** Manager reminder to one direct report: visible to the employee and audited (AT07, AT06). */
    @PostMapping("/team/{employeeId}/remind")
    public Map<String, Object> remind(@PathVariable long employeeId) {
        CurrentUser u = CurrentUser.get();
        u.require(AppRole.MANAGER);
        Snapshot s = snapshots.get();
        if (!s.directReportsOf(u.employeeId()).contains(employeeId)) {
            audit.record(u.actor(), u.role().name(), "ACCESS_DENIED", "reminder", String.valueOf(employeeId), null, null, null);
            throw ApiException.forbidden();
        }
        EmployeeResult r = compliance.result().employees().get(employeeId);
        List<String> pending = r == null ? List.of() : r.obligations().stream()
            .filter(o -> !ComplianceEngine.COMPLIANT.equals(o.state()) || o.completionDate() == null)
            .filter(o -> o.completionDate() == null)
            .map(o -> o.courseId() != null ? o.courseId() : o.certificationId()).toList();
        String eventId = java.util.UUID.randomUUID().toString();
        Employee manager = s.employees.get(u.employeeId());
        notifications.notify(employeeId, AppRole.EMPLOYEE, "REMINDER",
            Map.of("manager", manager.fullName(), "pending", pending.size()), "/me", "REM:" + eventId);
        audit.record(u.actor(), u.role().name(), "REMINDER_SENT", "employee", String.valueOf(employeeId), employeeId,
            null, Map.of("pendingObligations", pending));
        return Map.of("sent", true, "pendingObligations", pending.size());
    }

    private List<EmployeeResult> scoped(CurrentUser u, Snapshot s) {
        ScopeResolver.Scope sc = scope.peopleScope(u, s);
        return compliance.result().employees().values().stream().filter(r -> sc.contains(r.employeeId())).toList();
    }

    static PersonRow row(EmployeeResult r, Snapshot s) {
        Employee e = s.employees.get(r.employeeId());
        int risk = 0;
        int overdue = 0;
        Obligation next = null;
        for (Obligation o : r.obligations()) {
            if (ComplianceEngine.AT_RISK.equals(o.state())) {
                risk++;
            }
            if (ComplianceEngine.NON_COMPLIANT.equals(o.state())) {
                overdue++;
            }
            if (o.completionDate() == null && o.targetDate() != null && (next == null || o.targetDate().isBefore(next.targetDate()))
                && !ComplianceEngine.NON_COMPLIANT.equals(o.state())) {
                next = o;
            }
        }
        String nextTitle = null;
        if (next != null) {
            nextTitle = next.courseId() != null && s.courses.containsKey(next.courseId()) ? s.courses.get(next.courseId()).title()
                : next.certificationId();
        }
        return new PersonRow(e.id(), e.fullName(), e.primaryBu(), r.buBucket(), e.category(), e.team(), r.status(),
            r.obligations().size(), risk, overdue, next == null ? null : next.targetDate(), nextTitle);
    }

    private static Comparator<PersonRow> riskOrder() {
        List<String> order = new ArrayList<>(List.of(ComplianceEngine.NON_COMPLIANT, ComplianceEngine.AT_RISK,
            ComplianceEngine.UNRESOLVED, ComplianceEngine.COMPLIANT, ComplianceEngine.NOT_APPLICABLE));
        return Comparator.<PersonRow>comparingInt(p -> order.indexOf(p.status())).thenComparing(PersonRow::name);
    }
}
