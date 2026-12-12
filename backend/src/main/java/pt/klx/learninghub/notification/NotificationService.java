package pt.klx.learninghub.notification;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.klx.learninghub.compliance.ComplianceEngine;
import pt.klx.learninghub.compliance.ComplianceEngine.Obligation;
import pt.klx.learninghub.compliance.ComplianceService;
import pt.klx.learninghub.shared.model.Model.Employee;
import pt.klx.learninghub.shared.model.SnapshotService;
import pt.klx.learninghub.shared.security.AppRole;
import tools.jackson.databind.json.JsonMapper;

/**
 * In-application notifications (FD §2.6, AT06, ADR-12). The first load only records the current states;
 * afterwards each real event or status transition creates one notification. Re-processing an unchanged
 * event is absorbed by the unique dedup key or by the last-seen state.
 */
@Service
public class NotificationService {

    public record Notification(long id, String type, Map<String, Object> params, String link, String createdAt,
                               boolean read) {
    }

    private final JdbcTemplate jdbc;
    private final ComplianceService compliance;
    private final SnapshotService snapshots;
    private final JsonMapper json;

    public NotificationService(JdbcTemplate jdbc, ComplianceService compliance, SnapshotService snapshots,
                               JsonMapper json) {
        this.jdbc = jdbc;
        this.compliance = compliance;
        this.snapshots = snapshots;
        this.json = json;
    }

    public boolean initialized() {
        return "true".equals(jdbc.queryForObject(
            "SELECT state_value FROM system_state WHERE state_key = 'INITIALIZED'", String.class));
    }

    /** Records today's states as already known; no retrospective notification is created. */
    @Transactional
    public int establishBaseline() {
        int n = 0;
        for (Obligation o : compliance.result().obligations()) {
            jdbc.update("""
                INSERT INTO compliance_state_seen (obligation_key, employee_id, state) VALUES (?,?,?)
                ON CONFLICT (obligation_key) DO UPDATE SET state = EXCLUDED.state, updated_at = now()""",
                o.key(), o.employeeId(), o.state());
            n++;
        }
        jdbc.update("UPDATE system_state SET state_value = 'true', updated_at = now() WHERE state_key = 'INITIALIZED'");
        return n;
    }

    /** Creates a notification once per dedup key. Returns false if it already existed or before initialization. */
    public boolean notify(long recipientId, AppRole role, String type, Map<String, Object> params, String link,
                          String dedupKey) {
        if (!initialized()) {
            return false;
        }
        return jdbc.update("""
            INSERT INTO notification (recipient_id, recipient_role, type, params, link, dedup_key)
            VALUES (?,?,?,?::jsonb,?,?) ON CONFLICT (dedup_key) DO NOTHING""",
            recipientId, role.name(), type, json.writeValueAsString(params), link, dedupKey) == 1;
    }

    /**
     * Compares current obligation states with the last seen ones and notifies the employee and their manager
     * about new At Risk / Non-Compliant transitions. Unchanged states create nothing.
     */
    @Transactional
    public int detectTransitions() {
        if (!initialized()) {
            return 0;
        }
        Map<String, String> seen = new HashMap<>();
        jdbc.query("SELECT obligation_key, state FROM compliance_state_seen", rs -> {
            seen.put(rs.getString(1), rs.getString(2));
        });
        Map<Long, Employee> employees = snapshots.get().employees;
        int created = 0;
        List<Object[]> upserts = new ArrayList<>();
        for (Obligation o : compliance.result().obligations()) {
            String before = seen.get(o.key());
            if (o.state().equals(before)) {
                continue;
            }
            upserts.add(new Object[] {o.key(), o.employeeId(), o.state()});
            boolean worse = ComplianceEngine.AT_RISK.equals(o.state()) || ComplianceEngine.NON_COMPLIANT.equals(o.state());
            if (!worse) {
                continue;
            }
            String type = ComplianceEngine.AT_RISK.equals(o.state()) ? "COMPLIANCE_AT_RISK" : "COMPLIANCE_NON_COMPLIANT";
            Map<String, Object> params = new HashMap<>();
            params.put("courseId", o.courseId());
            params.put("certificationId", o.certificationId());
            params.put("targetDate", String.valueOf(o.targetDate()));
            params.put("employee", employees.get(o.employeeId()).fullName());
            String event = UUID.randomUUID().toString();
            if (notify(o.employeeId(), AppRole.EMPLOYEE, type, params, "/me", "T:" + o.key() + ":" + o.state() + ":" + event)) {
                created++;
            }
            Long manager = employees.get(o.employeeId()).managerId();
            if (manager != null && notify(manager, AppRole.MANAGER, type, params, "/team/" + o.employeeId(),
                "TM:" + o.key() + ":" + o.state() + ":" + event)) {
                created++;
            }
        }
        jdbc.batchUpdate("""
            INSERT INTO compliance_state_seen (obligation_key, employee_id, state) VALUES (?,?,?)
            ON CONFLICT (obligation_key) DO UPDATE SET state = EXCLUDED.state, updated_at = now()""", upserts);
        return created;
    }

    public List<Notification> list(long employeeId, AppRole role) {
        return jdbc.query("""
            SELECT id, type, params::text, link, created_at, read_at FROM notification
            WHERE recipient_id = ? AND recipient_role = ? ORDER BY created_at DESC, id DESC LIMIT 200""",
            (rs, i) -> new Notification(rs.getLong(1), rs.getString(2), parse(rs.getString(3)), rs.getString(4),
                rs.getTimestamp(5).toInstant().toString(), rs.getTimestamp(6) != null),
            employeeId, role.name());
    }

    public long unread(long employeeId, AppRole role) {
        return jdbc.queryForObject("SELECT count(*) FROM notification WHERE recipient_id = ? AND recipient_role = ? AND read_at IS NULL",
            Long.class, employeeId, role.name());
    }

    /** Marks as read only the caller's own notification (IDOR-safe: the WHERE clause carries the owner). */
    public boolean markRead(long id, long employeeId, AppRole role) {
        return jdbc.update("UPDATE notification SET read_at = now() WHERE id = ? AND recipient_id = ? AND recipient_role = ? AND read_at IS NULL",
            id, employeeId, role.name()) == 1;
    }

    public int markAllRead(long employeeId, AppRole role) {
        return jdbc.update("UPDATE notification SET read_at = now() WHERE recipient_id = ? AND recipient_role = ? AND read_at IS NULL",
            employeeId, role.name());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parse(String s) {
        return json.readValue(s, Map.class);
    }
}
