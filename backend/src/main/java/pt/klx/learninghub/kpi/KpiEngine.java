package pt.klx.learninghub.kpi;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import pt.klx.learninghub.compliance.ComplianceService.Rate;
import pt.klx.learninghub.request.RequestState;
import pt.klx.learninghub.shared.model.Model.Activity;
import pt.klx.learninghub.shared.model.Model.Request;
import pt.klx.learninghub.shared.model.Snapshot;

/**
 * KPI dictionary (FD §2.13, §3.7) for a population of active employees and an inclusive date interval.
 * Pure and deterministic; unrounded values (display rounding happens in the UI).
 */
public final class KpiEngine {

    public record Coverage(String provider, LocalDate from, LocalDate to, long rows) {
    }

    public record Kpis(LocalDate intervalStart, LocalDate intervalEnd, long activeEmployees, long trainingRequests,
                       long approvedRequests, long implementedTrainings, Rate implementationRate,
                       Map<String, Long> trainingStatus, BigDecimal totalHours, long recordsWithHours,
                       long recordsMissingHours, BigDecimal averageHours, long distinctCourses,
                       long participations, List<String> implementedRequestIds, List<Coverage> coverage,
                       long undatedRecords) {
    }

    private KpiEngine() {
    }

    /**
     * @param population active employees in the selected scope (zero-activity people included)
     */
    public static Kpis calculate(Snapshot s, Set<Long> population, LocalDate from, LocalDate to) {
        // ---- requests created in the interval
        long requests = 0;
        long approved = 0;
        List<String> implementedIds = new java.util.ArrayList<>();
        Map<String, Boolean> implementedByRequest = implementationEvidence(s);
        for (Request r : s.requests) {
            if (!population.contains(r.employeeId()) || r.requestDate() == null || r.requestDate().isBefore(from)
                || r.requestDate().isAfter(to)) {
                continue;
            }
            requests++;
            if (RequestState.derive(r).state() == RequestState.State.APPROVED) {
                approved++;
                if (implementedByRequest.getOrDefault(r.id(), false)) {
                    implementedIds.add(r.id());
                }
            }
        }

        // ---- dated activity in the interval, for active people in scope
        Map<String, Long> status = new LinkedHashMap<>();
        status.put("COMPLETED", 0L);
        status.put("IN_PROGRESS", 0L);
        status.put("NOT_STARTED", 0L);
        BigDecimal hours = BigDecimal.ZERO;
        long withHours = 0;
        long missingHours = 0;
        long undated = 0;
        Set<String> courses = new HashSet<>();
        Set<String> participations = new HashSet<>();
        for (Activity a : s.activities) {
            if (a.employeeId() == null || !population.contains(a.employeeId())) {
                continue;
            }
            if (a.activityDate() == null) {
                undated++;
                continue;
            }
            if (a.activityDate().isBefore(from) || a.activityDate().isAfter(to)) {
                continue;
            }
            String st = a.completed() ? "COMPLETED"
                : (a.progress() != null && a.progress().signum() > 0) || (a.hours() != null && a.hours().signum() > 0)
                ? "IN_PROGRESS" : "NOT_STARTED";
            status.merge(st, 1L, Long::sum);
            if (a.hours() != null) {
                hours = hours.add(a.hours());
                withHours++;
            } else {
                missingHours++;
            }
            courses.add(a.contentKey());
            participations.add(a.employeeId() + "|" + a.contentKey());
        }
        BigDecimal avg = population.isEmpty() ? null
            : hours.divide(BigDecimal.valueOf(population.size()), MathContext.DECIMAL64);
        return new Kpis(from, to, population.size(), requests, approved, implementedIds.size(),
            new Rate(implementedIds.size(), approved), status, hours, withHours, missingHours, avg, courses.size(),
            participations.size(), List.copyOf(implementedIds), coverage(s), undated);
    }

    /** An approved request is implemented only with explicitly linked activity (RequestID) showing effort. */
    static Map<String, Boolean> implementationEvidence(Snapshot s) {
        Map<String, Boolean> out = new LinkedHashMap<>();
        for (Activity a : s.activities) {
            if (a.requestId() == null) {
                continue;
            }
            boolean effort = a.completed() || (a.progress() != null && a.progress().signum() > 0)
                || (a.hours() != null && a.hours().signum() > 0);
            out.merge(a.requestId(), effort, Boolean::logicalOr);
        }
        return out;
    }

    /** Provider coverage describes the limits of the supplied observations (dated rows only). */
    static List<Coverage> coverage(Snapshot s) {
        Map<String, LocalDate[]> range = new TreeMap<>();
        Map<String, Long> rows = new TreeMap<>();
        for (Activity a : s.activities) {
            rows.merge(a.provider(), 1L, Long::sum);
            if (a.activityDate() == null) {
                continue;
            }
            LocalDate[] r = range.computeIfAbsent(a.provider(), k -> new LocalDate[] {a.activityDate(), a.activityDate()});
            if (a.activityDate().isBefore(r[0])) {
                r[0] = a.activityDate();
            }
            if (a.activityDate().isAfter(r[1])) {
                r[1] = a.activityDate();
            }
        }
        return rows.keySet().stream().map(p -> new Coverage(p, range.containsKey(p) ? range.get(p)[0] : null,
            range.containsKey(p) ? range.get(p)[1] : null, rows.get(p))).toList();
    }
}
