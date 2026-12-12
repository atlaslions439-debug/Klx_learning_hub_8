package pt.klx.learninghub.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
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
            mock(IfcamService.class), phraser, mock(AuditService.class), json);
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
}
