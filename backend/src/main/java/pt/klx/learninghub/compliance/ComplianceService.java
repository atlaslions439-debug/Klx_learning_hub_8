package pt.klx.learninghub.compliance;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;

import org.springframework.stereotype.Service;

import pt.klx.learninghub.compliance.ComplianceEngine.EmployeeResult;
import pt.klx.learninghub.compliance.ComplianceEngine.Obligation;
import pt.klx.learninghub.compliance.ComplianceEngine.Result;
import pt.klx.learninghub.config.ConfigService;
import pt.klx.learninghub.config.ConfigService.Settings;
import pt.klx.learninghub.shared.model.Snapshot;
import pt.klx.learninghub.shared.model.SnapshotService;

/** Cached compliance result plus the three labelled rates (FD §3.6), for any employee subset. */
@Service
public class ComplianceService {

    /** A rate kept as numerator/denominator; value is null (N/A) when the denominator is zero. */
    public record Rate(long numerator, long denominator) {

        public BigDecimal value() {
            return denominator == 0 ? null
                : BigDecimal.valueOf(numerator).multiply(BigDecimal.valueOf(100))
                    .divide(BigDecimal.valueOf(denominator), MathContext.DECIMAL64);
        }

        public Rate plus(Rate o) {
            return new Rate(numerator + o.numerator, denominator + o.denominator);
        }
    }

    public record Summary(Rate obligationRate, Rate employeeRate, Map<String, Long> employeeStatus,
                          Map<String, Long> obligationState, long activeHeadcount) {
    }

    public record BuSummary(String bu, Summary summary) {
    }

    public record TrainingRate(String courseId, Rate rate) {
    }

    private final SnapshotService snapshots;
    private final ConfigService config;
    private volatile Result cached;
    private volatile long cachedVersion = -1;
    private volatile Settings cachedSettings;

    public ComplianceService(SnapshotService snapshots, ConfigService config) {
        this.snapshots = snapshots;
        this.config = config;
    }

    public Result result() {
        Snapshot s = snapshots.get();
        Settings cfg = config.settings();
        Result r = cached;
        if (r != null && cachedVersion == s.version && cfg.equals(cachedSettings)) {
            return r;
        }
        synchronized (this) {
            r = ComplianceEngine.calculate(s, cfg);
            cached = r;
            cachedVersion = s.version;
            cachedSettings = cfg;
            return r;
        }
    }

    public Summary summarize(Collection<EmployeeResult> employees) {
        long concerned = 0;
        long concernedOk = 0;
        long obligations = 0;
        long obligationsOk = 0;
        Map<String, Long> status = new LinkedHashMap<>();
        for (String st : List.of(ComplianceEngine.COMPLIANT, ComplianceEngine.AT_RISK, ComplianceEngine.NON_COMPLIANT,
            ComplianceEngine.UNRESOLVED, ComplianceEngine.NOT_APPLICABLE)) {
            status.put(st, 0L);
        }
        Map<String, Long> obState = new LinkedHashMap<>();
        for (String st : List.of(ComplianceEngine.COMPLIANT, ComplianceEngine.AT_RISK, ComplianceEngine.NON_COMPLIANT)) {
            obState.put(st, 0L);
        }
        for (EmployeeResult e : employees) {
            status.merge(e.status(), 1L, Long::sum);
            if (e.concerned()) {
                concerned++;
                if (!ComplianceEngine.NON_COMPLIANT.equals(e.status())) {
                    concernedOk++;
                }
            }
            for (Obligation o : e.obligations()) {
                obligations++;
                obState.merge(o.state(), 1L, Long::sum);
                if (!ComplianceEngine.NON_COMPLIANT.equals(o.state())) {
                    obligationsOk++;
                }
            }
        }
        return new Summary(new Rate(obligationsOk, obligations), new Rate(concernedOk, concerned), status, obState,
            employees.size());
    }

    /** Grouped by current primary BU with an explicit Unknown bucket; totals are sums, never averages. */
    public List<BuSummary> byBu(Collection<EmployeeResult> employees) {
        Map<String, List<EmployeeResult>> groups = new TreeMap<>();
        employees.forEach(e -> groups.computeIfAbsent(e.buBucket(), k -> new ArrayList<>()).add(e));
        List<BuSummary> out = new ArrayList<>();
        groups.forEach((bu, list) -> out.add(new BuSummary(bu, summarize(list))));
        return out;
    }

    /** Training-level rate: active employees concerned by that training (training obligations only). */
    public List<TrainingRate> byTraining(Collection<EmployeeResult> employees) {
        Map<String, long[]> counts = new TreeMap<>();
        for (EmployeeResult e : employees) {
            for (Obligation o : e.obligations()) {
                if (!"TRAINING".equals(o.kind())) {
                    continue;
                }
                long[] c = counts.computeIfAbsent(o.courseId(), k -> new long[2]);
                c[1]++;
                if (!ComplianceEngine.NON_COMPLIANT.equals(o.state())) {
                    c[0]++;
                }
            }
        }
        List<TrainingRate> out = new ArrayList<>();
        counts.forEach((course, c) -> out.add(new TrainingRate(course, new Rate(c[0], c[1]))));
        return out;
    }

    public List<EmployeeResult> filter(Predicate<EmployeeResult> p) {
        return result().employees().values().stream().filter(p).toList();
    }
}
