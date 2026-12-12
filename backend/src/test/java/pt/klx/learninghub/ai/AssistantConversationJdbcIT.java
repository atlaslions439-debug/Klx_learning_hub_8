package pt.klx.learninghub.ai;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.UUID;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import pt.klx.learninghub.shared.api.ApiException;
import pt.klx.learninghub.shared.security.AppRole;
import pt.klx.learninghub.shared.security.CurrentUser;

@EnabledIfEnvironmentVariable(named = "ASSISTANT_TEST_DATABASE_URL", matches = ".+")
class AssistantConversationJdbcIT {
    private static JdbcTemplate jdbc;
    private static final CurrentUser OWNER = new CurrentUser(1, "owner@example.invalid", AppRole.MANAGER);
    private static final CurrentUser OTHER = new CurrentUser(2, "other@example.invalid", AppRole.MANAGER);
    private AssistantService assistant;
    private AssistantConversationService service;

    @BeforeAll
    static void initializeDatabase() {
        String url = System.getenv("ASSISTANT_TEST_DATABASE_URL");
        String password = System.getenv("ASSISTANT_TEST_DATABASE_PASSWORD");
        if (!url.matches("jdbc:postgresql://127\\.0\\.0\\.1:\\d+/assistant_history_test\\?currentSchema=hub")
            || password == null || password.isBlank()) {
            throw new IllegalStateException("Tests require an isolated local assistant_history_test database");
        }
        Flyway.configure().dataSource(url, "hub_test", password)
            .schemas("hub").defaultSchema("hub").load().migrate();
        jdbc = new JdbcTemplate(new DriverManagerDataSource(url, "hub_test", password));
    }

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM assistant_conversation");
        jdbc.update("DELETE FROM employee");
        jdbc.update("""
            INSERT INTO employee(id, person_key, full_name, is_active_flag, source_file, source_row)
            VALUES (1, 'one', 'One', true, 'synthetic', 1), (2, 'two', 'Two', true, 'synthetic', 2)
            """);
        assistant = mock(AssistantService.class);
        service = new AssistantConversationService(jdbc, assistant);
    }

    @Test
    void questionsPersistButAnswersAreRecalculatedAndOwnerScoped() {
        UUID id = service.create(OWNER).id();
        var question = new AssistantController.Question("Team compliance?", "en", "TEAM_DASHBOARD");
        var original = mock(AssistantService.Answer.class);
        var refreshed = mock(AssistantService.Answer.class);
        when(assistant.askPrivate(OWNER, question.question(), "en", "TEAM_DASHBOARD")).thenReturn(original);
        when(assistant.refresh(OWNER, question.question(), "en", "TEAM_DASHBOARD")).thenReturn(refreshed);

        assertEquals(original, service.ask(OWNER, id, question));
        assertEquals(refreshed, service.read(OWNER, id).getFirst().answer());
        assertThrows(ApiException.class, () -> service.read(OTHER, id));
        assertThrows(ApiException.class, () -> service.delete(OTHER, id));
        CurrentUser differentRole = new CurrentUser(1, "owner@example.invalid", AppRole.EMPLOYEE);
        assertThrows(ApiException.class, () -> service.read(differentRole, id));
        service.delete(OWNER, id);
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM assistant_conversation_question", Integer.class));
    }

    @Test
    void expiredConversationsAreInaccessibleAndPurged() {
        UUID id = service.create(OWNER).id();
        jdbc.update("UPDATE assistant_conversation SET created_at = now() - interval '91 days' WHERE id = ?", id);
        assertThrows(ApiException.class, () -> service.read(OWNER, id));
        assertEquals(0, service.list(OWNER).size());
        service.purgeExpired();
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM assistant_conversation", Integer.class));
    }

    @Test
    void enforcesConversationAndQuestionLimits() {
        UUID id = service.create(OWNER).id();
        jdbc.update("""
            INSERT INTO assistant_conversation_question(conversation_id, question, language, page_context)
            SELECT ?, 'Synthetic question', 'en', 'GENERAL' FROM generate_series(1, 50)
            """, id);
        var question = new AssistantController.Question("Another?", "en", "GENERAL");
        assertEquals("assistant.questionLimit",
            assertThrows(ApiException.class, () -> service.ask(OWNER, id, question)).code());
        for (int i = 1; i < 50; i++) service.create(OWNER);
        assertEquals("assistant.conversationLimit",
            assertThrows(ApiException.class, () -> service.create(OWNER)).code());
    }
}
