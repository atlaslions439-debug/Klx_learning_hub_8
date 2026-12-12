package pt.klx.learninghub.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.sql.ResultSet;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import pt.klx.learninghub.shared.api.ApiException;
import pt.klx.learninghub.shared.security.AppRole;
import pt.klx.learninghub.shared.security.CurrentUser;

class AssistantConversationServiceTest {
    private final JdbcTemplate jdbc = mock(JdbcTemplate.class);
    private final AssistantService assistant = mock(AssistantService.class);
    private final CurrentUser user = new CurrentUser(7, "test@example.invalid", AppRole.MANAGER);
    private final UUID id = UUID.randomUUID();
    private AssistantConversationService service;

    @BeforeEach
    void setUp() {
        service = new AssistantConversationService(jdbc, assistant);
    }

    @Test
    void refusesToReadAnotherUsersOrRolesConversation() {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(id), eq(7L), eq("MANAGER"))).thenReturn(0);

        assertThrows(ApiException.class, () -> service.read(user, id));
        verify(jdbc).queryForObject(contains("employee_id = ? AND role = ?"), eq(Integer.class),
            eq(id), eq(7L), eq("MANAGER"));
        verify(assistant, never()).refresh(any(), anyString(), anyString(), anyString());
    }

    @Test
    void refusesAnAdditionalQuestionAtTheLimit() {
        when(jdbc.query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<UUID>>any(),
            eq(id), eq(7L), eq("MANAGER"))).thenReturn(List.of(id));
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(id))).thenReturn(50);
        var question = new AssistantController.Question("My team?", "en", "TEAM_DASHBOARD");

        ApiException error = assertThrows(ApiException.class, () -> service.ask(user, id, question));
        assertEquals("assistant.questionLimit", error.code());
        verify(assistant, never()).askPrivate(any(), anyString(), anyString(), anyString());
    }

    @Test
    void reloadRecalculatesAnswersUsingTheCurrentUser() throws Exception {
        when(jdbc.queryForObject(anyString(), eq(Integer.class), eq(id), eq(7L), eq("MANAGER"))).thenReturn(1);
        ResultSet row = mock(ResultSet.class);
        when(row.getString("question")).thenReturn("My team?");
        when(row.getString("language")).thenReturn("en");
        when(row.getString("page_context")).thenReturn("TEAM_DASHBOARD");
        when(jdbc.query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(), eq(id)))
            .thenAnswer(invocation -> {
                RowMapper<?> mapper = invocation.getArgument(1);
                return List.of(mapper.mapRow(row, 0));
            });
        AssistantService.Answer answer = mock(AssistantService.Answer.class);
        when(assistant.refresh(user, "My team?", "en", "TEAM_DASHBOARD")).thenReturn(answer);

        List<AssistantConversationService.Turn> result = service.read(user, id);

        assertEquals(1, result.size());
        assertEquals(answer, result.getFirst().answer());
        verify(assistant).refresh(user, "My team?", "en", "TEAM_DASHBOARD");
    }

    @Test
    void financeCannotAccessConversations() {
        CurrentUser finance = new CurrentUser(7, "test@example.invalid", AppRole.FINANCE);
        assertThrows(ApiException.class, () -> service.list(finance));
        verify(jdbc, never()).query(anyString(), org.mockito.ArgumentMatchers.<RowMapper<Object>>any(), any(), any());
    }
}
