package pt.klx.learninghub.identity;

import java.time.Instant;
import java.time.LocalDate;

import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pt.klx.learninghub.config.ConfigService;
import pt.klx.learninghub.shared.model.Model.Employee;
import pt.klx.learninghub.shared.model.SnapshotService;
import pt.klx.learninghub.shared.security.CurrentUser;

/** The current session: identity, the single selected role and its expiry. */
@RestController
@RequestMapping("/api/v1/me")
public class MeController {

    public record Session(long employeeId, String name, String email, String role, String primaryBu,
                          Instant expiresAt, LocalDate referenceDate, boolean hasDirectReports) {
    }

    private final SnapshotService snapshots;
    private final ConfigService config;

    public MeController(SnapshotService snapshots, ConfigService config) {
        this.snapshots = snapshots;
        this.config = config;
    }

    @GetMapping
    public Session me() {
        CurrentUser u = CurrentUser.get();
        Jwt jwt = (Jwt) SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        var s = snapshots.get();
        Employee e = s.employees.get(u.employeeId());
        return new Session(u.employeeId(), e.fullName(), u.email(), u.role().name(), e.primaryBu(), jwt.getExpiresAt(),
            config.settings().referenceDate(), !s.directReportsOf(u.employeeId()).isEmpty());
    }
}
