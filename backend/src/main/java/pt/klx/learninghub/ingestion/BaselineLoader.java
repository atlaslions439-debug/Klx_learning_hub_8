package pt.klx.learninghub.ingestion;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.klx.learninghub.audit.AuditService;
import pt.klx.learninghub.config.ConfigService;
import pt.klx.learninghub.shared.DataVersion;
import pt.klx.learninghub.shared.api.ApiException;
import pt.klx.learninghub.shared.util.Parse;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Step 1 of the baseline protocol (FD §4.1): load every supplied dataset into a clean database, apply the
 * effective movements once, and mark the state INITIALIZED without retrospective notifications.
 * Refuses to run on a database that already holds employees: re-baselining is a database restore, never a delete.
 */
@Service
public class BaselineLoader {

    private static final Logger log = LoggerFactory.getLogger(BaselineLoader.class);
    private static final String HR_FILE = "KLx360_Employee";

    private final JdbcTemplate jdbc;
    private final DataFiles files;
    private final ProviderImportService providers;
    private final ConfigService config;
    private final AuditService audit;
    private final DataVersion version;
    private final JsonMapper json;

    public BaselineLoader(JdbcTemplate jdbc, DataFiles files, ProviderImportService providers, ConfigService config,
                          AuditService audit, DataVersion version, JsonMapper json) {
        this.jdbc = jdbc;
        this.files = files;
        this.providers = providers;
        this.config = config;
        this.audit = audit;
        this.version = version;
        this.json = json;
    }

    public boolean initialized() {
        return "true".equals(jdbc.queryForObject(
            "SELECT state_value FROM system_state WHERE state_key = 'INITIALIZED'", String.class));
    }

    /** A mutable HR person keyed by the literal HR headers, so movements can patch the same fields. */
    private static final class Person {
        final Map<String, String> f = new LinkedHashMap<>();
        String sourceFile;
        int sourceRow;
        Long id;
        String externalIdBefore;

        String get(String k) {
            return Parse.text(f.get(k));
        }

        Set<String> emails() {
            Set<String> s = new HashSet<>();
            for (String k : List.of("Email K Lx", "Email", "Client Email")) {
                String e = Parse.email(f.get(k));
                if (e != null) {
                    s.add(e);
                }
            }
            return s;
        }

        String currentEmail() {
            for (String k : List.of("Email K Lx", "Email", "Client Email")) {
                String e = Parse.email(f.get(k));
                if (e != null) {
                    return e;
                }
            }
            return null;
        }
    }

