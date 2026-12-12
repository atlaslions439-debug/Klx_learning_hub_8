package pt.klx.learninghub.identity;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import pt.klx.learninghub.audit.AuditService;
import pt.klx.learninghub.config.ConfigService;
import pt.klx.learninghub.shared.api.ApiException;
import pt.klx.learninghub.shared.model.Model.Employee;
import pt.klx.learninghub.shared.model.Snapshot;
import pt.klx.learninghub.shared.model.SnapshotService;
import pt.klx.learninghub.shared.security.AppRole;
import pt.klx.learninghub.shared.security.KlxSecurityProperties;
import pt.klx.learninghub.shared.util.Parse;

/**
 * Demo-role sessions (FD §3.9: "demo sessions, not credentials"). A person may open a session only in a
 * role the data grants them; the token carries exactly that one role (AT15: roles never combine).
 */
@Service
public class AuthService {

    public static final Duration ABSOLUTE_SESSION = Duration.ofHours(8);
    private static final int MAX_ATTEMPTS_PER_MINUTE = 30;

    public record Session(String token, Instant expiresAt, AppRole role, long employeeId, String email, String name) {
    }

    public record DemoSession(AppRole role, String email) {
    }

    /** The four demo sessions of FD §3.9. */
    public static final List<DemoSession> DEMO = List.of(
        new DemoSession(AppRole.EMPLOYEE, "adriana.esteves.00279@example.invalid"),
        new DemoSession(AppRole.MANAGER, "adriana.ramos.01875@example.invalid"),
        new DemoSession(AppRole.TRAINING, "pedro.almeida.luar.00030@example.invalid"),
        new DemoSession(AppRole.FINANCE, "pedro.almeida.luar.00030@example.invalid"));

    private final JwtEncoder encoder;
    private final KlxSecurityProperties props;
    private final SnapshotService snapshots;
    private final ConfigService config;
    private final JdbcTemplate jdbc;
    private final AuditService audit;
    private final Map<String, long[]> attempts = new ConcurrentHashMap<>();

    public AuthService(JwtEncoder encoder, KlxSecurityProperties props, SnapshotService snapshots, ConfigService config,
                       JdbcTemplate jdbc, AuditService audit) {
        this.encoder = encoder;
        this.props = props;
        this.snapshots = snapshots;
        this.config = config;
        this.jdbc = jdbc;
        this.audit = audit;
    }

    public Session login(String rawEmail, AppRole role, String clientKey) {
        throttle(clientKey);
        String email = Parse.email(rawEmail);
        Snapshot s = snapshots.get();
        Long id = email == null ? null : jdbc.queryForList("SELECT employee_id FROM employee_alias WHERE email = ?",
            Long.class, email).stream().findFirst().orElse(null);
        Employee e = id == null ? null : s.employees.get(id);
        if (e == null || !eligible(e, role, s)) {
            audit.record("anonymous", "NONE", "LOGIN_DENIED", "session", null, null, null,
                Map.of("role", String.valueOf(role)));
            // Same answer for unknown people and wrong roles: no account enumeration.
            throw new ApiException(HttpStatus.UNAUTHORIZED, "auth.notEligible", "This person cannot open a session in this role");
        }
        Session session = issue(e, role, Instant.now());
        audit.record(e.currentEmail(), role.name(), "LOGIN", "session", null, e.id(), null, null);
        return session;
    }

    /** WCAG 2.2.1 timing adjustable: a fresh token with the same identity and role, capped at 8 hours. */
    public Session extend(Jwt current) {
        Instant started = current.getClaimAsInstant("sst");
        if (started == null || Instant.now().isAfter(started.plus(ABSOLUTE_SESSION))) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "auth.sessionExpired", "The session has reached its maximum length");
        }
        Snapshot s = snapshots.get();
        long id = ((Number) current.getClaim("emp")).longValue();
        AppRole role = AppRole.valueOf(current.getClaimAsString("role"));
        Employee e = s.employees.get(id);
        if (e == null || !eligible(e, role, s)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "auth.notEligible", "This person cannot open a session in this role");
        }
        revoke(current);
        audit.record(e.currentEmail(), role.name(), "SESSION_EXTENDED", "session", null, e.id(), null, null);
        return issue(e, role, started);
    }

    public void logout(Jwt current) {
        revoke(current);
        audit.record(current.getClaimAsString("email"), current.getClaimAsString("role"), "LOGOUT", "session", null,
            ((Number) current.getClaim("emp")).longValue(), null, null);
    }

    public boolean isRevoked(String jti) {
        return jti != null && !jdbc.queryForList("SELECT 1 FROM revoked_token WHERE jti = ?", Integer.class, jti).isEmpty();
    }

    public boolean eligible(Employee e, AppRole role, Snapshot s) {
        var ref = config.settings().referenceDate();
        if (!e.isActive(ref)) {
            return false;
        }
        return switch (role) {
            case EMPLOYEE -> true;
            case MANAGER -> s.directReportsOf(e.id()).stream().anyMatch(r -> s.employees.get(r).isActive(ref));
            case TRAINING, FINANCE -> !jdbc.queryForList(
                "SELECT 1 FROM approver_config WHERE approval_role = ? AND employee_id = ?", Integer.class,
                role.name(), e.id()).isEmpty();
        };
    }

    private Session issue(Employee e, AppRole role, Instant sessionStart) {
        Instant now = Instant.now();
        Instant exp = now.plus(props.tokenTtl());
        JwtClaimsSet claims = JwtClaimsSet.builder()
            .issuer("klx-learning-hub").subject(e.personKey()).issuedAt(now).expiresAt(exp)
            .id(UUID.randomUUID().toString())
            .claim("emp", e.id()).claim("email", e.currentEmail()).claim("role", role.name())
            .claim("sst", sessionStart.getEpochSecond())
            .build();
        String token = encoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
            .getTokenValue();
        return new Session(token, exp, role, e.id(), e.currentEmail(), e.fullName());
    }

    private void revoke(Jwt jwt) {
        jdbc.update("INSERT INTO revoked_token (jti, expires_at) VALUES (?,?) ON CONFLICT DO NOTHING",
            jwt.getId(), java.sql.Timestamp.from(jwt.getExpiresAt()));
        jdbc.update("DELETE FROM revoked_token WHERE expires_at < now()");
    }

    private void throttle(String key) {
        long minute = Instant.now().getEpochSecond() / 60;
        long[] slot = attempts.compute(key, (k, v) -> v == null || v[0] != minute ? new long[] {minute, 1} : new long[] {minute, v[1] + 1});
        if (slot[1] > MAX_ATTEMPTS_PER_MINUTE) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "auth.tooManyAttempts", "Too many attempts; try again in a minute");
        }
    }
}
