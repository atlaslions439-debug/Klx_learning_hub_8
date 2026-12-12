package pt.klx.learninghub.kpi;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pt.klx.learninghub.compliance.ComplianceEngine.EmployeeResult;
import pt.klx.learninghub.compliance.ComplianceService;
import pt.klx.learninghub.compliance.ComplianceService.BuSummary;
import pt.klx.learninghub.compliance.ComplianceService.Summary;
import pt.klx.learninghub.config.ConfigService;
import pt.klx.learninghub.config.ConfigService.Settings;
import pt.klx.learninghub.org.ScopeResolver;
import pt.klx.learninghub.shared.api.ApiException;
import pt.klx.learninghub.shared.model.Snapshot;
import pt.klx.learninghub.shared.model.SnapshotService;
import pt.klx.learninghub.shared.security.AppRole;
import pt.klx.learninghub.shared.security.CurrentUser;
import pt.klx.learninghub.shared.util.Parse;

/** Executive KPI dashboard (FD §2.13, AT13): Training company-wide, Manager limited to direct reports. */
@RestController
@RequestMapping("/api/v1/kpis")
public class KpiController {

    public record Filters(String scope, String businessUnit, String category, Long employeeId) {
    }

    public record KpiView(Filters filters, KpiEngine.Kpis kpis, Summary compliance, List<BuSummary> complianceByBu,
                          LocalDate referenceDate) {
    }

    private final SnapshotService snapshots;
    private final ComplianceService compliance;
    private final ConfigService config;
    private final ScopeResolver scope;

    public KpiController(SnapshotService snapshots, ComplianceService compliance, ConfigService config, ScopeResolver scope) {
        this.snapshots = snapshots;
        this.compliance = compliance;
        this.config = config;
        this.scope = scope;
    }

    @GetMapping
    public KpiView kpis(@RequestParam(required = false) String bu, @RequestParam(required = false) String category,
                        @RequestParam(required = false) Long employeeId,
                        @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to) {
        CurrentUser u = CurrentUser.get();
        u.require(AppRole.TRAINING, AppRole.MANAGER);
        return compute(u, bu, category, employeeId, from, to);
    }

    /** Shared by the dashboard and the AI assistant, so both always report the same values. */
    public KpiView compute(CurrentUser u, String bu, String category, Long employeeId, LocalDate from, LocalDate to) {
        Snapshot s = snapshots.get();
        Settings cfg = config.settings();
        ScopeResolver.Scope sc = scope.peopleScope(u, s);
        if (employeeId != null) {
            scope.requireInScope(u, s, employeeId);
        }
        LocalDate start = from != null ? from : cfg.intervalStart();
        LocalDate end = to != null ? to : cfg.intervalEnd();
        if (start.isAfter(end)) {
            throw ApiException.invalid("kpi.intervalOrder", "The interval start must not be after its end");
        }
        List<EmployeeResult> population = compliance.result().employees().values().stream()
            .filter(r -> sc.contains(r.employeeId()))
            .filter(r -> Parse.text(bu) == null || bu.equals(r.buBucket()))
            .filter(r -> Parse.text(category) == null || category.equals(s.employees.get(r.employeeId()).category()))
            .filter(r -> employeeId == null || r.employeeId() == employeeId)
            .toList();
        Set<Long> ids = population.stream().map(EmployeeResult::employeeId).collect(Collectors.toSet());
        String scopeName = u.is(AppRole.MANAGER) ? "TEAM" : employeeId != null ? "EMPLOYEE"
            : Parse.text(bu) != null ? "BU" : "COMPANY";
        return new KpiView(new Filters(scopeName, bu, category, employeeId), KpiEngine.calculate(s, ids, start, end),
            compliance.summarize(population), compliance.byBu(population), cfg.referenceDate());
    }
}
