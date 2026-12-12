package pt.klx.learninghub.compliance;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import pt.klx.learninghub.config.ConfigService.Settings;
import pt.klx.learninghub.shared.model.Model.Activity;
import pt.klx.learninghub.shared.model.Model.Assignment;
import pt.klx.learninghub.shared.model.Model.Certification;
import pt.klx.learninghub.shared.model.Model.Course;
import pt.klx.learninghub.shared.model.Model.Employee;
import pt.klx.learninghub.shared.model.Model.PiforMapping;
import pt.klx.learninghub.shared.model.Snapshot;

/**
 * Deterministic compliance calculation (FD §2.4, §2.8, §3.6). Pure: same snapshot and settings give the
 * same result. All dashboards, exports and the AI assistant read this result, never their own formulas.
 */
public final class ComplianceEngine {

    public static final String COMPLIANT = "COMPLIANT";
    public static final String AT_RISK = "AT_RISK";
    public static final String NON_COMPLIANT = "NON_COMPLIANT";
    public static final String UNRESOLVED = "UNRESOLVED";
    public static final String NOT_APPLICABLE = "NOT_APPLICABLE";

    public static final String TS_COMPLETED = "COMPLETED";
    public static final String TS_NOT_COMPLETED = "NOT_COMPLETED";
    public static final String TS_IN_PROGRESS = "IN_PROGRESS";
    public static final String TS_NOT_STARTED = "NOT_STARTED";

    /**
     * One applicable employee/training requirement or one validated relevant certification.
     *
     * @param sources        PIFOR and/or ASSIGNMENT (merged obligations keep both), or CERTIFICATION
     * @param evidenceIds    activity rows proving completion (empty when incomplete)
     * @param windowDays     warning window applied
     * @param daysToTarget   target (or expiry) minus reference date; negative when overdue
     */
    public record Obligation(String key, long employeeId, String kind, String courseId, String certificationId,
                             List<String> sources, LocalDate targetDate, LocalDate completionDate,
                             String trainingStatus, String state, int windowDays, Long daysToTarget,
                             BigDecimal progress, List<Long> evidenceIds, String targetDateRule) {
    }

    public record EmployeeResult(long employeeId, String status, String buBucket, boolean eligibilityKnown,
                                 String eligibilityDiagnostic, String targetGroup, List<String> piforCodes,
                                 List<Obligation> obligations) {

        public boolean concerned() {
            return COMPLIANT.equals(status) || AT_RISK.equals(status) || NON_COMPLIANT.equals(status);
        }
    }

    public record Result(LocalDate referenceDate, Map<Long, EmployeeResult> employees, List<Obligation> obligations,
                         List<String> diagnostics) {
    }

    private ComplianceEngine() {
    }

