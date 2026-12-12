package pt.klx.learninghub.config;

import java.util.List;
import java.util.Map;

import jakarta.validation.constraints.NotEmpty;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pt.klx.learninghub.config.ConfigService.Param;
import pt.klx.learninghub.notification.NotificationService;
import pt.klx.learninghub.shared.security.AppRole;
import pt.klx.learninghub.shared.security.CurrentUser;

/** Business parameters (FD §2.5, AT05): Training edits; every role can read the reference date. */
@RestController
@RequestMapping("/api/v1/config")
public class ConfigController {

    private final ConfigService config;
    private final NotificationService notifications;

    public ConfigController(ConfigService config, NotificationService notifications) {
        this.config = config;
        this.notifications = notifications;
    }

    @GetMapping
    public List<Param> list() {
        CurrentUser.get().require(AppRole.TRAINING);
        return config.list();
    }

    @GetMapping("/public")
    public Map<String, Object> publicSettings() {
        CurrentUser.get();
        ConfigService.Settings s = config.settings();
        return Map.of("referenceDate", s.referenceDate(), "intervalStart", s.intervalStart(), "intervalEnd", s.intervalEnd());
    }

    /** Saves changed values, then recalculates; new risk transitions notify the people concerned. */
    @PutMapping
    public List<Param> update(@RequestBody @NotEmpty Map<String, String> changes) {
        CurrentUser u = CurrentUser.get();
        u.require(AppRole.TRAINING);
        config.update(changes, u.actor(), u.role().name());
        notifications.detectTransitions();
        return config.list();
    }

    @PostMapping("/restore-defaults")
    public List<Param> restore() {
        CurrentUser u = CurrentUser.get();
        u.require(AppRole.TRAINING);
        config.restoreDefaults(u.actor(), u.role().name());
        notifications.detectTransitions();
        return config.list();
    }
}
