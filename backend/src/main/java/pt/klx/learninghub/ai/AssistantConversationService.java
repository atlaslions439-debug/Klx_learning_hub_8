package pt.klx.learninghub.ai;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.klx.learninghub.shared.api.ApiException;
import pt.klx.learninghub.shared.security.AppRole;
import pt.klx.learninghub.shared.security.CurrentUser;

@Service
public class AssistantConversationService {
    public record Conversation(UUID id, Instant createdAt) {}
    public record Turn(String question, AssistantService.Answer answer) {}
    private record SavedQuestion(String question, String language, String pageContext) {}

    private final JdbcTemplate jdbc;
    private final AssistantService assistant;

    public AssistantConversationService(JdbcTemplate jdbc, AssistantService assistant) {
        this.jdbc = jdbc;
        this.assistant = assistant;
    }

    public List<Conversation> list(CurrentUser user) {
        requireRole(user);
        return jdbc.query("""
            SELECT id, created_at FROM assistant_conversation
            WHERE employee_id = ? AND role = ? AND created_at > now() - interval '90 days'
            ORDER BY created_at DESC, id
            """, (rs, row) -> new Conversation(rs.getObject("id", UUID.class),
                rs.getObject("created_at", OffsetDateTime.class).toInstant()),
            user.employeeId(), user.role().name());
    }

    @Transactional
    public Conversation create(CurrentUser user) {
        requireRole(user);
        jdbc.queryForList("SELECT pg_advisory_xact_lock(?, hashtext(?))",
            1279343, user.employeeId() + ":" + user.role().name());
        int count = Objects.requireNonNull(jdbc.queryForObject("""
            SELECT count(*) FROM assistant_conversation
            WHERE employee_id = ? AND role = ? AND created_at > now() - interval '90 days'
            """, Integer.class, user.employeeId(), user.role().name()));
        if (count >= 50) {
            throw new ApiException(HttpStatus.CONFLICT, "assistant.conversationLimit", "Conversation limit reached");
        }
        UUID id = UUID.randomUUID();
        return jdbc.queryForObject("""
            INSERT INTO assistant_conversation(id, employee_id, role) VALUES (?, ?, ?)
            RETURNING id, created_at
            """, (rs, row) -> new Conversation(rs.getObject("id", UUID.class),
                rs.getObject("created_at", OffsetDateTime.class).toInstant()),
            id, user.employeeId(), user.role().name());
    }

    @Transactional
    public AssistantService.Answer ask(CurrentUser user, UUID id, AssistantController.Question request) {
        lockOwned(user, id);
        int count = Objects.requireNonNull(jdbc.queryForObject(
            "SELECT count(*) FROM assistant_conversation_question WHERE conversation_id = ?", Integer.class, id));
        if (count >= 50) {
            throw new ApiException(HttpStatus.CONFLICT, "assistant.questionLimit", "Conversation question limit reached");
        }
        String language = Templates.lang(request.language());
        String pageContext = request.pageContext() == null ? "GENERAL" : request.pageContext();
        AssistantService.Answer answer = assistant.askPrivate(user, request.question(), language, pageContext);
        jdbc.update("""
            INSERT INTO assistant_conversation_question(conversation_id, question, language, page_context)
            VALUES (?, ?, ?, ?)
            """, id, request.question(), language, pageContext);
        return answer;
    }

    @Transactional
    public List<Turn> read(CurrentUser user, UUID id) {
        requireOwned(user, id);
        List<SavedQuestion> questions = jdbc.query("""
            SELECT question, language, page_context FROM assistant_conversation_question
            WHERE conversation_id = ? ORDER BY id
            """, (rs, row) -> new SavedQuestion(rs.getString("question"),
                rs.getString("language"), rs.getString("page_context")), id);
        return questions.stream().map(q -> new Turn(q.question(),
            assistant.refresh(user, q.question(), q.language(), q.pageContext()))).toList();
    }

    @Transactional
    public void delete(CurrentUser user, UUID id) {
        requireRole(user);
        int deleted = jdbc.update("""
            DELETE FROM assistant_conversation
            WHERE id = ? AND employee_id = ? AND role = ? AND created_at > now() - interval '90 days'
            """, id, user.employeeId(), user.role().name());
        if (deleted == 0) throw ApiException.notFound("Conversation");
    }

    @Scheduled(fixedDelay = 3600000, initialDelay = 0)
    public void purgeExpired() {
        jdbc.update("DELETE FROM assistant_conversation WHERE created_at <= now() - interval '90 days'");
    }

    private void lockOwned(CurrentUser user, UUID id) {
        requireRole(user);
        List<UUID> rows = jdbc.query("""
            SELECT id FROM assistant_conversation
            WHERE id = ? AND employee_id = ? AND role = ? AND created_at > now() - interval '90 days'
            FOR UPDATE
            """, (rs, row) -> rs.getObject("id", UUID.class), id, user.employeeId(), user.role().name());
        if (rows.isEmpty()) throw ApiException.notFound("Conversation");
    }

    private void requireOwned(CurrentUser user, UUID id) {
        requireRole(user);
        Integer count = jdbc.queryForObject("""
            SELECT count(*) FROM assistant_conversation
            WHERE id = ? AND employee_id = ? AND role = ? AND created_at > now() - interval '90 days'
            """, Integer.class, id, user.employeeId(), user.role().name());
        if (count == null || count == 0) throw ApiException.notFound("Conversation");
    }

    private static void requireRole(CurrentUser user) {
        user.require(AppRole.EMPLOYEE, AppRole.MANAGER, AppRole.TRAINING);
    }
}