    @Transactional
    public Map<String, Object> initialize(String actor, String role) {
        if (initialized() || jdbc.queryForObject("SELECT count(*) FROM employee", Integer.class) > 0) {
            throw ApiException.conflict("baseline.alreadyInitialized",
                "The baseline is already loaded; restore the saved snapshot to start again");
        }
        if (!files.available()) {
            throw new ApiException(org.springframework.http.HttpStatus.SERVICE_UNAVAILABLE, "baseline.datasetMissing",
                "Dataset folder not found");
        }
        LocalDate ref = config.settings().referenceDate();
        Map<String, Object> stats = new LinkedHashMap<>();

        loadReferenceWorkbooks();
        Map<String, String> buAlias = new HashMap<>();
        jdbc.query("SELECT source_bu, canonical_bu FROM bu_alias", rs -> {
            buAlias.put(rs.getString(1), rs.getString(2));
        });

        // ---- HR register: one selected record per person
        Path hrPath = files.find(DataFiles.REF, HR_FILE);
        List<Person> people = new ArrayList<>();
        for (Tabular.Row_ r : Tabular.xlsx(files.read(hrPath)).rows()) {
            if (Parse.text(r.get("Full Name")) == null) {
                continue;   // blank prepared rows
            }
            Person p = new Person();
            p.f.putAll(r.values());
            p.sourceFile = hrPath.getFileName().toString();
            p.sourceRow = r.row();
            people.add(p);
        }
        stats.put("hrPersons", people.size());

        // ---- movements (idempotent by MovementID, applied when effective on or before the reference date)
        Path movPath = files.find(DataFiles.COMP, "Employee_Movements");
        Map<String, Person> byEmail = indexByEmail(people);
        Map<String, String> movementAliases = new HashMap<>();
        Map<String, Person> movementPerson = new HashMap<>();
        int applied = 0;
        for (Tabular.Row_ r : Tabular.csv(files.read(movPath), ',').rows()) {
            String id = r.get("MovementID");
            LocalDate eff = Parse.date(r.get("EffectiveDate"));
            JsonNode before = json.readTree(Parse.nz(Parse.text(r.get("BeforeJSON"))).isEmpty() ? "{}" : r.get("BeforeJSON"));
            JsonNode after = json.readTree(Parse.nz(Parse.text(r.get("AfterJSON"))).isEmpty() ? "{}" : r.get("AfterJSON"));
            jdbc.update("""
                INSERT INTO employee_movement (movement_id, scenario, effective_date, email_before, external_id_before,
                  before_json, after_json) VALUES (?,?,?,?,?,?::jsonb,?::jsonb)""",
                id, r.get("Scenario"), eff, Parse.email(r.get("EmployeeEmailBefore")),
                Parse.text(r.get("EmployeeExternalIDBefore")), before.toString(), after.toString());
            if (eff == null || eff.isAfter(ref)) {
                continue;
            }
            Person target;
            String emailBefore = Parse.email(r.get("EmployeeEmailBefore"));
            if (emailBefore == null) {
                target = new Person();          // New Joiner
                target.sourceFile = movPath.getFileName().toString();
                target.sourceRow = r.row();
                people.add(target);
            } else {
                target = byEmail.get(emailBefore);
                if (target == null) {
                    diag(movPath, r.row(), "WARNING", "MOVEMENT_UNRESOLVED", "Movement person not found", emailBefore);
                    continue;
                }
                target.externalIdBefore = Parse.text(r.get("EmployeeExternalIDBefore"));
            }
            for (Map.Entry<String, JsonNode> e : after.properties()) {
                JsonNode v = e.getValue();
                target.f.put(e.getKey(), v.isNull() ? "" : v.isBoolean() ? (v.booleanValue() ? "1" : "0") : v.asString());
            }
            if (emailBefore != null) {
                for (String em : target.emails()) {
                    byEmail.put(em, target);
                }
                if (!target.emails().contains(emailBefore)) {
                    movementAliases.put(emailBefore, "x");
                    movementPerson.put(emailBefore, target);
                }
            }
            jdbc.update("UPDATE employee_movement SET applied_at = now() WHERE movement_id = ?", id);
            applied++;
        }
        stats.put("movementsApplied", applied);

        // ---- insert people
        Set<String> usedKeys = new HashSet<>();
        for (Person p : people) {
            String key = p.currentEmail() != null ? p.currentEmail() : "hr-row-" + p.sourceRow;
            if (!usedKeys.add(key)) {
                key = key + "#" + p.sourceRow;
                usedKeys.add(key);
            }
            String bu = p.get("Business Unit");
            String canonical = bu == null ? null : buAlias.getOrDefault(bu, bu);
            String primary = canonical == null ? null : canonical.split("[,;]")[0].trim();
            p.id = jdbc.queryForObject("""
                INSERT INTO employee (person_key, full_name, employee_type, internal_code, external_code, organization,
                  business_unit, primary_bu, other_bu, team, email, email_klx, client_email, profile, role, job_title,
                  manager_name, manager_email, entry_date, internalization_date, leave_date, is_active_flag, gender,
                  date_of_birth, source_file, source_row)
                VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?) RETURNING id""", Long.class,
                key, p.get("Full Name"), p.get("Employee Type"), p.get("Internal KLx"), p.get("External KLx"),
                p.get("Organization"), canonical, primary, p.get("Other BU"), p.get("Team"), Parse.email(p.get("Email")),
                Parse.email(p.get("Email K Lx")), Parse.email(p.get("Client Email")), p.get("Profile"), p.get("Role"),
                p.get("Job Title"), p.get("Manager"), Parse.email(p.get("Manager Email")), Parse.date(p.get("Entry Date")),
                Parse.date(p.get("Internalization Date")), Parse.date(p.get("Leave Date")), Parse.bool(p.get("Is Active")),
                p.get("Gender"), Parse.date(p.get("Date Of Birth")), p.sourceFile, p.sourceRow);
        }

        // ---- aliases: HR e-mails; an address claimed by two people is ambiguous and never resolves
        Map<String, Set<Long>> claims = new HashMap<>();
        for (Person p : people) {
            for (String em : p.emails()) {
                claims.computeIfAbsent(em, k -> new HashSet<>()).add(p.id);
            }
        }
        Map<String, Long> alias = new HashMap<>();
        claims.forEach((em, ids) -> {
            if (ids.size() == 1) {
                alias.put(em, ids.iterator().next());
            } else {
                diag(hrPath, null, "WARNING", "AMBIGUOUS_HR_EMAIL", "E-mail shared by " + ids.size() + " HR records", em);
            }
        });
        alias.forEach((em, id) -> jdbc.update("INSERT INTO employee_alias VALUES (?,?, 'HR')", em, id));
        movementPerson.forEach((em, p) -> {
            if (!alias.containsKey(em)) {
                jdbc.update("INSERT INTO employee_alias VALUES (?,?, 'MOVEMENT') ON CONFLICT DO NOTHING", em, p.id);
                alias.put(em, p.id);
            }
        });

        jdbc.update("""
            UPDATE employee_movement m SET applied_employee_id = a.employee_id FROM employee_alias a
            WHERE m.applied_at IS NOT NULL AND a.email = m.email_before""");
        jdbc.update("""
            UPDATE employee_movement m SET applied_employee_id = e.id FROM employee e
            WHERE m.applied_at IS NOT NULL AND m.email_before IS NULL AND e.source_file LIKE 'Employee_Movements%'""");

        // ---- contract history: never adds headcount; its e-mails become aliases of the same PersonReference
        Path histPath = files.find(DataFiles.COMP, "Employee_Contract_History");
        int histAliases = 0;
        for (Tabular.Row_ r : Tabular.csv(files.read(histPath), ',').rows()) {
            jdbc.update("INSERT INTO contract_history (person_reference, source_row, data) VALUES (?,?,?::jsonb)",
                Parse.email(r.get("PersonReference")), r.row(), json.writeValueAsString(r.values()));
            Long owner = alias.get(Parse.email(r.get("PersonReference")));
            if (owner == null) {
                continue;
            }
            for (String k : List.of("Email K Lx", "Email", "Client Email")) {
                String em = Parse.email(r.get(k));
                if (em != null && !alias.containsKey(em)) {
                    jdbc.update("INSERT INTO employee_alias VALUES (?,?, 'CONTRACT_HISTORY')", em, owner);
                    alias.put(em, owner);
                    histAliases++;
                } else if (em != null && !alias.get(em).equals(owner)) {
                    diag(histPath, r.row(), "WARNING", "CONFLICTING_HISTORY_EMAIL", "History e-mail belongs to another person", em);
                }
            }
        }
        stats.put("historyAliases", histAliases);

        // ---- manager hierarchy (RBAC): resolved, not self, cycles removed
        stats.put("managerLinks", linkManagers(people, alias, hrPath));

        loadCatalogue();
        loadFixtures(alias);
        loadPreviousDirectory();

        // ---- provider activity, imported like any later upload (same idempotent path)
        for (String[] f : List.of(new String[] {DataFiles.REF, "20261118_Extract_IFCAM"},
            new String[] {DataFiles.REF, "LinkedIn_LearnerDetail"}, new String[] {DataFiles.REF, "Pluralsight_CourseSummary"},
            new String[] {DataFiles.COMP, "Supplementary_Learning_Activity"})) {
            Path p = files.find(f[0], f[1]);
            stats.put(f[1], providers.importFile(p.getFileName().toString(), files.read(p), actor, role));
        }

        // ---- approver identities: Training alone configures them later
        Long pedro = alias.get("pedro.almeida.luar.00030@example.invalid");
        if (pedro != null) {
            jdbc.update("INSERT INTO approver_config (approval_role, employee_id, updated_by) VALUES ('TRAINING',?,?),('FINANCE',?,?)",
                pedro, actor, pedro, actor);
        }

        jdbc.update("UPDATE system_state SET state_value = 'pending-seen', updated_at = now() WHERE state_key = 'INITIALIZED'");
        audit.record(new AuditService.Entry(actor, role, "BASELINE_INITIALIZED", "system_state", "INITIALIZED", null,
            null, null, null, null, stats));
        version.bump();
        log.info("Baseline loaded: {}", stats);
        return stats;
    }

