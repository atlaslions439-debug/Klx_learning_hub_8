package pt.klx.learninghub.dashboard;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import org.springframework.stereotype.Service;

import pt.klx.learninghub.certification.CertificationService;
import pt.klx.learninghub.certification.CertificationService.CertificationDto;
import pt.klx.learninghub.compliance.ComplianceEngine.EmployeeResult;
import pt.klx.learninghub.compliance.ComplianceEngine.Obligation;
import pt.klx.learninghub.compliance.ComplianceService;
import pt.klx.learninghub.config.ConfigService;
import pt.klx.learninghub.learningpath.PathProgress;
import pt.klx.learninghub.org.ScopeResolver;
import pt.klx.learninghub.request.RequestService;
import pt.klx.learninghub.request.RequestService.RequestDto;
import pt.klx.learninghub.shared.model.Model.Activity;
import pt.klx.learninghub.shared.model.Model.Assignment;
import pt.klx.learninghub.shared.model.Model.Course;
import pt.klx.learninghub.shared.model.Model.Employee;
import pt.klx.learninghub.shared.model.Model.PathAssignment;
import pt.klx.learninghub.shared.model.Model.PathModule;
import pt.klx.learninghub.shared.model.Model.PlatformAccess;
import pt.klx.learninghub.shared.model.Snapshot;
import pt.klx.learninghub.shared.model.SnapshotService;
import pt.klx.learninghub.shared.security.CurrentUser;

/** Individual learning profile (FD §2.7, AT07): same data for the employee, their manager and Training. */
@Service
public class ProfileService {

    public record Person(long id, String name, String email, String primaryBu, String team, String role,
                         String jobTitle, String category, String managerName, boolean active) {
    }

    public record ObligationView(String key, String kind, String courseId, String title, String certificationId,
                                 List<String> sources, LocalDate targetDate, LocalDate completionDate,
                                 String trainingStatus, String state, int windowDays, Long daysToTarget,
                                 BigDecimal progress, String targetDateRule, List<Evidence> evidence,
                                 boolean courseActive) {
    }

    public record Evidence(long activityId, String provider, String sourceFile, int sourceRow, LocalDate completionDate) {
    }

    public record AssignmentView(long id, String type, String status, String courseId, String title, LocalDate assignedDate,
                                 LocalDate targetDate, String assignedBy, String url, boolean courseActive) {
    }

    public record PlatformView(String provider, long activityRows, boolean association, String entitlement,
                               LocalDate renewalDate) {
    }

    public record ActivityView(long id, String provider, String content, String courseId, LocalDate activityDate,
                               LocalDate completionDate, boolean completed, BigDecimal progress, BigDecimal hours,
                               String sourceFile, int sourceRow, String requestId) {
    }

    public record Profile(Person person, String status, String buBucket, String eligibilityDiagnostic,
                          String targetGroup, List<ObligationView> obligations, List<AssignmentView> recommendations,
                          List<AssignmentView> enrolments, List<CertificationDto> certifications,
                          List<PlatformView> platforms, List<ActivityView> history, List<PathProgress.Result> paths,
                          List<RequestDto> requests, LocalDate referenceDate) {
    }

    private final SnapshotService snapshots;
    private final ComplianceService compliance;
    private final ScopeResolver scope;
    private final CertificationService certifications;
    private final RequestService requests;
    private final ConfigService config;

    public ProfileService(SnapshotService snapshots, ComplianceService compliance, ScopeResolver scope,
                          CertificationService certifications, RequestService requests, ConfigService config) {
        this.snapshots = snapshots;
        this.compliance = compliance;
        this.scope = scope;
        this.certifications = certifications;
        this.requests = requests;
        this.config = config;
    }

