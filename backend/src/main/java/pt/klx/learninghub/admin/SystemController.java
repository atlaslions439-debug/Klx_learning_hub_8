package pt.klx.learninghub.admin;

import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public, non-sensitive readiness information for the sign-in screen. */
@RestController
public class SystemController {

    private final JdbcTemplate jdbc;

    public SystemController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/api/v1/system/status")
    public Map<String, Object> status() {
        String state = jdbc.queryForObject("SELECT state_value FROM system_state WHERE state_key = 'INITIALIZED'", String.class);
        return Map.of("initialized", "true".equals(state));
    }
}