    private Map<String, Person> indexByEmail(List<Person> people) {
        Map<String, Person> m = new HashMap<>();
        for (Person p : people) {
            for (String e : p.emails()) {
                m.putIfAbsent(e, p);
            }
        }
        return m;
    }

    private int linkManagers(List<Person> people, Map<String, Long> alias, Path hrPath) {
        Map<Long, Long> edges = new LinkedHashMap<>();
        for (Person p : people) {
            String me = Parse.email(p.get("Manager Email"));
            if (me == null) {
                continue;
            }
            Long m = alias.get(me);
            if (m == null) {
                diag(hrPath, p.sourceRow, "INFO", "MANAGER_UNRESOLVED", "Manager reference not found in HR", me);
            } else if (m.equals(p.id)) {
                diag(hrPath, p.sourceRow, "WARNING", "MANAGER_SELF_LINK", "Self-managed record; link removed", me);
            } else {
                edges.put(p.id, m);
            }
        }
        // break cycles: remove the edge of the lowest employee id found in each cycle
        for (Long start : new ArrayList<>(edges.keySet())) {
            List<Long> path = new ArrayList<>();
            Long cur = start;
            while (cur != null && edges.containsKey(cur) && !path.contains(cur)) {
                path.add(cur);
                cur = edges.get(cur);
            }
            if (cur != null && path.contains(cur)) {
                List<Long> cycle = path.subList(path.indexOf(cur), path.size());
                Long victim = cycle.stream().min(Long::compare).orElseThrow();
                edges.remove(victim);
                diag(hrPath, null, "WARNING", "MANAGER_CYCLE", "Manager cycle removed at employee " + victim, String.valueOf(victim));
            }
        }
        edges.forEach((e, m) -> jdbc.update("UPDATE employee SET manager_id = ? WHERE id = ?", m, e));
        return edges.size();
    }

