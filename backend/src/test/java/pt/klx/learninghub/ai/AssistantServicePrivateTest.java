package pt.klx.learninghub.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import pt.klx.learninghub.audit.AuditService;
import pt.klx.learninghub.compliance.ComplianceEngine;
import pt.klx.learninghub.compliance.ComplianceService;
import pt.klx.learninghub.config.ConfigService;
import pt.klx.learninghub.ifcam.IfcamService;
import pt.klx.learninghub.kpi.KpiController;
import pt.klx.learninghub.org.ScopeResolver;
import pt.klx.learninghub.request.RequestService;
import pt.klx.learninghub.shared.model.Snapshot;
import pt.klx.learninghub.shared.model.SnapshotService;
import pt.klx.learninghub.shared.security.AppRole;
import pt.klx.learninghub.shared.security.CurrentUser;
import tools.jackson.databind.json.JsonMapper;

class AssistantServicePrivateTest {
    private final AiPhraser phraser = mock(AiPhraser.class);
    private final CurrentUser user = new CurrentUser(1, "test@example.invalid", AppRole.EMPLOYEE);
    private AssistantService assistant;

    @BeforeEach
    void setUp() {
        SnapshotService snapshots = mock(SnapshotService.class);
        Snapshot snapshot = new Snapshot(1, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
            List.of(), List.of(), Map.of(), Map.of(), List.of(), List.of(), List.of());
        when(snapshots.get()).thenReturn(snapshot);
        ScopeResolver scope = mock(ScopeResolver.class);
        when(scope.peopleScope(user, snapshot)).thenReturn(new ScopeResolver.Scope(false, Set.of(1L)));
        ConfigService config = mock(ConfigService.class);
        ConfigService.Settings settings = mock(ConfigService.Settings.class);
        when(settings.referenceDate()).thenReturn(LocalDate.of(2026, 1, 1));
        when(config.settings()).thenReturn(settings);
        ComplianceService compliance = mock(ComplianceService.class);
        ComplianceEngine.Result result = mock(ComplianceEngine.Result.class);
        when(result.employees()).thenReturn(Map.of());
        when(compliance.result()).thenReturn(result);
        JsonMapper json = mock(JsonMapper.class);
        when(json.writeValueAsString(any())).thenReturn("[]");
        when(phraser.enabled()).thenReturn(true);
        assistant = new AssistantService(snapshots, compliance, scope, config, mock(KpiController.class),
            mock(IfcamService.class), mock(RequestService.class), phraser, mock(AuditService.class), json);
    }

    @Test
    void savedConversationDoesNotSendQuestionsToAnOnlineProvider() {
        when(phraser.localOnly()).thenReturn(false);
        AssistantService.Answer answer = assistant.askPrivate(user, "My pending courses", "en", "GENERAL");
        assertEquals("RULES", answer.source());
        verify(phraser, never()).phrase(anyString(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void savedConversationCanUseTheLocalProviderButRefreshDoesNotCallIt() {
        when(phraser.localOnly()).thenReturn(true);
        when(phraser.phrase(anyString(), anyString(), anyString(), anyString(), anyString()))
            .thenReturn(new AiPhraser.Outcome(Optional.empty(), true, "unavailable", "local"));
        assistant.askPrivate(user, "My pending courses", "en", "GENERAL");
        assistant.refresh(user, "My pending courses", "en", "GENERAL");
        verify(phraser).phrase(anyString(), anyString(), anyString(), anyString(), anyString());
    }

    @Test
    void manager_review_uses_only_actionable_requests_and_never_calls_an_ai_provider() {
        CurrentUser manager = new CurrentUser(10, "manager@example.invalid", AppRole.MANAGER);
        SnapshotService snapshots = mock(SnapshotService.class);
        Snapshot snapshot = new Snapshot(1, List.of(), List.of(), List.of(), List.of(), List.of(), List.of(),
            List.of(), List.of(), Map.of(), Map.of(), List.of(), List.of(), List.of());
        when(snapshots.get()).thenReturn(snapshot);
        ScopeResolver scope = mock(ScopeResolver.class);
        when(scope.peopleScope(manager, snapshot)).thenReturn(new ScopeResolver.Scope(false, Set.of(10L, 11L)));
        ConfigService config = mock(ConfigService.class);
        ConfigService.Settings settings = mock(ConfigService.Settings.class);
        when(settings.referenceDate()).thenReturn(LocalDate.of(2026, 3, 5));
        when(config.settings()).thenReturn(settings);
        RequestService requests = mock(RequestService.class);
        RequestService.RequestDto request = mock(RequestService.RequestDto.class);
        when(request.id()).thenReturn("R1");
        when(request.learningRecommendation()).thenReturn(new RequestService.LearningRecommendation(
            "APPROVE", new BigDecimal("80.00"), 2, 1, 0, 0, 0, 0,
            LocalDate.of(2025, 3, 6), LocalDate.of(2026, 3, 5)));
        when(requests.visible(manager, null, true)).thenReturn(List.of(request), List.of());
        AssistantService service = new AssistantService(snapshots, mock(ComplianceService.class), scope, config,
            mock(KpiController.class), mock(IfcamService.class), requests, phraser,
            mock(AuditService.class), mock(JsonMapper.class));

        AssistantService.Answer answer = service.ask(manager, "Should I approve request R1?", "en");
        assertEquals(AssistantService.Intent.REQUEST_REVIEW, answer.intent());
        assertTrue(answer.text().contains("80.00%"));
        assertTrue(answer.text().contains("final decision"));
        assertEquals("RULES", answer.source());
        AssistantService.Answer refreshed = service.refresh(manager, "Should I approve request R1?", "en", "GENERAL");
        assertFalse(refreshed.text().contains("80.00%"));
        assertTrue(refreshed.facts().isEmpty());
        verify(phraser, never()).phrase(anyString(), anyString(), anyString(), anyString(), anyString());
    }
}