    public static Result calculate(Snapshot s, Settings cfg) {
        LocalDate ref = cfg.referenceDate();
        Map<String, Course> courses = s.courses;
        Map<Long, EmployeeResult> out = new LinkedHashMap<>();
        List<Obligation> all = new ArrayList<>();
        List<String> diagnostics = new ArrayList<>();

        Map<Long, List<Assignment>> mandatory = new HashMap<>();
        for (Assignment a : s.assignments) {
            if ("MANDATORY".equals(a.type())) {
                mandatory.computeIfAbsent(a.employeeId(), k -> new ArrayList<>()).add(a);
            }
        }
        Map<Long, List<Certification>> certs = new HashMap<>();
        s.certifications.forEach(c -> certs.computeIfAbsent(c.employeeId(), k -> new ArrayList<>()).add(c));
        Set<String> replacedNow = replacedCertifications(s.certifications, ref);

        for (Employee e : s.employees.values()) {
            if (!e.isActive(ref)) {
                continue;
            }
            List<Activity> acts = s.activitiesByEmployee.getOrDefault(e.id(), List.of());
            boolean supported = s.supportedBu(e.primaryBu());
            String diag = null;
            String targetGroup = null;
            List<String> codes = List.of();

            // course -> [target date, rule, sources]
            Map<String, LocalDate> target = new LinkedHashMap<>();
            Map<String, String> rule = new HashMap<>();
            Map<String, List<String>> sources = new HashMap<>();

            if (!supported) {
                diag = e.primaryBu() == null ? "MISSING_PRIMARY_BU" : "UNSUPPORTED_PRIMARY_BU";
            } else {
                Pifor.Match m = Pifor.resolve(e, e.primaryBu(), s.piforRules, s.targetGroupCodes);
                if (m == null) {
                    diag = "NO_PIFOR_RULE";
                } else {
                    targetGroup = m.targetGroup();
                    codes = m.codes();
                    for (String code : codes) {
                        PiforMapping pm = s.piforMappings.get(code);
                        if (pm == null || !courses.containsKey(pm.courseId())) {
                            continue;
                        }
                        LocalDate fromIfcam = earliestRegistrationEnd(acts, pm.courseId());
                        LocalDate t;
                        String r;
                        if (fromIfcam != null) {
                            t = fromIfcam;
                            r = "IFCAM_END_OF_REGISTRATION";
                        } else {
                            LocalDate base = e.internalizationDate() != null ? e.internalizationDate() : e.entryDate();
                            t = base == null ? null : base.plusDays(pm.initialDeadlineDays());
                            r = e.internalizationDate() != null ? "INTERNALIZATION_PLUS_DAYS" : "ENTRY_PLUS_DAYS";
                        }
                        merge(target, rule, sources, pm.courseId(), t, r, "PIFOR");
                    }
                }
            }
            for (Assignment a : mandatory.getOrDefault(e.id(), List.of())) {
                if (courses.containsKey(a.courseId())) {
                    merge(target, rule, sources, a.courseId(), a.targetDate(), "ASSIGNMENT_TARGET", "ASSIGNMENT");
                }
            }

            List<Obligation> obligations = new ArrayList<>();
            for (Map.Entry<String, LocalDate> en : target.entrySet()) {
                obligations.add(trainingObligation(e, courses.get(en.getKey()), en.getValue(), rule.get(en.getKey()),
                    sources.get(en.getKey()), acts, cfg));
            }
            for (Certification c : certs.getOrDefault(e.id(), List.of())) {
                if (counts(c, ref, replacedNow)) {
                    obligations.add(certificationObligation(e, c, cfg));
                }
            }

            String status = employeeStatus(obligations, supported);
            String bucket = supported ? e.primaryBu() : "Unknown";
            EmployeeResult er = new EmployeeResult(e.id(), status, bucket, supported, diag, targetGroup, codes,
                List.copyOf(obligations));
            out.put(e.id(), er);
            all.addAll(obligations);
        }
        return new Result(ref, out, all, diagnostics);
    }

    private static void merge(Map<String, LocalDate> target, Map<String, String> rule, Map<String, List<String>> sources,
                              String courseId, LocalDate t, String r, String source) {
        List<String> src = sources.computeIfAbsent(courseId, k -> new ArrayList<>());
        if (!src.contains(source)) {
            src.add(source);
        }
        if (!target.containsKey(courseId)) {
            target.put(courseId, t);
            rule.put(courseId, r);
            return;
        }
        LocalDate existing = target.get(courseId);
        // Repeated employee/course obligations merge with the earliest applicable target date.
        if (t != null && (existing == null || t.isBefore(existing))) {
            target.put(courseId, t);
            rule.put(courseId, r);
        }
    }

    private static LocalDate earliestRegistrationEnd(List<Activity> acts, String courseId) {
        return acts.stream().filter(a -> "IFCAM".equals(a.provider()) && courseId.equals(a.courseId()))
            .map(Activity::registrationEnd).filter(d -> d != null).min(Comparator.naturalOrder()).orElse(null);
    }

