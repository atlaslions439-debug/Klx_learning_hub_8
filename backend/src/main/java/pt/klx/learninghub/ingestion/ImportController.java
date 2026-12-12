package pt.klx.learninghub.ingestion;

import java.io.IOException;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import pt.klx.learninghub.notification.NotificationService;
import pt.klx.learninghub.shared.api.ApiException;
import pt.klx.learninghub.shared.security.AppRole;
import pt.klx.learninghub.shared.security.CurrentUser;

/**
 * Incremental provider import (FD §2.2, AT02): Training uploads a provider export; rows already imported are
 * skipped by source key, so re-importing the same file changes nothing.
 */
@RestController
@RequestMapping("/api/v1/imports")
public class ImportController {

    private static final long MAX_BYTES = 20L * 1024 * 1024;

    private final ProviderImportService imports;
    private final NotificationService notifications;

    public ImportController(ProviderImportService imports, NotificationService notifications) {
        this.imports = imports;
        this.notifications = notifications;
    }

    @PostMapping("/provider")
    public ProviderImportService.ImportResult upload(@RequestParam("file") MultipartFile file) throws IOException {
        CurrentUser u = CurrentUser.get();
        u.require(AppRole.TRAINING);
        if (file.isEmpty() || file.getSize() > MAX_BYTES) {
            throw ApiException.invalid("import.fileSize", "The file is empty or larger than 20 MB");
        }
        String name = file.getOriginalFilename() == null ? "upload" : file.getOriginalFilename()
            .replaceAll("[^A-Za-z0-9._ -]", "_");
        String lower = name.toLowerCase();
        if (!lower.endsWith(".csv") && !lower.endsWith(".xlsx")) {
            throw ApiException.invalid("import.fileType", "Only CSV or XLSX provider exports are accepted");
        }
        ProviderImportService.ImportResult r = imports.importFile(name, file.getBytes(), u.actor(), u.role().name());
        notifications.detectTransitions();
        return r;
    }
}
