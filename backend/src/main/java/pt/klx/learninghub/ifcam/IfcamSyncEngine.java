package pt.klx.learninghub.ifcam;

import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVPrinter;
import org.apache.commons.csv.QuoteMode;

import pt.klx.learninghub.compliance.Pifor;
import pt.klx.learninghub.config.ConfigService.Settings;
import pt.klx.learninghub.shared.model.Model.Employee;
import pt.klx.learninghub.shared.model.Snapshot;
import pt.klx.learninghub.shared.util.Parse;
import tools.jackson.databind.json.JsonMapper;

/**
 * Full IFCAM directory synchronization (FD §2.3, §3.5, §3.9, §3.10). Pure: the same previous directory,
 * HR state and settings always give byte-identical outputs, so repeated runs never accumulate.
 */
public final class IfcamSyncEngine {

    public static final List<String> COLUMNS = List.of("ExternalId", "Login", "LastName", "FirstName", "Mail",
        "Import_DomainExternalId", "Structures.Structure.ExternalId", "Import_CodeProfils", "Prefix", "PositionTitle",
        "JobStartedOn#", "Category", "ManagerExternalId#", "Code", "PasswordClear!", "Gender", "BornOn",
        "DomainStartedOn#", "StartedOn#", "FinishedOn#", "Language!", "OptionalField1", "OptionalField2",
        "OptionalField3", "OptionalField4#", "OptionalEnumField4#", "OptionalField5", "ImportName");

    static final Map<String, String> RENAMES = Map.of("ExternalID", "ExternalId", "Email", "Mail",
        "JobStartedOn", "JobStartedOn#", "ManagerExternalId", "ManagerExternalId#", "DomainStartedOn",
        "DomainStartedOn#", "StartedOn", "StartedOn#", "FinishedOn", "FinishedOn#", "OptionalEnumField42",
        "OptionalEnumField4#");

    public record Change(String externalId, String action, String field, String before, String after) {
    }

    public record Exception_(String externalId, String code, String detail) {
    }

    /** Field provenance for AT14: where each exported row came from. */
    public record Trace(String externalId, Long employeeId, Integer previousRow, String hrSourceFile,
                        Integer hrSourceRow, List<String> movementIds) {
    }

    public record Output(List<Map<String, String>> rows, List<Change> changes, List<Exception_> exceptions,
                         Map<String, Integer> stats, Map<String, Trace> traces, byte[] directoryCsv,
                         byte[] changeReportCsv) {
    }

    public record Inputs(List<Map<String, String>> previousRows, Snapshot snapshot, Settings settings,
                         Map<String, Long> aliases, Map<String, Long> movementExternalIds,
                         Map<Long, List<String>> movementsByEmployee, Map<Long, String> hrSourceFile) {
    }

    private IfcamSyncEngine() {
    }