    static Obligation trainingObligation(Employee e, Course c, LocalDate targetDate, String rule, List<String> sources,
                                         List<Activity> acts, Settings cfg) {
        LocalDate ref = cfg.referenceDate();
        List<Long> evidence = new ArrayList<>();
        LocalDate completion = null;
        BigDecimal progress = null;
        for (Activity a : acts) {
            if (!c.courseId().equals(a.courseId())) {
                continue;
            }
            if (a.completed() && a.completionDate() != null && !a.completionDate().isAfter(ref)) {
                evidence.add(a.id());
                if (completion == null || a.completionDate().isBefore(completion)) {
                    completion = a.completionDate();
                }
            }
            LocalDate seen = a.activityDate();
            if (a.progress() != null && (seen == null || !seen.isAfter(ref))
                && (progress == null || a.progress().compareTo(progress) > 0)) {
                progress = a.progress();
            }
        }
        int window = windowFor(c.durationHours(), cfg);
        Long days = targetDate == null ? null : ChronoUnit.DAYS.between(ref, targetDate);
        String ts;
        String state;
        if (completion != null) {
            ts = TS_COMPLETED;
            state = COMPLIANT;
        } else {
            if (targetDate != null && targetDate.isBefore(ref)) {
                ts = TS_NOT_COMPLETED;
            } else if (progress != null && progress.signum() > 0) {
                ts = TS_IN_PROGRESS;
            } else {
                ts = TS_NOT_STARTED;
            }
            state = deadlineState(days, window);
        }
        return new Obligation("T:" + e.id() + ":" + c.courseId(), e.id(), "TRAINING", c.courseId(), null,
            List.copyOf(sources), targetDate, completion, ts, state, window, days, progress, List.copyOf(evidence), rule);
    }

    static Obligation certificationObligation(Employee e, Certification c, Settings cfg) {
        LocalDate ref = cfg.referenceDate();
        Long days = c.expiryDate() == null ? null : ChronoUnit.DAYS.between(ref, c.expiryDate());
        String state = deadlineState(days, cfg.certificationWindowDays());
        return new Obligation("C:" + e.id() + ":" + c.id(), e.id(), "CERTIFICATION", null, c.id(),
            List.of("CERTIFICATION"), c.expiryDate(), null, null, state, cfg.certificationWindowDays(), days, null,
            List.of(), "CERTIFICATION_EXPIRY");
    }

    /** Overdue after the date; At Risk inside the inclusive window (the date itself included); else Compliant. */
    static String deadlineState(Long daysToTarget, int windowDays) {
        if (daysToTarget == null) {
            return COMPLIANT;
        }
        if (daysToTarget < 0) {
            return NON_COMPLIANT;
        }
        return daysToTarget <= windowDays ? AT_RISK : COMPLIANT;
    }

    /** Above the short-course threshold uses the long window; at or below, or unknown duration, the short one. */
    static int windowFor(BigDecimal duration, Settings cfg) {
        if (duration != null && duration.compareTo(cfg.shortCourseMaxHours()) > 0) {
            return cfg.longWindowDays();
        }
        return cfg.shortWindowDays();
    }

    static String employeeStatus(List<Obligation> obligations, boolean eligibilityKnown) {
        if (obligations.stream().anyMatch(o -> NON_COMPLIANT.equals(o.state()))) {
            return NON_COMPLIANT;
        }
        if (!eligibilityKnown) {
            return UNRESOLVED;
        }
        if (obligations.stream().anyMatch(o -> AT_RISK.equals(o.state()))) {
            return AT_RISK;
        }
        return obligations.isEmpty() ? NOT_APPLICABLE : COMPLIANT;
    }

    /**
     * Certifications replaced, as of the reference date, by an explicitly linked role-relevant renewal that
     * Training validated on or before that date. Pending or rejected renewals leave the earlier one in force.
     */
    static Set<String> replacedCertifications(List<Certification> certs, LocalDate ref) {
        Set<String> replaced = new HashSet<>();
        for (Certification c : certs) {
            if (c.replacesId() != null && "VALIDATED".equals(c.validationState()) && c.roleRelevant()
                && validationDate(c) != null && !validationDate(c).isAfter(ref)) {
                replaced.add(c.replacesId());
            }
        }
        return replaced;
    }

    static boolean counts(Certification c, LocalDate ref, Set<String> replaced) {
        if (!"VALIDATED".equals(c.validationState()) || !c.roleRelevant() || replaced.contains(c.id())) {
            return false;
        }
        LocalDate v = validationDate(c);
        return v == null || !v.isAfter(ref);
    }

    private static LocalDate validationDate(Certification c) {
        return c.validatedAt() != null ? c.validatedAt() : c.obtainedDate();
    }
}
