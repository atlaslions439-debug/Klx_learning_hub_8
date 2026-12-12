package pt.klx.learninghub.admin;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import pt.klx.learninghub.audit.AuditService;
import pt.klx.learninghub.ingestion.BaselineLoader;
import pt.klx.learninghub.ingestion.DataFiles;
import pt.klx.learninghub.notification.NotificationService;

/**
 * Loads the common baseline on first start of an empty database (FD §4.1 step 1). There is deliberately no
 * HTTP endpoint for it: nobody can sign in before the HR register exists, and a loaded database is never wiped.
 */
@Component
public class BaselineBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(BaselineBootstrap.class);

    private final BaselineLoader loader;
    private final NotificationService notifications;
    private final DataFiles files;
    private final JdbcTemplate jdbc;
    private final boolean autoInit;

    public BaselineBootstrap(BaselineLoader loader, NotificationService notifications, DataFiles files,
                             JdbcTemplate jdbc, @Value("${klx.baseline.auto-init:true}") boolean autoInit) {
        this.loader = loader;
        this.notifications = notifications;
        this.files = files;
        this.jdbc = jdbc;
        this.autoInit = autoInit;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!autoInit) {
            return;
        }
        String state = jdbc.queryForObject("SELECT state_value FROM system_state WHERE state_key = 'INITIALIZED'", String.class);
        if ("false".equals(state)) {
            if (!files.available()) {
                log.warn("Baseline not loaded: dataset folder {} not found (set KLX_DATA_DIR)", files.root());
                return;
            }
            loader.initialize(AuditService.SYSTEM, "SYSTEM");
            state = "pending-seen";
        }
        if ("pending-seen".equals(state)) {
            int n = notifications.establishBaseline();
            log.info("Baseline initialized; {} obligation states recorded without notifications", n);
        }
    }
}
