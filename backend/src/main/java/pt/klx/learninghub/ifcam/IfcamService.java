package pt.klx.learninghub.ifcam;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.klx.learninghub.audit.AuditService;
import pt.klx.learninghub.config.ConfigService;
import pt.klx.learninghub.ifcam.IfcamSyncEngine.Output;
import pt.klx.learninghub.shared.api.ApiException;
import pt.klx.learninghub.shared.model.SnapshotService;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Runs, stores and serves IFCAM synchronizations (Training only). */
@Service
public class IfcamService {

    public record RunSummary(long id, Instant runAt, String actor, String referenceDate, Map<String, Object> stats) {
    }

    private final JdbcTemplate jdbc;
    private final SnapshotService snapshots;
    private final ConfigService config;
    private final AuditService audit;
    private final JsonMapper json;

    public IfcamService(JdbcTemplate jdbc, SnapshotService snapshots, ConfigService config, AuditService audit,
                        JsonMapper json) {
        this.jdbc = jdbc;
        this.snapshots = snapshots;
        this.config = config;
        this.audit = audit;
        this.json = json;
    }

    public Output compute() {
        List<Map<String, String>> previous = jdbc.query("SELECT data::text FROM ifcam_previous_directory ORDER BY row_no",
            (rs, i) -> json.readValue(rs.getString(1), new TypeReference<LinkedHashMap<String, String>>() { }));
        if (previous.isEmpty()) {
            throw ApiException.conflict("ifcam.noPreviousDirectory", "The previous directory has not been loaded");
        }
        Map<String, Long> aliases = new HashMap<>();
        jdbc.query("SELECT email, employee_id FROM employee_alias", rs -> {
            aliases.put(rs.getString(1), rs.getLong(2));
        });
        Map<String, Long> movementExt = new HashMap<>();
        Map<Long, List<String>> movementsByEmployee = new HashMap<>();
        jdbc.query("SELECT movement_id, external_id_before, applied_employee_id FROM employee_movement WHERE applied_at IS NOT NULL ORDER BY movement_id",
            rs -> {
                long emp = rs.getLong(3);
                if (rs.wasNull()) {
                    return;
                }
                if (rs.getString(2) != null) {
                    movementExt.put(rs.getString(2), emp);
                }
                movementsByEmployee.computeIfAbsent(emp, k -> new ArrayList<>()).add(rs.getString(1));
            });
        Map<Long, String> hrFile = new HashMap<>();
        jdbc.query("SELECT id, source_file FROM employee", rs -> {
            hrFile.put(rs.getLong(1), rs.getString(2));
        });
        return IfcamSyncEngine.run(new IfcamSyncEngine.Inputs(previous, snapshots.get(), config.settings(), aliases,
            movementExt, movementsByEmployee, hrFile), json);
    }

    @Transactional
    public RunSummary run(String actor, String role) {
        Output o = compute();
        String ref = config.settings().referenceDate().toString();
        Long id = jdbc.queryForObject("""
            INSERT INTO ifcam_run (actor, reference_date, directory_csv, change_report, stats, exceptions)
            VALUES (?,?::date,?,?,?::jsonb,?::jsonb) RETURNING id""", Long.class,
            actor, ref, o.directoryCsv(), o.changeReportCsv(), json.writeValueAsString(o.stats()),
            json.writeValueAsString(o.exceptions()));
        Map<String, Object> details = new LinkedHashMap<>(o.stats());
        details.put("referenceDate", ref);
        audit.record(new AuditService.Entry(actor, role, "IFCAM_SYNC", "ifcam_run", String.valueOf(id), null,
            null, null, null, null, details));
        return summary(id);
    }

    public List<RunSummary> runs() {
        return jdbc.query("SELECT id FROM ifcam_run ORDER BY id DESC LIMIT 20", (rs, i) -> rs.getLong(1))
            .stream().map(this::summary).toList();
    }

    public RunSummary summary(long id) {
        return jdbc.query("SELECT id, run_at, actor, reference_date, stats::text FROM ifcam_run WHERE id = ?",
            rs -> {
                if (!rs.next()) {
                    throw ApiException.notFound("IFCAM run");
                }
                return new RunSummary(rs.getLong(1), rs.getTimestamp(2).toInstant(), rs.getString(3), rs.getString(4),
                    json.readValue(rs.getString(5), new TypeReference<Map<String, Object>>() { }));
            }, id);
    }

    public byte[] file(long id, boolean directory) {
        List<byte[]> b = jdbc.query("SELECT " + (directory ? "directory_csv" : "change_report") + " FROM ifcam_run WHERE id = ?",
            (rs, i) -> rs.getBytes(1), id);
        if (b.isEmpty()) {
            throw ApiException.notFound("IFCAM run");
        }
        return b.get(0);
    }

    public List<Map<String, Object>> exceptions(long id) {
        List<String> e = jdbc.queryForList("SELECT exceptions::text FROM ifcam_run WHERE id = ?", String.class, id);
        if (e.isEmpty()) {
            throw ApiException.notFound("IFCAM run");
        }
        return json.readValue(e.get(0), new TypeReference<List<Map<String, Object>>>() { });
    }
}