    private void loadReferenceWorkbooks() {
        for (Tabular.Row_ r : Tabular.xlsx(files.read(files.find(DataFiles.REF, "Referencial_IFCAM_Structure"))).rows()) {
            jdbc.update("INSERT INTO ifcam_structure VALUES (?,?)", Parse.text(r.get("BU KLx 360")), Parse.text(r.get("Structure Name")));
        }
        for (Tabular.Row_ r : Tabular.xlsx(files.read(files.find(DataFiles.REF, "IFCAM_PIFOR_Training_List"))).rows()) {
            List<String> v = new ArrayList<>(r.values().values());
            jdbc.update("INSERT INTO pifor_target_group VALUES (?,?,?)", Parse.text(v.get(1)), Parse.text(v.get(0)), Parse.nz(v.get(2)));
        }
    }

    private void loadCatalogue() {
        for (Tabular.Row_ r : Tabular.csv(files.read(files.find(DataFiles.COMP, "Training_Catalogue")), ',').rows()) {
            jdbc.update("""
                INSERT INTO course (course_id, provider, provider_content_id, title, category, duration_hours, cost_eur,
                  active, external_url, url_provenance) VALUES (?,?,?,?,?,?,?,?,?,?)""",
                r.get("CourseID"), r.get("Provider"), Parse.text(r.get("ProviderContentID")), r.get("Title"),
                Parse.text(r.get("Category")), Parse.decimal(r.get("DurationHours")),
                orZero(Parse.decimal(r.get("CostEUR"))), Parse.bool(r.get("Active")), Parse.text(r.get("ExternalURL")),
                Parse.text(r.get("URLProvenance")));
        }
        for (Tabular.Row_ r : Tabular.csv(files.read(files.find(DataFiles.COMP, "PIFOR_Course_Mapping")), ',').rows()) {
            jdbc.update("INSERT INTO pifor_course_mapping VALUES (?,?,?,?)", r.get("PIFORCode").trim(), r.get("CourseID"),
                Parse.text(r.get("ProviderContentID")), Integer.parseInt(r.get("InitialDeadlineDays").trim()));
        }
    }

