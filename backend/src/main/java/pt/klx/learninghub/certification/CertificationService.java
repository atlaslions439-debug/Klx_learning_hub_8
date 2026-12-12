package pt.klx.learninghub.certification;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.klx.learninghub.audit.AuditService;
import pt.klx.learninghub.config.ConfigService;
import pt.klx.learninghub.org.ScopeResolver;
import pt.klx.learninghub.request.RequestService;
import pt.klx.learninghub.shared.DataVersion;
import pt.klx.learninghub.shared.api.ApiException;
import pt.klx.learninghub.shared.model.Model.Certification;
import pt.klx.learninghub.shared.model.Snapshot;
import pt.klx.learninghub.shared.model.SnapshotService;
import pt.klx.learninghub.shared.security.AppRole;
import pt.klx.learninghub.shared.security.CurrentUser;
import pt.klx.learninghub.shared.util.Parse;

/**
 * Certification registration, Training validation and explicit renewal links (FD §2.8, AT08).
 * Only validated, role-relevant certifications become obligations (see ComplianceEngine).
 */
@Service
public class CertificationService {

    public record CertificationDto(String id, long employeeId, String employeeName, String name, String issuer,
                                   LocalDate obtainedDate, LocalDate expiryDate, boolean roleRelevant,
                                   String validationState, LocalDate validatedAt, String validatedBy,
                                   String evidenceReference, BigDecimal costEur, String replacesId,
                                   String replacedById) {
    }

    public record NewCertification(String name, String issuer, LocalDate obtainedDate, LocalDate expiryDate,
                                   boolean roleRelevant, String evidenceReference, BigDecimal costEur,
                                   String replacesId, String justification) {
    }

    private final JdbcTemplate jdbc;
    private final SnapshotService snapshots;
    private final ScopeResolver scope;
    private final ConfigService config;
    private final RequestService requests;
    private final AuditService audit;
    private final DataVersion version;

    public CertificationService(JdbcTemplate jdbc, SnapshotService snapshots, ScopeResolver scope, ConfigService config,
                                RequestService requests, AuditService audit, DataVersion version) {
        this.jdbc = jdbc;
        this.snapshots = snapshots;
        this.scope = scope;
        this.config = config;
        this.requests = requests;
        this.audit = audit;
        this.version = version;
    }

    @Transactional
    public CertificationDto register(CurrentUser u, NewCertification in) {
        u.require(AppRole.EMPLOYEE);
        if (Parse.text(in.name()) == null || Parse.text(in.issuer()) == null || in.obtainedDate() == null
            || Parse.text(in.evidenceReference()) == null) {
            throw ApiException.invalid("certification.requiredFields", "Name, issuer, obtained date and evidence reference are required");
        }
        if (in.expiryDate() != null && in.expiryDate().isBefore(in.obtainedDate())) {
            throw ApiException.invalid("certification.expiryBeforeObtained", "Expiry cannot be before the obtained date");
        }
        if (Parse.text(in.replacesId()) != null) {
            Certification old = snapshots.get().certifications.stream().filter(c -> c.id().equals(in.replacesId()))
                .findFirst().orElseThrow(ApiException::forbidden);
            if (old.employeeId() != u.employeeId()) {
                throw ApiException.forbidden();
            }
        }
        String id = "CERT" + jdbc.queryForObject("SELECT nextval('certification_seq')", Long.class);
        BigDecimal cost = in.costEur() == null ? BigDecimal.ZERO : in.costEur();
        jdbc.update("""
            INSERT INTO certification (id, employee_id, name, issuer, obtained_date, expiry_date, role_relevant,
              validation_state, evidence_reference, cost_eur, replaces_id, provenance)
            VALUES (?,?,?,?,?,?,?, 'PENDING', ?,?,?, 'Registered in application')""",
            id, u.employeeId(), in.name().trim(), in.issuer().trim(), in.obtainedDate(), in.expiryDate(),
            in.roleRelevant(), in.evidenceReference().trim(), cost, Parse.text(in.replacesId()));
        audit.record(u.actor(), u.role().name(), "CERTIFICATION_REGISTERED", "certification", id, u.employeeId(), null,
            Map.of("name", in.name(), "replacesId", String.valueOf(in.replacesId()), "cost", cost));
        version.bump();
        if (cost.signum() > 0) {
            // Paid certifications follow the standard sequential approval workflow.
            requests.submit(u, new RequestService.NewRequest(null, id, cost, null,
                Parse.text(in.justification()) == null ? "Certification: " + in.name().trim() : in.justification(), null));
        }
        return get(u, id);
    }

