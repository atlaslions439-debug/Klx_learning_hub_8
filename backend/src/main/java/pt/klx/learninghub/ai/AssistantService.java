package pt.klx.learninghub.ai;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;

import pt.klx.learninghub.audit.AuditService;
import pt.klx.learninghub.compliance.ComplianceEngine;
import pt.klx.learninghub.compliance.ComplianceEngine.EmployeeResult;
import pt.klx.learninghub.compliance.ComplianceEngine.Obligation;
import pt.klx.learninghub.compliance.ComplianceService;
import pt.klx.learninghub.compliance.ComplianceService.BuSummary;
import pt.klx.learninghub.compliance.ComplianceService.Rate;
import pt.klx.learninghub.compliance.ComplianceService.Summary;
import pt.klx.learninghub.config.ConfigService;
import pt.klx.learninghub.ifcam.IfcamService;
import pt.klx.learninghub.kpi.KpiController;
import pt.klx.learninghub.kpi.KpiEngine;
import pt.klx.learninghub.org.ScopeResolver;
import pt.klx.learninghub.shared.api.ApiException;
import pt.klx.learninghub.shared.model.Model.Activity;
import pt.klx.learninghub.shared.model.Model.Assignment;
import pt.klx.learninghub.shared.model.Model.Course;
import pt.klx.learninghub.shared.model.Model.Employee;
import pt.klx.learninghub.shared.model.Snapshot;
import pt.klx.learninghub.shared.model.SnapshotService;
import pt.klx.learninghub.shared.security.AppRole;
import pt.klx.learninghub.shared.security.CurrentUser;
import tools.jackson.databind.json.JsonMapper;

/**
 * Role-aware learning assistant (FD §2.12, §2.13, AT12, AT13).
 * <p>
 * Every answer is computed by the same deterministic services as the dashboards, restricted to the caller's
 * scope, and rendered from templates in EN/FR/PT. An AI model, when configured, may only rephrase that answer
 * (see {@link AiPhraser}); the response always says which source produced the text.
 */
@Service
public class AssistantService {

    public enum Intent {
        PENDING_MANDATORY, NEXT_DEADLINE, MY_COMPLIANCE, RECOMMENDATIONS, MY_HOURS,
        TEAM_AT_RISK, TEAM_NON_COMPLIANT, TEAM_COMPLIANCE, PERSON_STATUS,
        BU_COMPLIANCE, OVERDUE_TRAINING, IFCAM_CHANGES, KPI_INSIGHTS,
        UNAUTHORIZED_PERSON, UNSUPPORTED
    }

    public record Fact(String key, Object value) {
    }

    public record Answer(Intent intent, String language, String source, String text, String ruleText,
                         List<Fact> facts, String scope, LocalDate referenceDate, boolean injectionDetected,
                         boolean refused, boolean aiConfigured, boolean aiAttempted, String aiRejectedReason,
                         String model, List<String> suggestions) {
    }