    private void loadFixtures(Map<String, Long> alias) {
        Path asg = files.find(DataFiles.COMP, "Training_Assignments");
        for (Tabular.Row_ r : Tabular.csv(files.read(asg), ',').rows()) {
            Long emp = alias.get(Parse.email(r.get("EmployeeEmail")));
            if (emp == null) {
                diag(asg, r.row(), "WARNING", "IDENTITY_UNMATCHED", "Assignment employee not found", Parse.email(r.get("EmployeeEmail")));
                continue;
            }
            String type = switch (r.get("Type").trim()) {
                case "Mandatory" -> "MANDATORY";
                case "Recommendation" -> "RECOMMENDATION";
                default -> "VOLUNTARY";
            };
            jdbc.update("""
                INSERT INTO assignment (source_id, employee_id, course_id, assignment_type, assigned_date, target_date,
                  assigned_by, assigned_by_role) VALUES (?,?,?,?,?,?,?,?)""",
                r.get("AssignmentID"), emp, r.get("CourseID"), type, Parse.date(r.get("AssignedDate")),
                Parse.date(r.get("TargetDate")), "seed:" + asg.getFileName(), "SYSTEM");
        }

        Path certs = files.find(DataFiles.COMP, "Certifications");
        for (Tabular.Row_ r : Tabular.csv(files.read(certs), ',').rows()) {
            Long emp = alias.get(Parse.email(r.get("EmployeeEmail")));
            if (emp == null) {
                diag(certs, r.row(), "WARNING", "IDENTITY_UNMATCHED", "Certification employee not found", Parse.email(r.get("EmployeeEmail")));
                continue;
            }
            String state = switch (Parse.nz(r.get("ValidationState")).trim()) {
                case "Validated" -> "VALIDATED";
                case "Rejected" -> "REJECTED";
                default -> "PENDING";
            };
            jdbc.update("""
                INSERT INTO certification (id, employee_id, name, issuer, obtained_date, expiry_date, role_relevant,
                  validation_state, evidence_reference, cost_eur, provenance) VALUES (?,?,?,?,?,?,?,?,?,?,?)""",
                r.get("CertificationID"), emp, r.get("Name"), r.get("Issuer"), Parse.date(r.get("ObtainedDate")),
                Parse.date(r.get("ExpirationDate")), Parse.bool(r.get("RoleRelevant")), state,
                r.get("EvidenceReference"), orZero(Parse.decimal(r.get("CostEUR"))), Parse.text(r.get("Provenance")));
        }

        Path req = files.find(DataFiles.COMP, "Training_Requests");
        for (Tabular.Row_ r : Tabular.csv(files.read(req), ',').rows()) {
            Long emp = alias.get(Parse.email(r.get("EmployeeEmail")));
            if (emp == null) {
                diag(req, r.row(), "WARNING", "IDENTITY_UNMATCHED", "Request employee not found", Parse.email(r.get("EmployeeEmail")));
                continue;
            }
            jdbc.update("""
                INSERT INTO training_request (id, employee_id, course_id, request_date, cost_eur, currency, justification,
                  seeded_state, provenance) VALUES (?,?,?,?,?,?,?,?,?)""",
                r.get("RequestID"), emp, r.get("CourseID"), Parse.date(r.get("RequestDate")),
                orZero(Parse.decimal(r.get("CostEUR"))), "EUR", Parse.nz(r.get("Justification")),
                Parse.text(r.get("State")), Parse.text(r.get("Provenance")));
        }
        for (Tabular.Row_ r : Tabular.csv(files.read(files.find(DataFiles.COMP, "Training_Approvals")), ',').rows()) {
            jdbc.update("""
                INSERT INTO approval_decision (source_id, request_id, sequence, approval_role, decision, decision_date)
                SELECT ?,?,?,?,?,? WHERE EXISTS (SELECT 1 FROM training_request WHERE id = ?)""",
                r.get("ApprovalID"), r.get("RequestID"), Integer.parseInt(r.get("Sequence").trim()),
                r.get("Role").trim().toUpperCase(), r.get("Decision").trim().toUpperCase(),
                Parse.date(r.get("DecisionDate")), r.get("RequestID"));
        }

        Path acc = files.find(DataFiles.COMP, "Platform_Access");
        for (Tabular.Row_ r : Tabular.csv(files.read(acc), ',').rows()) {
            jdbc.update("INSERT INTO platform_access VALUES (?,?,?,?,?,?)", r.get("AccessID"),
                alias.get(Parse.email(r.get("EmployeeEmail"))), Parse.email(r.get("EmployeeEmail")),
                r.get("Provider").trim(), r.get("State").trim(), Parse.date(r.get("RenewalDate")));
        }

        for (Tabular.Row_ r : Tabular.csv(files.read(files.find(DataFiles.COMP, "Learning_Paths.csv")), ',').rows()) {
            jdbc.update("INSERT INTO learning_path VALUES (?,?) ON CONFLICT DO NOTHING", r.get("PathID"), r.get("PathName"));
            jdbc.update("INSERT INTO learning_path_module VALUES (?,?,?,?,?)", r.get("PathID"), r.get("ModuleID"),
                r.get("CourseID"), Parse.bool(r.get("Mandatory")), Integer.parseInt(r.get("Sequence").trim()));
        }
        Path lpa = files.find(DataFiles.COMP, "Learning_Path_Assignments");
        for (Tabular.Row_ r : Tabular.csv(files.read(lpa), ',').rows()) {
            Long emp = alias.get(Parse.email(r.get("EmployeeEmail")));
            if (emp == null) {
                diag(lpa, r.row(), "WARNING", "IDENTITY_UNMATCHED", "Path assignment employee not found", Parse.email(r.get("EmployeeEmail")));
                continue;
            }
            jdbc.update("INSERT INTO learning_path_assignment VALUES (?,?,?,?,?)", r.get("PathAssignmentID"), emp,
                r.get("PathID"), Parse.date(r.get("AssignedDate")), Parse.date(r.get("TargetDate")));
        }
    }

    private void loadPreviousDirectory() {
        Tabular.Table t = Tabular.csv(files.read(files.find(DataFiles.REF, "generic_KLx_AC_PIFOR")), ';');
        int n = 0;
        for (Tabular.Row_ r : t.rows()) {
            jdbc.update("INSERT INTO ifcam_previous_directory VALUES (?, ?::jsonb)", ++n, json.writeValueAsString(r.values()));
        }
    }

    private void diag(Path file, Integer row, String severity, String code, String message, String subject) {
        jdbc.update("INSERT INTO import_diagnostic (source_file, source_row, severity, code, message, subject) VALUES (?,?,?,?,?,?)",
            file.getFileName().toString(), row, severity, code, message, subject);
    }

    private static BigDecimal orZero(BigDecimal b) {
        return b == null ? BigDecimal.ZERO : b;
    }
}
