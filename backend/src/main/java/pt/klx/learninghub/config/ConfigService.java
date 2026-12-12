package pt.klx.learninghub.config;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import pt.klx.learninghub.audit.AuditService;
import pt.klx.learninghub.shared.DataVersion;
import pt.klx.learninghub.shared.api.ApiException;
import pt.klx.learninghub.shared.util.Parse;

/**
 * Persisted business parameters (FD §2.5, §3.4). Every calculation reads them here, so a change
 * applies to statuses, dashboards and AI answers without code changes.
 */
@Service
public class ConfigService {

    public record Param(String key, String value, String defaultValue, String type, String updatedBy) {
    }

    /** Immutable view used by the calculators. */
    public record Settings(LocalDate referenceDate, LocalDate intervalStart, LocalDate intervalEnd,
                           BigDecimal shortCourseMaxHours, int shortWindowDays, int longWindowDays,
                           int certificationWindowDays, int defaultInitialDeadlineDays, String ifcamDomain,
                           String ifcamNewPrefix, String ifcamDefaultLanguage, String prmFallbackExternalId) {
    }

    private final JdbcTemplate jdbc;
    private final AuditService audit;
    private final DataVersion version;

    public ConfigService(JdbcTemplate jdbc, AuditService audit, DataVersion version) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.version = version;
    }

    public List<Param> list() {
        return jdbc.query("SELECT config_key, config_value, default_value, value_type, updated_by FROM app_config ORDER BY config_key",
            (rs, i) -> new Param(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5)));
    }

    public Settings settings() {
        Map<String, String> m = new LinkedHashMap<>();
        list().forEach(p -> m.put(p.key(), p.value()));
        return new Settings(
            LocalDate.parse(m.get("reference_date")), LocalDate.parse(m.get("interval_start")),
            LocalDate.parse(m.get("interval_end")), new BigDecimal(m.get("short_course_max_hours")),
            Integer.parseInt(m.get("warning_window_short_days")), Integer.parseInt(m.get("warning_window_long_days")),
            Integer.parseInt(m.get("certification_window_days")), Integer.parseInt(m.get("default_initial_deadline_days")),
            m.get("ifcam_domain"), m.get("ifcam_new_prefix"), m.get("ifcam_default_language"),
            m.get("prm_fallback_external_id"));
    }

    @Transactional
    public void update(Map<String, String> changes, String actor, String role) {
        Map<String, Param> current = new LinkedHashMap<>();
        list().forEach(p -> current.put(p.key(), p));
        for (Map.Entry<String, String> c : changes.entrySet()) {
            Param p = current.get(c.getKey());
            if (p == null) {
                throw ApiException.invalid("config.unknownKey", "Unknown parameter");
            }
            String value = validate(p, c.getValue());
            if (value.equals(p.value())) {
                continue;
            }
            jdbc.update("UPDATE app_config SET config_value = ?, updated_at = now(), updated_by = ? WHERE config_key = ?",
                value, actor, p.key());
            audit.record(actor, role, "CONFIG_CHANGED", "app_config", p.key(), null,
                Map.of("value", p.value()), Map.of("value", value));
        }
        Settings s = settings();
        if (s.intervalStart().isAfter(s.intervalEnd())) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "config.intervalOrder", "Interval start must not be after its end");
        }
        version.bump();
    }

    @Transactional
    public void restoreDefaults(String actor, String role) {
        Map<String, String> defaults = new LinkedHashMap<>();
        list().forEach(p -> defaults.put(p.key(), p.defaultValue()));
        update(defaults, actor, role);
    }

    private static String validate(Param p, String raw) {
        String v = Parse.text(raw);
        if (v == null) {
            throw ApiException.invalid("config.required", "A value is required");
        }
        try {
            switch (p.type()) {
                case "DATE" -> LocalDate.parse(v);
                case "INT" -> {
                    int n = Integer.parseInt(v);
                    if (n < 0 || n > 3650) {
                        throw new NumberFormatException();
                    }
                }
                case "DECIMAL" -> {
                    if (new BigDecimal(v).signum() < 0) {
                        throw new NumberFormatException();
                    }
                }
                default -> {
                    if (v.length() > 64) {
                        throw new NumberFormatException();
                    }
                }
            }
        } catch (RuntimeException e) {
            throw ApiException.invalid("config.invalidValue", "Invalid value for " + p.key());
        }
        return v;
    }
}