    public static Output run(Inputs in, JsonMapper json) {
        Snapshot s = in.snapshot();
        Settings cfg = in.settings();
        LocalDate ref = cfg.referenceDate();
        List<Exception_> exceptions = new ArrayList<>();
        Map<String, Integer> stats = new TreeMap<>();

        // ---- 1. normalize the previous directory (schema/default operations never produce Modified events)
        List<Map<String, String>> previous = new ArrayList<>();
        for (Map<String, String> raw : in.previousRows()) {
            previous.add(normalizeRow(rename(raw)));
        }

        // ---- 2. match previous rows to current people
        Map<Integer, Long> rowPerson = new HashMap<>();
        Map<Long, Integer> personRow = new HashMap<>();
        for (int i = 0; i < previous.size(); i++) {
            Map<String, String> r = previous.get(i);
            Long id = in.movementExternalIds().get(r.get("ExternalId"));
            if (id == null) {
                id = in.aliases().get(Parse.email(r.get("Mail")));
            }
            if (id == null) {
                id = in.aliases().get(Parse.email(r.get("Login")));
            }
            if (id != null && personRow.containsKey(id)) {
                exceptions.add(new Exception_(r.get("ExternalId"), "DUPLICATE_DIRECTORY_IDENTITY",
                    "Person already matched by row " + (personRow.get(id) + 1)));
                id = null;
            }
            if (id != null) {
                rowPerson.put(i, id);
                personRow.put(id, i);
            }
        }

        // ---- 3. decide survivors, departures and additions
        List<Map<String, String>> out = new ArrayList<>();
        List<Long> outPerson = new ArrayList<>();
        List<Map<String, String>> before = new ArrayList<>();
        List<Change> changes = new ArrayList<>();
        Map<String, Trace> traces = new HashMap<>();
        Set<String> usedIds = new HashSet<>();
        previous.forEach(r -> usedIds.add(r.get("ExternalId")));

        for (int i = 0; i < previous.size(); i++) {
            Map<String, String> prev = previous.get(i);
            String extId = prev.get("ExternalId");
            Long id = rowPerson.get(i);
            Employee e = id == null ? null : s.employees.get(id);
            if (e == null) {
                exceptions.add(new Exception_(extId, "ABSENT_FROM_HR", "No HR person; previous row preserved"));
                out.add(new LinkedHashMap<>(prev));
                outPerson.add(null);
                before.add(prev);
                traces.put(extId, new Trace(extId, null, i + 2, null, null, List.of()));
                continue;
            }
            if (!e.isActive(ref)) {
                boolean departure = !e.activeFlag() || (e.leaveDate() != null && !e.leaveDate().isAfter(ref));
                if (departure) {
                    changes.add(new Change(extId, "Removed", "*", json.writeValueAsString(prev), ""));
                    stats.merge("removed", 1, Integer::sum);
                    traces.put(extId, trace(extId, e, i + 2, in));
                    continue;
                }
                exceptions.add(new Exception_(extId, "FUTURE_START", "Not yet active; previous row preserved"));
                out.add(new LinkedHashMap<>(prev));
                outPerson.add(e.id());
                before.add(prev);
                traces.put(extId, trace(extId, e, i + 2, in));
                continue;
            }
            Map<String, String> row = new LinkedHashMap<>(prev);
            applyCurrent(row, e, s, cfg, false, exceptions);
            out.add(row);
            outPerson.add(e.id());
            before.add(prev);
            traces.put(extId, trace(extId, e, i + 2, in));
        }

        List<Map<String, String>> additions = new ArrayList<>();
        List<Long> additionPerson = new ArrayList<>();
        for (Employee e : s.employees.values()) {
            if (!e.isActive(ref) || personRow.containsKey(e.id())) {
                continue;
            }
            String code = e.code();
            if (code == null) {
                exceptions.add(new Exception_(null, "NEW_WITHOUT_CODE", "Active person without KLx code: employee " + e.id()));
                continue;
            }
            String extId = cfg.ifcamNewPrefix() + code;
            if (!s.supportedBu(e.primaryBu())) {
                exceptions.add(new Exception_(extId, "QUARANTINED_UNKNOWN_BU",
                    "New record not exported: primary BU " + (e.primaryBu() == null ? "missing" : "unsupported")));
                continue;
            }
            if (!usedIds.add(extId)) {
                exceptions.add(new Exception_(extId, "CONFLICTING_EXTERNAL_ID", "Generated ExternalId already used"));
                continue;
            }
            Map<String, String> row = new LinkedHashMap<>();
            COLUMNS.forEach(c -> row.put(c, ""));
            row.put("ExternalId", extId);
            row.put("Import_DomainExternalId", cfg.ifcamDomain());
            row.put("Import_CodeProfils", "Apprenant");
            String g = genderCode(e.gender());
            row.put("Prefix", g);
            row.put("Gender", g);
            row.put("BornOn", Parse.dmy(e.dateOfBirth()));
            row.put("Language!", cfg.ifcamDefaultLanguage());
            row.put("OptionalEnumField4#", "1");
            applyCurrent(row, e, s, cfg, true, exceptions);
            additions.add(row);
            additionPerson.add(e.id());
            traces.put(extId, trace(extId, e, null, in));
        }
        // additions sorted lexically by ExternalId
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < additions.size(); i++) {
            order.add(i);
        }
        order.sort((a, b) -> additions.get(a).get("ExternalId").compareTo(additions.get(b).get("ExternalId")));
        int firstAddition = out.size();
        for (int i : order) {
            out.add(additions.get(i));
            outPerson.add(additionPerson.get(i));
        }

