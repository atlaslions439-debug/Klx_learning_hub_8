package pt.klx.learninghub.request;

import java.math.BigDecimal;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pt.klx.learninghub.request.RequestService.Approver;
import pt.klx.learninghub.request.RequestService.NewRequest;
import pt.klx.learninghub.request.RequestService.RequestDto;
import pt.klx.learninghub.shared.security.AppRole;
import pt.klx.learninghub.shared.security.CurrentUser;

@RestController
@RequestMapping("/api/v1")
public class RequestController {

    public record SubmitRequest(@Size(max = 40) String courseId, @Size(max = 40) String certificationId,
                                @NotNull @DecimalMin("0") @DecimalMax("1000000") BigDecimal costEur,
                                @DecimalMin("0") @DecimalMax("10000") BigDecimal durationHours,
                                @NotBlank @Size(max = 2000) String justification, @Size(max = 60) String costCentre) {
    }

    public record DecisionRequest(@NotNull Boolean approve, @Size(max = 1000) String comment) {
    }

    public record ApproverRequest(@NotBlank String role, @NotNull Long employeeId) {
    }

    private final RequestService requests;

    public RequestController(RequestService requests) {
        this.requests = requests;
    }

    @PostMapping("/requests")
    public RequestDto submit(@Valid @RequestBody SubmitRequest r) {
        return requests.submit(CurrentUser.get(), new NewRequest(r.courseId(), r.certificationId(), r.costEur(),
            r.durationHours(), r.justification(), r.costCentre()));
    }

    /** Requests visible to the caller's role and scope. */
    @GetMapping("/requests")
    public List<RequestDto> list(@RequestParam(required = false) String state) {
        return requests.visible(CurrentUser.get(), state, false);
    }

    @GetMapping("/requests/{id}")
    public RequestDto get(@PathVariable String id) {
        return requests.get(CurrentUser.get(), id);
    }

    /** Requests waiting for a decision from the caller, at their stage. */
    @GetMapping("/approvals/pending")
    public List<RequestDto> pending() {
        CurrentUser u = CurrentUser.get();
        u.require(AppRole.MANAGER, AppRole.TRAINING, AppRole.FINANCE);
        return requests.visible(u, null, true);
    }

    @PostMapping("/requests/{id}/decision")
    public RequestDto decide(@PathVariable String id, @Valid @RequestBody DecisionRequest r) {
        CurrentUser u = CurrentUser.get();
        u.require(AppRole.MANAGER, AppRole.TRAINING, AppRole.FINANCE);
        return requests.decide(u, id, r.approve(), r.comment());
    }

    @GetMapping("/approvers")
    public List<Approver> approvers() {
        CurrentUser.get().require(AppRole.TRAINING);
        return requests.approvers();
    }

    @PutMapping("/approvers")
    public List<Approver> configure(@Valid @RequestBody ApproverRequest r) {
        return requests.configureApprover(CurrentUser.get(), r.role(), r.employeeId());
    }
}
