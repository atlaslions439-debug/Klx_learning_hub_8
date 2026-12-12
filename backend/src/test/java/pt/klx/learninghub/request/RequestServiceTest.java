package pt.klx.learninghub.request;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import pt.klx.learninghub.shared.model.Model.Activity;
import pt.klx.learninghub.shared.model.Model.Employee;
import pt.klx.learninghub.shared.model.Model.Request;
import pt.klx.learninghub.shared.model.Snapshot;
import pt.klx.learninghub.shared.model.SnapshotService;
import pt.klx.learninghub.shared.security.AppRole;
import pt.klx.learninghub.shared.security.CurrentUser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RequestServiceTest {

    @Test
    void learning_history_keeps_missing_hours_unavailable() {
        Activity withHours = activity(1, 10L, new BigDecimal("2.5"), LocalDate.of(2026, 2, 1), true);
        Activity withoutHours = activity(2, 10L, null, LocalDate.of(2026, 3, 5), false);

        RequestService.LearningEvidence evidence =
            RequestService.summarizeLearningHistory(List.of(withHours, withoutHours));

        assertEquals(2, evidence.activityRecords());
        assertEquals(1, evidence.completedActivities());
        assertEquals(new BigDecimal("2.5"), evidence.observedHours());
        assertEquals(1, evidence.recordsMissingHours());
        assertEquals(LocalDate.of(2026, 3, 5), evidence.latestActivityDate());
    }

    @Test
    void learning_history_does_not_report_zero_hours_when_all_hours_are_missing() {
        RequestService.LearningEvidence evidence =
            RequestService.summarizeLearningHistory(List.of(activity(1, 10L, null, null, false)));

        assertNull(evidence.observedHours());
        assertEquals(1, evidence.recordsMissingHours());
        assertNull(evidence.latestActivityDate());
    }

    @Test
    void only_direct_manager_sees_paid_request_learning_evidence() {
        Employee directReport = employee(11, 10L);
        Employee otherEmployee = employee(12, 20L);
        Request directRequest = request("R1", 11);
        Request otherRequest = request("R2", 12);
        Activity directActivity = activity(1, 11L, new BigDecimal("2.5"), LocalDate.of(2026, 3, 5), true);
        Snapshot snapshot = new Snapshot(1, List.of(employee(10, null), directReport, otherEmployee), List.of(),
            List.of(directActivity), List.of(), List.of(), List.of(directRequest, otherRequest), List.of(), List.of(),
            Map.of(), Map.of(), List.of(), List.of(), List.of());
        SnapshotService snapshots = new SnapshotService(null, null) {
            @Override
            public Snapshot get() {
                return snapshot;
            }
        };
        RequestService service = new RequestService(null, snapshots, null, null, null, null);

        List<RequestService.RequestDto> managerView =
            service.visible(new CurrentUser(10, "manager@example.invalid", AppRole.MANAGER), null, false);
        List<RequestService.RequestDto> employeeView =
            service.visible(new CurrentUser(11, "employee@example.invalid", AppRole.EMPLOYEE), null, false);
        List<RequestService.RequestDto> financeView =
            service.visible(new CurrentUser(30, "finance@example.invalid", AppRole.FINANCE), null, false);

        assertEquals(List.of("R1"), managerView.stream().map(RequestService.RequestDto::id).toList());
        assertEquals(1, managerView.get(0).learningEvidence().activityRecords());
        assertEquals(List.of("R1"), employeeView.stream().map(RequestService.RequestDto::id).toList());
        assertNull(employeeView.get(0).learningEvidence());
        assertEquals(2, financeView.size());
        assertNull(financeView.get(0).learningEvidence());
        assertNull(financeView.get(1).learningEvidence());
    }

    private static Request request(String id, long employeeId) {
        return new Request(id, employeeId, null, null, LocalDate.of(2026, 3, 1),
            new BigDecimal("100"), null, "For certification", null, null, List.of());
    }

    private static Employee employee(long id, Long managerId) {
        return new Employee(id, null, "Employee " + id, "Internal", null, null, null, null, null, null, null,
            null, null, null, null, null, null, null, null, managerId, null, null, null,
            true, null, null, 0);
    }

    private static Activity activity(long id, Long employeeId, BigDecimal hours, LocalDate activityDate,
                                     boolean completed) {
        return new Activity(id, "LinkedIn Learning", employeeId, "MATCHED", null, null, null, "course-" + id,
            null, null, completed ? activityDate : null, completed, null, hours, null, activityDate,
            null, null, 0);
    }
}