        // ---- 4. manager references must exist in the final export; PRM fallback; cycles broken
        Map<Long, String> extIdOf = new HashMap<>();
        Set<String> exported = new HashSet<>();
        for (int i = 0; i < out.size(); i++) {
            exported.add(out.get(i).get("ExternalId"));
            if (outPerson.get(i) != null) {
                extIdOf.put(outPerson.get(i), out.get(i).get("ExternalId"));
            }
        }
        String prm = cfg.prmFallbackExternalId();
        for (int i = 0; i < out.size(); i++) {
            Long pid = outPerson.get(i);
            Map<String, String> row = out.get(i);
            if (pid == null || !s.employees.get(pid).isActive(ref)) {
                // preserved rows: only invalid references are cleared
                String m = row.get("ManagerExternalId#");
                if (!m.isEmpty() && !exported.contains(m)) {
                    row.put("ManagerExternalId#", "");
                    exceptions.add(new Exception_(row.get("ExternalId"), "MANAGER_NOT_IN_EXPORT", "Invalid reference cleared"));
                }
                continue;
            }
            Employee e = s.employees.get(pid);
            Long mid = e.managerId();
            Employee m = mid == null ? null : s.employees.get(mid);
            String value = null;
            if (m != null && m.isActive(ref) && extIdOf.containsKey(m.id())) {
                value = extIdOf.get(m.id());
            } else if (prm != null && exported.contains(prm) && !prm.equals(row.get("ExternalId"))) {
                value = prm;
                exceptions.add(new Exception_(row.get("ExternalId"), "PRM_FALLBACK",
                    m == null ? "No usable HR manager; PRM fallback used" : "HR manager has no directory identity; PRM fallback used"));
            } else {
                value = "";
                exceptions.add(new Exception_(row.get("ExternalId"), "MANAGER_BLANK", "No manager and no usable fallback"));
            }
            row.put("ManagerExternalId#", value);
        }
        breakCycles(out, exceptions);

