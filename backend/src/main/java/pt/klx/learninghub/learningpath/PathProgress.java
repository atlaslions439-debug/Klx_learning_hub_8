package pt.klx.learninghub.learningpath;

import java.math.BigDecimal;
import java.math.MathContext;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import pt.klx.learninghub.shared.model.Model.Activity;
import pt.klx.learninghub.shared.model.Model.PathModule;

/**
 * Learning-path progress (FD §2.17, §3.8): completed mandatory modules / all mandatory modules x 100.
 * A module counts once whatever the number of attempts; optional modules never change the denominator;
 * a path without mandatory modules is N/A with a validation error, never 100%.
 */
public final class PathProgress {

    public record ModuleStatus(String moduleId, String courseId, boolean mandatory, int sequence, boolean completed,
                               LocalDate completionDate, List<Long> evidenceIds) {
    }

    public record Result(String pathId, long employeeId, int completedMandatory, int totalMandatory,
                         BigDecimal progress, String status, String validationError, List<ModuleStatus> modules) {
    }

    private PathProgress() {
    }

    public static Result calculate(String pathId, long employeeId, List<PathModule> modules, List<Activity> activities,
                                   LocalDate ref) {
        List<ModuleStatus> out = new ArrayList<>();
        int total = 0;
        int done = 0;
        for (PathModule m : modules) {
            List<Long> evidence = new ArrayList<>();
            LocalDate first = null;
            for (Activity a : activities) {
                if (m.courseId().equals(a.courseId()) && a.completed() && a.completionDate() != null
                    && !a.completionDate().isAfter(ref)) {
                    evidence.add(a.id());
                    if (first == null || a.completionDate().isBefore(first)) {
                        first = a.completionDate();
                    }
                }
            }
            boolean completed = !evidence.isEmpty();
            if (m.mandatory()) {
                total++;
                if (completed) {
                    done++;
                }
            }
            out.add(new ModuleStatus(m.moduleId(), m.courseId(), m.mandatory(), m.sequence(), completed, first,
                List.copyOf(evidence)));
        }
        if (total == 0) {
            return new Result(pathId, employeeId, 0, 0, null, "NOT_APPLICABLE", "path.noMandatoryModules", out);
        }
        BigDecimal pct = BigDecimal.valueOf(done).multiply(BigDecimal.valueOf(100))
            .divide(BigDecimal.valueOf(total), MathContext.DECIMAL64);
        String status = done == total ? "COMPLETED" : done == 0 ? "NOT_STARTED" : "IN_PROGRESS";
        return new Result(pathId, employeeId, done, total, pct, status, null, out);
    }
}
