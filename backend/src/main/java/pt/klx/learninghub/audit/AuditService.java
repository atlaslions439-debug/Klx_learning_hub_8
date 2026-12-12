package pt.klx.learninghub.audit;

import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import tools.jackson.databind.json.JsonMapper;

/**
 * Append-only audit trail (FD §2.14, ADR-11). Rows can never be updated or deleted:
 * a database trigger rejects it.
 */
@Service
public class AuditService {

    public static final String SYSTEM = "system";

    private final JdbcTemplate jdbc;
    private final JsonMapper json;

    public AuditService(JdbcTemplate jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public record Entry(String actor, String actorRole, String action, String entityType, String entityId,
                        Long subjectEmployeeId, String sourceFile, Integer sourceRow,
                        Object before, Object after, Map<String, ?> details) {
    }

    public void record(Entry e) {
        jdbc.update("""
                INSERT INTO audit_event (actor, actor_role, action, entity_type, entity_id, subject_employee_id,
                    source_file, source_row, before_value, after_value, details)
                VALUES (?,?,?,?,?,?,?,?,?::jsonb,?::jsonb,?::jsonb)""",
            e.actor(), e.actorRole(), e.action(), e.entityType(), e.entityId(), e.subjectEmployeeId(),
            e.sourceFile(), e.sourceRow(), toJson(e.before()), toJson(e.after()), toJson(e.details()));
    }

    public void record(String actor, String role, String action, String entityType, String entityId,
                       Long subject, Object before, Object after) {
        record(new Entry(actor, role, action, entityType, entityId, subject, null, null, before, after, null));
    }

    private String toJson(Object o) {
        return o == null ? null : json.writeValueAsString(o);
    }
}
