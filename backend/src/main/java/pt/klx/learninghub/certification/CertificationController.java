package pt.klx.learninghub.certification;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pt.klx.learninghub.certification.CertificationService.CertificationDto;
import pt.klx.learninghub.certification.CertificationService.NewCertification;
import pt.klx.learninghub.notification.NotificationService;
import pt.klx.learninghub.shared.security.CurrentUser;

@RestController
@RequestMapping("/api/v1/certifications")
public class CertificationController {

    public record RegisterRequest(@NotBlank @Size(max = 200) String name, @NotBlank @Size(max = 200) String issuer,
                                  @NotNull LocalDate obtainedDate, LocalDate expiryDate, @NotNull Boolean roleRelevant,
                                  @NotBlank @Size(max = 500) String evidenceReference,
                                  @DecimalMin("0") BigDecimal costEur, @Size(max = 40) String replacesId,
                                  @Size(max = 2000) String justification) {
    }

    public record ValidationRequest(@NotNull Boolean valid) {
    }

    private final CertificationService certifications;
    private final NotificationService notifications;

    public CertificationController(CertificationService certifications, NotificationService notifications) {
        this.certifications = certifications;
        this.notifications = notifications;
    }

    @PostMapping
    public CertificationDto register(@Valid @RequestBody RegisterRequest r) {
        return certifications.register(CurrentUser.get(), new NewCertification(r.name(), r.issuer(), r.obtainedDate(),
            r.expiryDate(), r.roleRelevant(), r.evidenceReference(), r.costEur(), r.replacesId(), r.justification()));
    }

    @GetMapping
    public List<CertificationDto> list(@RequestParam(required = false) Long employeeId,
                                       @RequestParam(required = false) String state) {
        return certifications.list(CurrentUser.get(), employeeId, state);
    }

    @GetMapping("/{id}")
    public CertificationDto get(@PathVariable String id) {
        return certifications.get(CurrentUser.get(), id);
    }

    @PostMapping("/{id}/validation")
    public CertificationDto validate(@PathVariable String id, @Valid @RequestBody ValidationRequest r) {
        CertificationDto c = certifications.validate(CurrentUser.get(), id, r.valid());
        notifications.detectTransitions();
        return c;
    }
}
