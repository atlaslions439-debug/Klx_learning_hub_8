package pt.klx.learninghub.shared.model;

import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import pt.klx.learninghub.shared.DataVersion;
import pt.klx.learninghub.shared.model.Model.Activity;
import pt.klx.learninghub.shared.model.Model.Assignment;
import pt.klx.learninghub.shared.model.Model.Certification;
import pt.klx.learninghub.shared.model.Model.Course;
import pt.klx.learninghub.shared.model.Model.Decision;
import pt.klx.learninghub.shared.model.Model.Employee;
import pt.klx.learninghub.shared.model.Model.PathAssignment;
import pt.klx.learninghub.shared.model.Model.PathModule;
import pt.klx.learninghub.shared.model.Model.PiforMapping;
import pt.klx.learninghub.shared.model.Model.PiforRule;
import pt.klx.learninghub.shared.model.Model.PlatformAccess;
import pt.klx.learninghub.shared.model.Model.Request;

/** Loads and caches the {@link Snapshot} for the current {@link DataVersion}. */
@Service
public class SnapshotService {

    private final JdbcTemplate jdbc;
    private final DataVersion version;
    private volatile Snapshot cached;

    public SnapshotService(JdbcTemplate jdbc, DataVersion version) {
        this.jdbc = jdbc;
        this.version = version;
    }

    public Snapshot get() {
        long v = version.get();
        Snapshot s = cached;
        if (s != null && s.version == v) {
            return s;
        }
        synchronized (this) {
            if (cached != null && cached.version == v) {
                return cached;
            }
            cached = load(v);
            return cached;
        }
    }