        // ---- 5. field-level comparison
        for (int i = 0; i < firstAddition; i++) {
            Map<String, String> b = before.get(i);
            Map<String, String> a = out.get(i);
            boolean modified = false;
            for (String c : COLUMNS) {
                String bv = cmp(c, b.get(c));
                String av = cmp(c, a.get(c));
                if (!bv.equals(av)) {
                    changes.add(new Change(a.get("ExternalId"), "Modified", c, b.get(c), a.get(c)));
                    modified = true;
                }
            }
            stats.merge(modified ? "modified" : "unchanged", 1, Integer::sum);
        }
        for (int i = firstAddition; i < out.size(); i++) {
            changes.add(new Change(out.get(i).get("ExternalId"), "Added", "*", "", json.writeValueAsString(out.get(i))));
            stats.merge("added", 1, Integer::sum);
        }
        stats.put("exported", out.size());
        stats.put("previous", previous.size());
        stats.put("exceptions", exceptions.size());
        return new Output(out, changes, exceptions, stats, traces, directoryCsv(out), changeReportCsv(changes));
    }

    /** Applies the explicit KLx rules for an active current person (FD §3.5, §3.10). */
    static void applyCurrent(Map<String, String> row, Employee e, Snapshot s, Settings cfg, boolean isNew,
                             List<Exception_> exceptions) {
        String email = e.currentEmail();
        if (email != null) {
            row.put("Login", email);
            row.put("Mail", email);
        }
        String[] tokens = e.fullName().trim().split("\\s+");
        row.put("FirstName", tokens[0]);
        row.put("LastName", String.join(" ", Arrays.copyOfRange(tokens, 1, tokens.length)));
        if (e.code() != null) {
            row.put("Code", e.code());
        }
        if (Parse.text(e.jobTitle()) != null) {
            row.put("PositionTitle", e.jobTitle().trim());
        }
        LocalDate started = e.internalizationDate() != null ? e.internalizationDate() : e.entryDate();
        if (started != null) {
            row.put("JobStartedOn#", Parse.dmy(started));
        }
        row.put("Category", e.category());
        if (s.supportedBu(e.primaryBu())) {
            row.put("Structures.Structure.ExternalId", s.structures.get(e.primaryBu()));
            Pifor.Match m = Pifor.resolve(e, e.primaryBu(), s.piforRules, s.targetGroupCodes);
            if (m == null) {
                row.put("OptionalField4#", "");
                exceptions.add(new Exception_(row.get("ExternalId"), "NO_PIFOR_RULE", "Empty PIFOR list"));
            } else {
                row.put("OptionalField4#", Pifor.join(m.codes()));
            }
        } else if (!isNew) {
            exceptions.add(new Exception_(row.get("ExternalId"), "UNKNOWN_BU_PRESERVED",
                "Primary BU " + (e.primaryBu() == null ? "missing" : "unsupported") + "; structure and PIFOR preserved"));
        }
        if (Parse.text(row.get("Import_CodeProfils")) == null) {
            row.put("Import_CodeProfils", "Apprenant");
        }
        String lang = Parse.nz(row.get("Language!")).trim();
        row.put("Language!", lang.equals("1") || lang.equals("2") ? lang : cfg.ifcamDefaultLanguage());
        row.put("PasswordClear!", "");
        row.put("OptionalField5", "");
        row.put("ImportName", "Generic");
    }

    static Map<String, String> rename(Map<String, String> raw) {
        Map<String, String> m = new LinkedHashMap<>();
        raw.forEach((k, v) -> {
            String key = k == null ? "" : k.trim();
            if (!key.isEmpty()) {
                m.put(RENAMES.getOrDefault(key, key), v);
            }
        });
        return m;
    }

    static Map<String, String> normalizeRow(Map<String, String> r) {
        Map<String, String> m = new LinkedHashMap<>();
        for (String c : COLUMNS) {
            m.put(c, Parse.nz(r.get(c)).trim());
        }
        m.put("PasswordClear!", "");
        m.put("OptionalField5", "");
        m.put("ImportName", "Generic");
        String lang = m.get("Language!");
        if (!lang.equals("1") && !lang.equals("2")) {
            m.put("Language!", "2");
        }
        m.put("OptionalField4#", Pifor.join(Pifor.normalize(m.get("OptionalField4#"))));
        return m;
    }

    private static String cmp(String column, String v) {
        String t = Parse.nz(v).trim();
        return "OptionalField4#".equals(column) ? Pifor.join(Pifor.normalize(t)) : t;
    }

    /** For a cycle, clear the edge of the earliest output row in that cycle and report it. */
    static void breakCycles(List<Map<String, String>> out, List<Exception_> exceptions) {
        Map<String, Integer> index = new HashMap<>();
        for (int i = 0; i < out.size(); i++) {
            index.put(out.get(i).get("ExternalId"), i);
        }
        for (int start = 0; start < out.size(); start++) {
            List<Integer> path = new ArrayList<>();
            Integer cur = start;
            while (cur != null && !path.contains(cur)) {
                path.add(cur);
                String m = out.get(cur).get("ManagerExternalId#");
                cur = m.isEmpty() ? null : index.get(m);
            }
            if (cur != null) {
                List<Integer> cycle = path.subList(path.indexOf(cur), path.size());
                int earliest = cycle.stream().min(Integer::compare).orElseThrow();
                exceptions.add(new Exception_(out.get(earliest).get("ExternalId"), "MANAGER_CYCLE_CLEARED",
                    "Manager cycle broken at the earliest output row"));
                out.get(earliest).put("ManagerExternalId#", "");
            }
        }
    }

    private static Trace trace(String extId, Employee e, Integer previousRow, Inputs in) {
        return new Trace(extId, e.id(), previousRow, in.hrSourceFile().get(e.id()), e.sourceRow(),
            in.movementsByEmployee().getOrDefault(e.id(), List.of()));
    }

    private static String genderCode(String gender) {
        if ("Male".equalsIgnoreCase(Parse.nz(gender).trim())) {
            return "1";
        }
        return "Female".equalsIgnoreCase(Parse.nz(gender).trim()) ? "2" : "";
    }

    static byte[] directoryCsv(List<Map<String, String>> rows) {
        CSVFormat f = CSVFormat.DEFAULT.builder().setDelimiter(';').setRecordSeparator("\r\n")
            .setQuoteMode(QuoteMode.MINIMAL).get();
        return write(f, COLUMNS, rows.stream().map(r -> COLUMNS.stream().map(r::get).toList()).toList());
    }

    static byte[] changeReportCsv(List<Change> changes) {
        CSVFormat f = CSVFormat.DEFAULT.builder().setDelimiter(',').setRecordSeparator("\r\n")
            .setQuoteMode(QuoteMode.MINIMAL).get();
        return write(f, List.of("ExternalId", "Action", "Field", "Before", "After"),
            changes.stream().map(c -> List.of(c.externalId(), c.action(), c.field(), c.before(), c.after())).toList());
    }

    private static byte[] write(CSVFormat f, List<String> header, List<List<String>> rows) {
        StringWriter w = new StringWriter();
        w.write('﻿');
        try (CSVPrinter p = new CSVPrinter(w, f)) {
            p.printRecord(header);
            for (List<String> r : rows) {
                p.printRecord(r);
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return w.toString().getBytes(StandardCharsets.UTF_8);
    }
}
