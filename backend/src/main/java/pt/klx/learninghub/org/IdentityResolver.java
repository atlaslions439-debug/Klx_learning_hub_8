package pt.klx.learninghub.org;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import pt.klx.learninghub.shared.util.Parse;

/**
 * E-mail identity resolution (FD §3.3): trimmed, case-insensitive match against HR Email K Lx, Email and
 * Client Email, plus aliases established only by contract history or movements. Never by name.
 */
@Component
public class IdentityResolver {

    public enum Status { RESOLVED, UNMATCHED, AMBIGUOUS, MISSING_EMAIL }

    public record Resolution(Status status, Long employeeId) {
    }

    private final JdbcTemplate jdbc;

    public IdentityResolver(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Loads the alias index once per import. Ambiguous e-mails were rejected when aliases were built. */
    public Index index() {
        Map<String, Long> aliases = new HashMap<>();
        jdbc.query("SELECT email, employee_id FROM employee_alias", rs -> {
            aliases.put(rs.getString(1), rs.getLong(2));
        });
        Set<String> ambiguous = new HashSet<>();
        jdbc.query("SELECT subject FROM import_diagnostic WHERE code = 'AMBIGUOUS_HR_EMAIL'", rs -> {
            ambiguous.add(rs.getString(1));
        });
        return new Index(aliases, ambiguous);
    }

    public record Index(Map<String, Long> aliases, Set<String> ambiguous) {

        public Resolution resolve(String rawEmail) {
            String email = Parse.email(rawEmail);
            if (email == null) {
                return new Resolution(Status.MISSING_EMAIL, null);
            }
            if (ambiguous.contains(email)) {
                return new Resolution(Status.AMBIGUOUS, null);
            }
            Long id = aliases.get(email);
            return id == null ? new Resolution(Status.UNMATCHED, null) : new Resolution(Status.RESOLVED, id);
        }
    }
}
