package pt.klx.learninghub.assignment;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pt.klx.learninghub.assignment.AssignmentService.BulkResult;
import pt.klx.learninghub.assignment.AssignmentService.Target;
import pt.klx.learninghub.notification.NotificationService;
import pt.klx.learninghub.shared.security.CurrentUser;

@RestController
@RequestMapping("/api/v1")
public class AssignmentController {

    public record MandatoryRequest(@NotBlank String courseId, @NotNull LocalDate targetDate,
                                   @Size(max = 5000) List<Long> employeeIds, String businessUnit, String team,
                                   String role) {
    }

    public record RecommendationRequest(@NotBlank String courseId, @NotNull @Size(min = 1, max = 500) List<Long> employeeIds) {
    }

    public record EnrolRequest(@NotBlank String courseId) {
    }

    private final AssignmentService assignments;
    private final NotificationService notifications;

    public AssignmentController(AssignmentService assignments, NotificationService notifications) {
        this.assignments = assignments;
        this.notifications = notifications;
    }

    @PostMapping("/assignments/mandatory")
    public BulkResult mandatory(@Valid @RequestBody MandatoryRequest r) {
        BulkResult result = assignments.assignMandatory(CurrentUser.get(), r.courseId(), r.targetDate(),
            new Target(r.employeeIds(), r.businessUnit(), r.team(), r.role()));
        notifications.detectTransitions();
        return result;
    }

    @PostMapping("/assignments/recommendations")
    public BulkResult recommend(@Valid @RequestBody RecommendationRequest r) {
        return assignments.recommend(CurrentUser.get(), r.courseId(), r.employeeIds());
    }

    @PostMapping("/assignments/{id}/accept")
    public Map<String, Integer> accept(@PathVariable long id) {
        return Map.of("accepted", assignments.accept(CurrentUser.get(), id));
    }

    @PostMapping("/assignments/recommendations/accept-all")
    public Map<String, Integer> acceptAll() {
        return Map.of("accepted", assignments.accept(CurrentUser.get(), null));
    }

    @PostMapping("/enrolments")
    public Map<String, Long> enrol(@Valid @RequestBody EnrolRequest r) {
        return Map.of("assignmentId", assignments.enrol(CurrentUser.get(), r.courseId()));
    }
}
