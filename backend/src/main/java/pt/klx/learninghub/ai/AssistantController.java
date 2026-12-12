package pt.klx.learninghub.ai;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pt.klx.learninghub.shared.security.CurrentUser;

@RestController
@RequestMapping("/api/v1/assistant")
public class AssistantController {

    public record Question(@NotBlank @Size(max = 1000) String question,
                           @Pattern(regexp = "en|fr|pt") String language,
                           @Pattern(regexp = "GENERAL|TEAM_DASHBOARD|APPROVALS|LEARNING_PATHS|KPI_DASHBOARD")
                           String pageContext) {
    }

    private final AssistantService assistant;

    public AssistantController(AssistantService assistant) {
        this.assistant = assistant;
    }

    /** The role's supported questions in the requested language; no data is read. */
    @GetMapping("/suggestions")
    public java.util.List<String> suggestions(@RequestParam(defaultValue = "en") String language) {
        CurrentUser u = CurrentUser.get();
        u.require(pt.klx.learninghub.shared.security.AppRole.EMPLOYEE, pt.klx.learninghub.shared.security.AppRole.MANAGER,
            pt.klx.learninghub.shared.security.AppRole.TRAINING);
        return Templates.suggestions(Templates.lang(language), u.role());
    }

    @PostMapping("/ask")
    public AssistantService.Answer ask(@Valid @RequestBody Question q) {
        return assistant.ask(CurrentUser.get(), q.question(), q.language(), q.pageContext());
    }
}