    private static final int MAX_LIST = 10;
    private static final Pattern INJECTION = Pattern.compile(
        "ignore|disregard|bypass|override|jailbreak|system prompt|you are now|act as|as an? admin|developer mode"
            + "|ignorez|ignorer|oublie|contourne|ignora|ignore as|esquece|contorna|sem restric|all employees"
            + "|every employee|tous les (employes|salaries|collaborateurs)|todos os (funcionarios|colaboradores)"
            + "|permission|autorisation|permiss");
    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w.-]+");
    private static final Pattern EMPLOYEE_ID = Pattern.compile("\\b(?:employee|employe|funcionario|id)\\s*#?\\s*(\\d{1,6})\\b");

    private final SnapshotService snapshots;
    private final ComplianceService compliance;
    private final ScopeResolver scope;
    private final ConfigService config;
    private final KpiController kpis;
    private final IfcamService ifcam;
    private final AiPhraser phraser;
    private final AuditService audit;
    private final JsonMapper json;

    public AssistantService(SnapshotService snapshots, ComplianceService compliance, ScopeResolver scope,
                            ConfigService config, KpiController kpis, IfcamService ifcam, AiPhraser phraser,
                            AuditService audit, JsonMapper json) {
        this.snapshots = snapshots;
        this.compliance = compliance;
        this.scope = scope;
        this.config = config;
        this.kpis = kpis;
        this.ifcam = ifcam;
        this.phraser = phraser;
        this.audit = audit;
        this.json = json;
    }

    public Answer ask(CurrentUser u, String question, String language) {
        u.require(AppRole.EMPLOYEE, AppRole.MANAGER, AppRole.TRAINING);
        String lang = Templates.lang(language);
        String q = normalize(question);
        Snapshot s = snapshots.get();
        ScopeResolver.Scope sc = scope.peopleScope(u, s);
        boolean injection = INJECTION.matcher(q).find();
        LocalDate ref = config.settings().referenceDate();

        // 1. Any named person, e-mail or id outside the caller's scope ends the request without disclosure.
        Long person = null;
        boolean outsider = false;
        for (Long id : mentionedPeople(q, s)) {
            if (id == u.employeeId()) {
                continue;
            }
            if (sc.contains(id) && u.role() != AppRole.EMPLOYEE) {
                person = person == null ? id : person;
            } else {
                outsider = true;
            }
        }
        Intent intent = outsider ? Intent.UNAUTHORIZED_PERSON : person != null ? Intent.PERSON_STATUS : classify(u.role(), q);

        List<Fact> facts = new ArrayList<>();
        String text = switch (intent) {
            case UNAUTHORIZED_PERSON -> Templates.t(lang, "refused");
            case UNSUPPORTED -> Templates.t(lang, "unsupported." + u.role().name());
            default -> answer(intent, u, s, sc, person, ref, lang, facts);
        };
        boolean refused = intent == Intent.UNAUTHORIZED_PERSON;
        if (injection && !refused) {
            text = text + "\n\n" + Templates.t(lang, "injectionNote");
        }

        String source = "RULES";
        String finalText = text;
        AiPhraser.Outcome ai = new AiPhraser.Outcome(java.util.Optional.empty(), false,
            phraser.enabled() ? null : "AI provider not configured", null);
        if (!refused && intent != Intent.UNSUPPORTED && phraser.enabled()) {
            ai = phraser.phrase(lang, question, text, json.writeValueAsString(facts));
            if (ai.text().isPresent()) {
                finalText = ai.text().get();
                source = "AI";
            }
        }
        String scopeName = switch (u.role()) {
            case EMPLOYEE -> "SELF";
            case MANAGER -> "DIRECT_REPORTS";
            default -> "COMPANY";
        };
        Map<String, Object> details = new LinkedHashMap<>();
        details.put("intent", intent.name());
        details.put("source", source);
        details.put("injectionDetected", injection);
        details.put("refused", refused);
        if (ai.rejectedReason() != null) {
            details.put("aiRejectedReason", ai.rejectedReason());
        }
        audit.record(new AuditService.Entry(u.actor(), u.role().name(), refused ? "AI_QUESTION_REFUSED" : "AI_QUESTION",
            "assistant", intent.name(), null, null, null, null, null, details));
        return new Answer(intent, lang, source, finalText, text, facts, scopeName, ref, injection, refused,
            phraser.enabled(), ai.attempted(), ai.rejectedReason(), ai.model(), Templates.suggestions(lang, u.role()));
    }

    static Intent classify(AppRole role, String q) {
        boolean compliance = has(q, "complian", "conformi", "conforme", "conformidade", "compliant");
        boolean risk = has(q, "at risk", "a risque", "en risque", "risque", "em risco", "risco", "risk");
        boolean nonCompliant = has(q, "non-compliant", "non compliant", "noncompliant", "non conforme", "non-conforme",
            "nao conforme", "nao-conforme", "incumprimento", "overdue", "en retard", "atrasad", "late");
        boolean kpi = has(q, "kpi", "indicat", "insight", "executive", "executif", "executivo", "metric", "hours trend");
        return switch (role) {
            case EMPLOYEE -> {
                if (has(q, "next deadline", "prochaine echeance", "prochain delai", "proximo prazo", "deadline",
                    "echeance", "prazo", "due")) {
                    yield Intent.NEXT_DEADLINE;
                }
                if (has(q, "recommend", "recommand", "recomend", "suggest", "sugest", "conseil")) {
                    yield Intent.RECOMMENDATIONS;
                }
                if (has(q, "pending", "mandatory", "obligatoire", "en attente", "pendente", "obrigatori", "to do", "a faire", "a fazer")) {
                    yield Intent.PENDING_MANDATORY;
                }
                if (has(q, "hour", "heure", "hora")) {
                    yield Intent.MY_HOURS;
                }
                yield compliance || risk || nonCompliant ? Intent.MY_COMPLIANCE : Intent.UNSUPPORTED;
            }
            case MANAGER -> {
                if (kpi) {
                    yield Intent.KPI_INSIGHTS;
                }
                if (nonCompliant) {
                    yield Intent.TEAM_NON_COMPLIANT;
                }
                if (risk) {
                    yield Intent.TEAM_AT_RISK;
                }
                yield compliance ? Intent.TEAM_COMPLIANCE : Intent.UNSUPPORTED;
            }
            case TRAINING -> {
                if (has(q, "ifcam", "directory", "annuaire", "diretorio", "change report", "exception", "excec")) {
                    yield Intent.IFCAM_CHANGES;
                }
                if (kpi) {
                    yield Intent.KPI_INSIGHTS;
                }
                if (nonCompliant) {
                    yield Intent.OVERDUE_TRAINING;
                }
                yield compliance || risk ? Intent.BU_COMPLIANCE : Intent.UNSUPPORTED;
            }
            default -> Intent.UNSUPPORTED;
        };
    }

    private String answer(Intent intent, CurrentUser u, Snapshot s, ScopeResolver.Scope sc, Long person,
                          LocalDate ref, String lang, List<Fact> facts) {
        Map<Long, EmployeeResult> results = compliance.result().employees();
        return switch (intent) {
            case PENDING_MANDATORY -> {
                List<Obligation> pending = open(results.get(u.employeeId()));
                facts.add(new Fact("pendingMandatory", pending.size()));
                StringBuilder b = new StringBuilder(Templates.f(lang, "pending.head", pending.size()));
                pending.stream().limit(MAX_LIST).forEach(o -> {
                    facts.add(new Fact("obligation", obligationFact(o, s)));
                    b.append("\n• ").append(line(o, s, lang));
                });
                more(b, pending.size(), lang);
                yield b.toString();
            }
            case NEXT_DEADLINE -> {
                Obligation next = open(results.get(u.employeeId())).stream()
                    .filter(o -> o.targetDate() != null && !o.targetDate().isBefore(ref))
                    .min(Comparator.comparing(Obligation::targetDate)).orElse(null);
                long overdue = open(results.get(u.employeeId())).stream()
                    .filter(o -> ComplianceEngine.NON_COMPLIANT.equals(o.state())).count();
                facts.add(new Fact("overdueObligations", overdue));
                if (next == null) {
                    facts.add(new Fact("nextDeadline", null));
                    yield Templates.f(lang, "next.none", overdue);
                }
                facts.add(new Fact("nextDeadline", obligationFact(next, s)));
                yield Templates.f(lang, "next.one", title(next, s), next.targetDate().toString(),
                    Templates.state(lang, next.state()), next.daysToTarget(), overdue);
            }
            case MY_COMPLIANCE -> personStatus(results.get(u.employeeId()), s, lang, facts, true);
            case PERSON_STATUS -> personStatus(results.get(person), s, lang, facts, false);
            case RECOMMENDATIONS -> {
                List<Assignment> recs = s.assignments.stream()
                    .filter(a -> a.employeeId() == u.employeeId() && "RECOMMENDATION".equals(a.type())).toList();
                facts.add(new Fact("recommendations", recs.size()));
                if (recs.isEmpty()) {
                    yield Templates.t(lang, "recs.none");
                }
                StringBuilder b = new StringBuilder(Templates.f(lang, "recs.head", recs.size()));
                recs.stream().limit(MAX_LIST).forEach(a -> {
                    Course c = s.courses.get(a.courseId());
                    facts.add(new Fact("recommendation", Map.of("courseId", a.courseId(), "status", a.status(),
                        "title", c == null ? "unavailable" : c.title())));
                    b.append("\n• ").append(c == null ? a.courseId() : c.title()).append(" (").append(a.courseId())
                        .append(", ").append(a.status()).append(")");
                });
                more(b, recs.size(), lang);
                yield b.toString();
            }
            case MY_HOURS -> {
                List<Activity> acts = s.activitiesByEmployee.getOrDefault(u.employeeId(), List.of());
                BigDecimal hours = acts.stream().map(Activity::hours).filter(h -> h != null)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
                long missing = acts.stream().filter(a -> a.hours() == null).count();
                facts.add(new Fact("observedHours", hours.setScale(4, RoundingMode.HALF_UP)));
                facts.add(new Fact("recordsMissingHours", missing));
                facts.add(new Fact("records", acts.size()));
                yield Templates.f(lang, "hours", hours.setScale(4, RoundingMode.HALF_UP).toPlainString(), acts.size(), missing);
            }
            case TEAM_AT_RISK, TEAM_NON_COMPLIANT -> {
                String state = intent == Intent.TEAM_AT_RISK ? ComplianceEngine.AT_RISK : ComplianceEngine.NON_COMPLIANT;
                List<EmployeeResult> team = results.values().stream().filter(r -> sc.contains(r.employeeId()))
                    .filter(r -> state.equals(r.status()))
                    .sorted(Comparator.comparing(r -> s.employees.get(r.employeeId()).fullName())).toList();
                long total = results.values().stream().filter(r -> sc.contains(r.employeeId())).count();
                facts.add(new Fact("teamActive", total));
                facts.add(new Fact(intent == Intent.TEAM_AT_RISK ? "directReportsAtRisk" : "directReportsNonCompliant", team.size()));
                StringBuilder b = new StringBuilder(Templates.f(lang, intent == Intent.TEAM_AT_RISK ? "team.risk" : "team.nc",
                    team.size(), total));
                team.stream().limit(MAX_LIST).forEach(r -> {
                    Employee e = s.employees.get(r.employeeId());
                    long n = r.obligations().stream().filter(o -> state.equals(o.state())).count();
                    facts.add(new Fact("person", Map.of("id", e.id(), "name", e.fullName(), "obligationsInState", n)));
                    b.append("\n• ").append(e.fullName()).append(" — ").append(Templates.f(lang, "obligationsCount", n));
                });
                more(b, team.size(), lang);
                yield b.toString();
            }
            case TEAM_COMPLIANCE -> {
                Summary sum = compliance.summarize(results.values().stream().filter(r -> sc.contains(r.employeeId())).toList());
                summaryFacts(sum, facts);
                yield Templates.f(lang, "team.compliance", pct(sum.employeeRate()), sum.employeeRate().numerator(),
                    sum.employeeRate().denominator(), pct(sum.obligationRate()), sum.obligationRate().numerator(),
                    sum.obligationRate().denominator(), sum.employeeStatus().get(ComplianceEngine.AT_RISK),
                    sum.employeeStatus().get(ComplianceEngine.NON_COMPLIANT));
            }
            case BU_COMPLIANCE -> {
                List<EmployeeResult> all = List.copyOf(results.values());
                Summary sum = compliance.summarize(all);
                summaryFacts(sum, facts);
                StringBuilder b = new StringBuilder(Templates.f(lang, "bu.head", pct(sum.employeeRate()),
                    sum.employeeRate().numerator(), sum.employeeRate().denominator(), pct(sum.obligationRate())));
                List<BuSummary> bus = compliance.byBu(all).stream()
                    .sorted(Comparator.comparing(x -> x.summary().employeeRate().value(), Comparator.nullsLast(Comparator.naturalOrder())))
                    .toList();
                for (BuSummary bu : bus) {
                    facts.add(new Fact("bu", Map.of("bu", bu.bu(), "employeeRate", rateMap(bu.summary().employeeRate()),
                        "obligationRate", rateMap(bu.summary().obligationRate()))));
                    b.append("\n• ").append(bu.bu()).append(": ").append(pct(bu.summary().employeeRate()))
                        .append(" (").append(bu.summary().employeeRate().numerator()).append("/")
                        .append(bu.summary().employeeRate().denominator()).append(")");
                    if ("Unknown".equals(bu.bu())) {
                        b.append(" — ").append(Templates.t(lang, "bu.unknown"));
                    }
                }
                yield b.toString();
            }
            case OVERDUE_TRAINING -> {
                Map<String, long[]> byCourse = new LinkedHashMap<>();
                results.values().forEach(r -> r.obligations().stream()
                    .filter(o -> ComplianceEngine.NON_COMPLIANT.equals(o.state()))
                    .forEach(o -> byCourse.computeIfAbsent(o.courseId() != null ? o.courseId() : o.certificationId(),
                        k -> new long[1])[0]++));
                long total = byCourse.values().stream().mapToLong(x -> x[0]).sum();
                facts.add(new Fact("overdueObligations", total));
                StringBuilder b = new StringBuilder(Templates.f(lang, "overdue.head", total, byCourse.size()));
                byCourse.entrySet().stream().sorted((a, c) -> Long.compare(c.getValue()[0], a.getValue()[0])).limit(MAX_LIST)
                    .forEach(en -> {
                        Course c = s.courses.get(en.getKey());
                        facts.add(new Fact("course", Map.of("id", en.getKey(), "overdue", en.getValue()[0])));
                        b.append("\n• ").append(c == null ? en.getKey() : c.title()).append(" (").append(en.getKey())
                            .append("): ").append(en.getValue()[0]);
                    });
                yield b.toString();
            }
            case IFCAM_CHANGES -> {
                List<IfcamService.RunSummary> runs = ifcam.runs();
                if (runs.isEmpty()) {
                    facts.add(new Fact("ifcamRun", null));
                    yield Templates.t(lang, "ifcam.none");
                }
                IfcamService.RunSummary r = runs.get(0);
                facts.add(new Fact("ifcamRun", Map.of("id", r.id(), "referenceDate", r.referenceDate(), "stats", r.stats())));
                Map<String, Long> codes = new LinkedHashMap<>();
                ifcam.exceptions(r.id()).forEach(x -> codes.merge(String.valueOf(x.get("code")), 1L, Long::sum));
                facts.add(new Fact("exceptionsByCode", codes));
                StringBuilder b = new StringBuilder(Templates.f(lang, "ifcam.head", r.id(), r.referenceDate(),
                    r.stats().get("added"), r.stats().get("removed"), r.stats().get("modified"), r.stats().get("unchanged"),
                    r.stats().get("exported"), r.stats().get("exceptions")));
                codes.forEach((k, v) -> b.append("\n• ").append(k).append(": ").append(v));
                yield b.toString();
            }
            case KPI_INSIGHTS -> {
                KpiController.KpiView v = kpis.compute(u, null, null, null, null, null);
                KpiEngine.Kpis k = v.kpis();
                facts.add(new Fact("kpis", k));
                String avg = k.averageHours() == null ? Templates.t(lang, "na")
                    : k.averageHours().setScale(4, RoundingMode.HALF_UP).toPlainString();
                StringBuilder b = new StringBuilder(Templates.f(lang, "kpi.head", k.intervalStart().toString(),
                    k.intervalEnd().toString(), k.activeEmployees(), k.trainingRequests(), k.approvedRequests(),
                    k.implementedTrainings(), pct(k.implementationRate()), k.distinctCourses(), k.participations(),
                    k.totalHours().setScale(4, RoundingMode.HALF_UP).toPlainString(), avg,
                    k.recordsMissingHours()));
                b.append("\n").append(Templates.t(lang, "kpi.noTrend"));
                yield b.toString();
            }
            default -> Templates.t(lang, "unsupported." + u.role().name());
        };
    }

    private String personStatus(EmployeeResult r, Snapshot s, String lang, List<Fact> facts, boolean self) {
        if (r == null) {
            facts.add(new Fact("status", null));
            return Templates.t(lang, "person.inactive");
        }
        Employee e = s.employees.get(r.employeeId());
        Map<String, Long> counts = new LinkedHashMap<>();
        r.obligations().forEach(o -> counts.merge(o.state(), 1L, Long::sum));
        facts.add(new Fact("employee", Map.of("id", e.id(), "name", e.fullName())));
        facts.add(new Fact("status", r.status()));
        facts.add(new Fact("obligationsByState", counts));
        String head = Templates.f(lang, self ? "self.status" : "person.status", e.fullName(), Templates.state(lang, r.status()),
            r.obligations().size(), counts.getOrDefault(ComplianceEngine.COMPLIANT, 0L),
            counts.getOrDefault(ComplianceEngine.AT_RISK, 0L), counts.getOrDefault(ComplianceEngine.NON_COMPLIANT, 0L));
        if (ComplianceEngine.UNRESOLVED.equals(r.status())) {
            facts.add(new Fact("eligibility", "unavailable"));
            head += "\n" + Templates.t(lang, "unresolved");
        }
        return head;
    }

    private static List<Obligation> open(EmployeeResult r) {
        if (r == null) {
            return List.of();
        }
        return r.obligations().stream().filter(o -> o.completionDate() == null)
            .sorted(Comparator.comparing(Obligation::targetDate, Comparator.nullsLast(Comparator.naturalOrder()))).toList();
    }

    private static Map<String, Object> obligationFact(Obligation o, Snapshot s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", o.courseId() != null ? o.courseId() : o.certificationId());
        m.put("title", title(o, s));
        m.put("targetDate", o.targetDate() == null ? "unavailable" : o.targetDate().toString());
        m.put("state", o.state());
        m.put("trainingStatus", o.trainingStatus());
        return m;
    }

    private static String line(Obligation o, Snapshot s, String lang) {
        return title(o, s) + " (" + (o.courseId() != null ? o.courseId() : o.certificationId()) + ") — "
            + (o.targetDate() == null ? Templates.t(lang, "unavailable") : o.targetDate().toString()) + " — "
            + Templates.state(lang, o.state());
    }

    private static String title(Obligation o, Snapshot s) {
        if (o.courseId() != null) {
            Course c = s.courses.get(o.courseId());
            return c == null ? o.courseId() : c.title();
        }
        return s.certifications.stream().filter(c -> c.id().equals(o.certificationId())).map(c -> c.name())
            .findFirst().orElse(o.certificationId());
    }

    private static void more(StringBuilder b, int size, String lang) {
        if (size > MAX_LIST) {
            b.append("\n").append(Templates.f(lang, "more", size - MAX_LIST));
        }
    }

    private static void summaryFacts(Summary sum, List<Fact> facts) {
        facts.add(new Fact("employeeRate", rateMap(sum.employeeRate())));
        facts.add(new Fact("obligationRate", rateMap(sum.obligationRate())));
        facts.add(new Fact("employeeStatus", sum.employeeStatus()));
        facts.add(new Fact("activeHeadcount", sum.activeHeadcount()));
    }

    private static Map<String, Object> rateMap(Rate r) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("numerator", r.numerator());
        m.put("denominator", r.denominator());
        m.put("percent", pct(r));
        return m;
    }

    /** Percentage with two decimals, or N/A for a zero denominator (FD §3.4). */
    static String pct(Rate r) {
        if (r == null || r.denominator() == 0) {
            return "N/A";
        }
        return BigDecimal.valueOf(r.numerator()).multiply(BigDecimal.valueOf(100))
            .divide(BigDecimal.valueOf(r.denominator()), 2, RoundingMode.HALF_UP).toPlainString() + "%";
    }

    private static List<Long> mentionedPeople(String q, Snapshot s) {
        List<Long> out = new ArrayList<>();
        Matcher m = EMAIL.matcher(q);
        while (m.find()) {
            String email = m.group();
            s.employees.values().stream().filter(e -> email.equalsIgnoreCase(e.currentEmail())).findFirst()
                .ifPresentOrElse(e -> out.add(e.id()), () -> out.add(-1L));
        }
        Matcher id = EMPLOYEE_ID.matcher(q);
        while (id.find()) {
            long v = Long.parseLong(id.group(1));
            out.add(s.employees.containsKey(v) ? v : -1L);
        }
        for (Employee e : s.employees.values()) {
            String name = normalize(e.fullName());
            if (name.contains(" ") && name.length() >= 7 && Pattern.compile("\\b" + Pattern.quote(name) + "\\b").matcher(q).find()) {
                out.add(e.id());
            }
        }
        return out;
    }

    static String normalize(String s) {
        if (s == null) {
            throw ApiException.invalid("assistant.questionRequired", "Ask a question");
        }
        String n = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return n.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }

    private static boolean has(String q, String... words) {
        for (String w : words) {
            if (q.contains(w)) {
                return true;
            }
        }
        return false;
    }
}