    private Snapshot load(long v) {
        List<Employee> employees = jdbc.query("SELECT * FROM employee ORDER BY id", (rs, i) -> new Employee(
            rs.getLong("id"), rs.getString("person_key"), rs.getString("full_name"), rs.getString("employee_type"),
            rs.getString("internal_code"), rs.getString("external_code"), rs.getString("organization"),
            rs.getString("business_unit"), rs.getString("primary_bu"), rs.getString("other_bu"), rs.getString("team"),
            rs.getString("email"), rs.getString("email_klx"), rs.getString("client_email"), rs.getString("profile"),
            rs.getString("role"), rs.getString("job_title"), rs.getString("manager_name"), rs.getString("manager_email"),
            nlong(rs, "manager_id"), d(rs, "entry_date"), d(rs, "internalization_date"), d(rs, "leave_date"),
            rs.getBoolean("is_active_flag"), rs.getString("gender"), d(rs, "date_of_birth"), rs.getInt("source_row")));

        List<Course> courses = jdbc.query("SELECT * FROM course ORDER BY course_id", (rs, i) -> new Course(
            rs.getString("course_id"), rs.getString("provider"), rs.getString("provider_content_id"),
            rs.getString("title"), rs.getString("description"), rs.getString("category"),
            rs.getBigDecimal("duration_hours"), rs.getBigDecimal("cost_eur"), rs.getBoolean("active"),
            rs.getString("external_url")));

        List<Activity> activities = jdbc.query("SELECT * FROM learning_activity ORDER BY id", (rs, i) -> new Activity(
            rs.getLong("id"), rs.getString("provider"), nlong(rs, "employee_id"), rs.getString("identity_status"),
            rs.getString("source_email"), rs.getString("content_id"), rs.getString("content_name"),
            rs.getString("course_id"), d(rs, "registration_start"), d(rs, "registration_end"),
            d(rs, "completion_date"), rs.getBoolean("completed"), rs.getBigDecimal("progress"),
            rs.getBigDecimal("hours"), rs.getBigDecimal("estimated_hours"), d(rs, "activity_date"),
            rs.getString("request_id"), rs.getString("source_file"), rs.getInt("source_row")));

        List<Assignment> assignments = jdbc.query("SELECT * FROM assignment ORDER BY id", (rs, i) -> new Assignment(
            rs.getLong("id"), rs.getString("source_id"), rs.getLong("employee_id"), rs.getString("course_id"),
            rs.getString("assignment_type"), rs.getString("status"), d(rs, "assigned_date"), d(rs, "target_date"),
            rs.getString("assigned_by"), rs.getString("assigned_by_role")));

        List<Certification> certs = jdbc.query("SELECT * FROM certification ORDER BY id", (rs, i) -> new Certification(
            rs.getString("id"), rs.getLong("employee_id"), rs.getString("name"), rs.getString("issuer"),
            d(rs, "obtained_date"), d(rs, "expiry_date"), rs.getBoolean("role_relevant"),
            rs.getString("validation_state"), d(rs, "validated_at"), rs.getString("evidence_reference"),
            rs.getBigDecimal("cost_eur"), rs.getString("replaces_id")));

        Map<String, List<Decision>> decisions = new HashMap<>();
        jdbc.query("SELECT * FROM approval_decision ORDER BY request_id, sequence", rs -> {
            decisions.computeIfAbsent(rs.getString("request_id"), k -> new ArrayList<>()).add(new Decision(
                rs.getString("request_id"), rs.getInt("sequence"), rs.getString("approval_role"),
                rs.getString("decision"), d(rs, "decision_date"), rs.getString("actor")));
        });
        List<Request> requests = jdbc.query("SELECT * FROM training_request ORDER BY id", (rs, i) -> new Request(
            rs.getString("id"), rs.getLong("employee_id"), rs.getString("course_id"), rs.getString("certification_id"),
            d(rs, "request_date"), rs.getBigDecimal("cost_eur"), rs.getBigDecimal("duration_hours"),
            rs.getString("justification"), rs.getString("cost_centre"), rs.getString("seeded_state"),
            List.copyOf(decisions.getOrDefault(rs.getString("id"), List.of()))));

        List<PiforMapping> mappings = jdbc.query("SELECT * FROM pifor_course_mapping", (rs, i) -> new PiforMapping(
            rs.getString("pifor_code"), rs.getString("course_id"), rs.getInt("initial_deadline_days")));
        List<PiforRule> rules = jdbc.query("SELECT * FROM pifor_rule ORDER BY priority", (rs, i) -> new PiforRule(
            rs.getInt("priority"), rs.getString("category"), rs.getString("primary_bu"), rs.getString("role_regex"),
            rs.getString("target_group")));
        Map<String, String> groups = new HashMap<>();
        jdbc.query("SELECT target_group, codes FROM pifor_target_group", rs -> {
            groups.put(rs.getString(1), rs.getString(2));
        });
        Map<String, String> structures = new HashMap<>();
        jdbc.query("SELECT business_unit, structure_name FROM ifcam_structure", rs -> {
            structures.put(rs.getString(1), rs.getString(2));
        });
        List<PathModule> modules = jdbc.query("""
                SELECT m.*, p.path_name FROM learning_path_module m JOIN learning_path p USING (path_id)
                ORDER BY m.path_id, m.sequence""", (rs, i) -> new PathModule(rs.getString("path_id"),
            rs.getString("path_name"), rs.getString("module_id"), rs.getString("course_id"),
            rs.getBoolean("mandatory"), rs.getInt("sequence")));
        List<PathAssignment> pathAssignments = jdbc.query("SELECT * FROM learning_path_assignment ORDER BY id",
            (rs, i) -> new PathAssignment(rs.getString("id"), rs.getLong("employee_id"), rs.getString("path_id"),
                d(rs, "assigned_date"), d(rs, "target_date")));
        List<PlatformAccess> access = jdbc.query("SELECT * FROM platform_access ORDER BY id", (rs, i) ->
            new PlatformAccess(rs.getString("id"), nlong(rs, "employee_id"), rs.getString("source_email"),
                rs.getString("provider"), rs.getString("state"), d(rs, "renewal_date")));

        return new Snapshot(v, employees, courses, activities, assignments, certs, requests, mappings, rules, groups,
            structures, modules, pathAssignments, access);
    }

    private static LocalDate d(ResultSet rs, String col) throws SQLException {
        Date date = rs.getDate(col);
        return date == null ? null : date.toLocalDate();
    }

    private static Long nlong(ResultSet rs, String col) throws SQLException {
        long v = rs.getLong(col);
        return rs.wasNull() ? null : v;
    }
}