    public Profile profile(CurrentUser u, long employeeId) {
        Snapshot s = snapshots.get();
        scope.requireInScope(u, s, employeeId);
        Employee e = s.employees.get(employeeId);
        LocalDate ref = config.settings().referenceDate();
        EmployeeResult r = compliance.result().employees().get(employeeId);
        List<Activity> acts = s.activitiesByEmployee.getOrDefault(employeeId, List.of());

        List<ObligationView> obligations = new ArrayList<>();
        if (r != null) {
            for (Obligation o : r.obligations()) {
                obligations.add(view(o, s, acts));
            }
            obligations.sort(Comparator.comparing(ObligationView::targetDate, Comparator.nullsLast(Comparator.naturalOrder())));
        }
        List<AssignmentView> recs = new ArrayList<>();
        List<AssignmentView> enrol = new ArrayList<>();
        for (Assignment a : s.assignments) {
            if (a.employeeId() != employeeId || "MANDATORY".equals(a.type())) {
                continue;
            }
            Course c = s.courses.get(a.courseId());
            AssignmentView v = new AssignmentView(a.id(), a.type(), a.status(), a.courseId(), c == null ? null : c.title(),
                a.assignedDate(), a.targetDate(), a.assignedBy(), c == null ? null : c.externalUrl(), c != null && c.active());
            ("RECOMMENDATION".equals(a.type()) ? recs : enrol).add(v);
        }

        // Activity-based association is shown apart from entitlement; no entitlement record means Unknown.
        Map<String, long[]> assoc = new LinkedHashMap<>();
        for (Activity a : acts) {
            String provider = "Supplementary".equals(a.provider()) ? null : a.provider();
            if (provider != null) {
                assoc.computeIfAbsent(provider, k -> new long[1])[0]++;
            }
        }
        TreeSet<String> providers = new TreeSet<>(List.of("IFCAM", "LinkedIn", "Pluralsight"));
        providers.addAll(assoc.keySet());
        List<PlatformView> platforms = new ArrayList<>();
        for (String p : providers) {
            PlatformAccess pa = s.platformAccess.stream()
                .filter(x -> x.employeeId() != null && x.employeeId() == employeeId && x.provider().equalsIgnoreCase(p))
                .findFirst().orElse(null);
            long rows = assoc.containsKey(p) ? assoc.get(p)[0] : 0;
            platforms.add(new PlatformView(p, rows, rows > 0, pa == null ? "Unknown" : pa.state(),
                pa == null ? null : pa.renewalDate()));
        }

        List<ActivityView> history = acts.stream()
            .sorted(Comparator.comparing(Activity::activityDate, Comparator.nullsLast(Comparator.reverseOrder())))
            .map(a -> new ActivityView(a.id(), a.provider(), a.contentName() != null ? a.contentName()
                : a.courseId() != null && s.courses.containsKey(a.courseId()) ? s.courses.get(a.courseId()).title() : a.contentId(),
                a.courseId(), a.activityDate(), a.completionDate(), a.completed(), a.progress(), a.hours(),
                a.sourceFile(), a.sourceRow(), a.requestId()))
            .toList();

        List<PathProgress.Result> paths = new ArrayList<>();
        for (PathAssignment pa : s.pathAssignments) {
            if (pa.employeeId() == employeeId) {
                List<PathModule> modules = s.pathModules.stream().filter(m -> m.pathId().equals(pa.pathId())).toList();
                paths.add(PathProgress.calculate(pa.pathId(), employeeId, modules, acts, ref));
            }
        }

        List<CertificationDto> certs = certifications.list(u, employeeId, null);
        List<RequestDto> reqs = requests.visible(u, null, false).stream().filter(x -> x.employeeId() == employeeId).toList();

        return new Profile(person(e, s, ref), r == null ? "INACTIVE" : r.status(), r == null ? null : r.buBucket(),
            r == null ? null : r.eligibilityDiagnostic(), r == null ? null : r.targetGroup(), obligations, recs, enrol,
            certs, platforms, history, paths, reqs, ref);
    }

    static ObligationView view(Obligation o, Snapshot s, List<Activity> acts) {
        Course c = o.courseId() == null ? null : s.courses.get(o.courseId());
        String title = c != null ? c.title()
            : s.certifications.stream().filter(x -> x.id().equals(o.certificationId())).map(x -> x.name()).findFirst().orElse(null);
        List<Evidence> ev = acts.stream().filter(a -> o.evidenceIds().contains(a.id()))
            .map(a -> new Evidence(a.id(), a.provider(), a.sourceFile(), a.sourceRow(), a.completionDate())).toList();
        return new ObligationView(o.key(), o.kind(), o.courseId(), title, o.certificationId(), o.sources(), o.targetDate(),
            o.completionDate(), o.trainingStatus(), o.state(), o.windowDays(), o.daysToTarget(), o.progress(),
            o.targetDateRule(), ev, c == null || c.active());
    }

    public static Person person(Employee e, Snapshot s, LocalDate ref) {
        Employee m = e.managerId() == null ? null : s.employees.get(e.managerId());
        return new Person(e.id(), e.fullName(), e.currentEmail(), e.primaryBu(), e.team(), e.role(), e.jobTitle(),
            e.category(), m == null ? e.managerName() : m.fullName(), e.isActive(ref));
    }
}
