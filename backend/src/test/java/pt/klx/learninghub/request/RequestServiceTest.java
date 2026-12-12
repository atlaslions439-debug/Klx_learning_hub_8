package pt.klx.learninghub.request;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import pt.klx.learninghub.shared.model.Model.Activity;
import pt.klx.learninghub.shared.model.Model.Decision;
import pt.klx.learninghub.shared.model.Model.Employee;
import pt.klx.learninghub.shared.model.Model.Request;
import pt.klx.learninghub.shared.model.Snapshot;
import pt.klx.learninghub.shared.model.SnapshotService;
import pt.klx.learninghub.config.ConfigService;
import pt.klx.learninghub.shared.api.ApiException;
import pt.klx.learninghub.shared.security.AppRole;
import pt.klx.learninghub.shared.security.CurrentUser;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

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
        ConfigService config = mock(ConfigService.class);
        ConfigService.Settings settings = mock(ConfigService.Settings.class);
        when(settings.referenceDate()).thenReturn(LocalDate.of(2026, 3, 5));
        when(config.settings()).thenReturn(settings);
        RequestService service = new RequestService(null, snapshots, config, null, null, null);

        List<RequestService.RequestDto> managerView =
            service.visible(new CurrentUser(10, "manager@example.invalid", AppRole.MANAGER), null, false);
        List<RequestService.RequestDto> employeeView =
            service.visible(new CurrentUser(11, "employee@example.invalid", AppRole.EMPLOYEE), null, false);
        List<RequestService.RequestDto> financeView =
            service.visible(new CurrentUser(30, "finance@example.invalid", AppRole.FINANCE), null, false);

        assertEquals(List.of("R1"), managerView.stream().map(RequestService.RequestDto::id).toList());
        assertEquals(1, managerView.get(0).learningEvidence().activityRecords());
        assertEquals("APPROVE", managerView.get(0).learningRecommendation().suggestion());
        assertEquals(List.of("R1"), employeeView.stream().map(RequestService.RequestDto::id).toList());
        assertNull(employeeView.get(0).learningEvidence());
        assertNull(employeeView.get(0).learningRecommendation());
        assertEquals(2, financeView.size());
        assertNull(financeView.get(0).learningEvidence());
        assertNull(financeView.get(1).learningEvidence());
        assertNull(financeView.get(0).learningRecommendation());
        assertThrows(ApiException.class, () -> service.get(
            new CurrentUser(10, "manager@example.invalid", AppRole.MANAGER), "R2"));
    }

    @Test
    void recommendation_uses_unrounded_80_percent_boundary_and_requires_history() {
        LocalDate ref = LocalDate.of(2026, 3, 5);
        var exact = RequestService.recommend(List.of(progress(1, "a", ref, "80", false)), null, ref);
        var below = RequestService.recommend(List.of(progress(2, "a", ref, "79.999", false)), null, ref);
        var none = RequestService.recommend(List.of(progress(3, "a", ref, null, false)), null, ref);
        assertEquals("APPROVE", exact.suggestion());
        assertEquals(new BigDecimal("80.00"), exact.progressPercent());
        assertEquals("REVIEW", below.suggestion());
        assertEquals(new BigDecimal("79.99"), below.progressPercent());
        assertEquals("REVIEW", none.suggestion());
        assertNull(none.progressPercent());
        assertEquals(1, none.incompleteRecords());
    }

    @Test
    void recommendation_uses_latest_known_distinct_courses_in_window_and_reports_incomplete() {
        LocalDate ref = LocalDate.of(2026, 3, 5);
        var review = RequestService.recommend(List.of(
            progress(1, "a", ref.minusMonths(2), "10", false),
            progress(2, "a", ref, "60", false),
            progress(3, "b", ref.minusYears(1).plusDays(1), null, true),
            progress(4, "old", ref.minusYears(1), "100", false),
            progress(5, "future", ref.plusDays(1), "100", false),
            progress(6, "missingDate", null, "100", false),
            progress(7, null, ref, "100", false),
            progress(8, "unknown", ref, null, false),
            progress(9, "requested", ref, "0", false)), "requested", ref);
        assertEquals("APPROVE", review.suggestion());
        assertEquals(new BigDecimal("80.00"), review.progressPercent());
        assertEquals(2, review.courses());
        assertEquals(1, review.completedCourses());
        assertEquals(3, review.incompleteRecords());
        assertEquals(1, review.missingDateRecords());
        assertEquals(1, review.missingIdentityRecords());
        assertEquals(1, review.missingProgressRecords());
        assertEquals(ref.minusYears(1).plusDays(1), review.periodStart());
    }

    @Test
    void recommendation_deduplicates_provider_content_and_ignores_invalid_progress() {
        LocalDate ref = LocalDate.of(2026, 3, 5);
        Activity first = new Activity(1, "Provider", 11L, "MATCHED", null, "content", null, null,
            null, null, null, false, new BigDecimal("70"), null, null, ref, null, null, 0);
        Activity second = new Activity(2, "Provider", 11L, "MATCHED", null, "content", null, null,
            null, null, null, false, new BigDecimal("90"), null, null, ref, null, null, 0);
        var review = RequestService.recommend(List.of(first, second, progress(3, "invalid", ref, "101", false)),
            null, ref);
        assertEquals(1, review.courses());
        assertEquals(new BigDecimal("90.00"), review.progressPercent());
        assertEquals(1, review.missingProgressRecords());
        assertEquals("APPROVE", review.suggestion());
    }

    @Test
    void recommendation_is_not_shown_after_manager_stage_and_applies_to_free_requests() {
        Employee direct = employee(11, 10L);
        Request free = new Request("R1", 11, null, null, LocalDate.of(2026, 3, 1),
            BigDecimal.ZERO, null, "Reason", null, null, List.of());
        Request advanced = new Request("R2", 11, null, null, LocalDate.of(2026, 3, 1),
            BigDecimal.TEN, null, "Reason", null, null,
            List.of(new Decision("R2", 1, "MANAGER", "APPROVED", LocalDate.of(2026, 3, 2), "manager")));
        Snapshot snapshot = new Snapshot(1, List.of(employee(10, null), direct), List.of(), List.of(),
            List.of(), List.of(), List.of(free, advanced), List.of(), List.of(), Map.of(), Map.of(),
            List.of(), List.of(), List.of());
        SnapshotService snapshots = mock(SnapshotService.class);
        when(snapshots.get()).thenReturn(snapshot);
        ConfigService config = mock(ConfigService.class);
        ConfigService.Settings settings = mock(ConfigService.Settings.class);
        when(config.settings()).thenReturn(settings);
        when(settings.referenceDate()).thenReturn(LocalDate.of(2026, 3, 5));
        RequestService service = new RequestService(null, snapshots, config, null, null, null);
        CurrentUser manager = new CurrentUser(10, "manager@example.invalid", AppRole.MANAGER);
        assertEquals("REVIEW", service.get(manager, "R1").learningRecommendation().suggestion());
        assertNull(service.get(manager, "R2").learningRecommendation());
        assertEquals(List.of("R1"), service.visible(manager, null, true).stream().map(RequestService.RequestDto::id).toList());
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

    private static Activity progress(long id, String courseId, LocalDate date, String value, boolean completed) {
        return new Activity(id, "LinkedIn Learning", 11L, "MATCHED", null, null, null, courseId,
            null, null, completed ? date : null, completed, value == null ? null : new BigDecimal(value),
            null, null, date, null, null, 0);
    }
}