    /** Training validates (or rejects) a registration; the validation date is the business reference date. */
    @Transactional
    public CertificationDto validate(CurrentUser u, String id, boolean valid) {
        u.require(AppRole.TRAINING);
        CertificationDto before = get(u, id);
        if (!"PENDING".equals(before.validationState())) {
            throw ApiException.conflict("certification.notPending", "Only pending certifications can be validated");
        }
        LocalDate when = config.settings().referenceDate();
        jdbc.update("UPDATE certification SET validation_state = ?, validated_at = ?, validated_by = ? WHERE id = ?",
            valid ? "VALIDATED" : "REJECTED", when, u.actor(), id);
        audit.record(u.actor(), u.role().name(), valid ? "CERTIFICATION_VALIDATED" : "CERTIFICATION_REJECTED",
            "certification", id, before.employeeId(), Map.of("state", "PENDING"),
            Map.of("state", valid ? "VALIDATED" : "REJECTED", "validatedAt", when.toString(),
                "replacesId", String.valueOf(before.replacesId())));
        version.bump();
        return get(u, id);
    }

    public List<CertificationDto> list(CurrentUser u, Long employeeId, String state) {
        Snapshot s = snapshots.get();
        ScopeResolver.Scope sc = scope.peopleScope(u, s);
        if (u.is(AppRole.FINANCE)) {
            throw ApiException.forbidden();
        }
        if (employeeId != null) {
            scope.requireInScope(u, s, employeeId);
        }
        return all(s).stream().filter(c -> sc.contains(c.employeeId()))
            .filter(c -> employeeId == null || c.employeeId() == employeeId)
            .filter(c -> Parse.text(state) == null || c.validationState().equalsIgnoreCase(state)).toList();
    }

    public CertificationDto get(CurrentUser u, String id) {
        Snapshot s = snapshots.get();
        List<CertificationDto> l = jdbc.query("SELECT * FROM certification WHERE id = ?", (rs, i) -> map(rs, s), id);
        if (l.isEmpty()) {
            throw ApiException.forbidden();
        }
        CertificationDto c = l.get(0);
        if (u.is(AppRole.FINANCE) || !scope.peopleScope(u, s).contains(c.employeeId())) {
            throw ApiException.forbidden();
        }
        return c;
    }

    private List<CertificationDto> all(Snapshot s) {
        return jdbc.query("SELECT * FROM certification ORDER BY created_at DESC, id", (rs, i) -> map(rs, s));
    }

    private CertificationDto map(java.sql.ResultSet rs, Snapshot s) throws java.sql.SQLException {
        String id = rs.getString("id");
        String replacedBy = jdbc.queryForList("SELECT id FROM certification WHERE replaces_id = ? ORDER BY id", String.class, id)
            .stream().findFirst().orElse(null);
        long emp = rs.getLong("employee_id");
        return new CertificationDto(id, emp, s.employees.containsKey(emp) ? s.employees.get(emp).fullName() : null,
            rs.getString("name"), rs.getString("issuer"), rs.getDate("obtained_date").toLocalDate(),
            rs.getDate("expiry_date") == null ? null : rs.getDate("expiry_date").toLocalDate(),
            rs.getBoolean("role_relevant"), rs.getString("validation_state"),
            rs.getDate("validated_at") == null ? null : rs.getDate("validated_at").toLocalDate(),
            rs.getString("validated_by"), rs.getString("evidence_reference"), rs.getBigDecimal("cost_eur"),
            rs.getString("replaces_id"), replacedBy);
    }
}
