package pt.klx.learninghub.ai;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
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

    public record GeneralQuestion(@NotBlank @Size(max = 1000) String question, @AssertTrue boolean acknowledged) {
    }

    private final AssistantService assistant;
    private final AssistantConversationService conversations;
    private final GroqChatService groq;

    public AssistantController(AssistantService assistant, AssistantConversationService conversations, GroqChatService groq) {
        this.assistant = assistant;
        this.conversations = conversations;
        this.groq = groq;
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

    /** Explicitly opted-in, stateless general chat. No Learning Hub facts or conversation history are included. */
    @PostMapping("/general-chat")
    public GroqChatService.Reply generalChat(@Valid @RequestBody GeneralQuestion q) {
        return groq.chat(CurrentUser.get(), q.question());
    }

    @GetMapping("/conversations")
    public List<AssistantConversationService.Conversation> conversations() {
        return conversations.list(CurrentUser.get());
    }

    @PostMapping("/conversations")
    @ResponseStatus(HttpStatus.CREATED)
    public AssistantConversationService.Conversation createConversation() {
        return conversations.create(CurrentUser.get());
    }

    @GetMapping("/conversations/{id}")
    public List<AssistantConversationService.Turn> conversation(@PathVariable UUID id) {
        return conversations.read(CurrentUser.get(), id);
    }

    @PostMapping("/conversations/{id}/questions")
    public AssistantService.Answer askInConversation(@PathVariable UUID id, @Valid @RequestBody Question q) {
        return conversations.ask(CurrentUser.get(), id, q);
    }

    @DeleteMapping("/conversations/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteConversation(@PathVariable UUID id) {
        conversations.delete(CurrentUser.get(), id);
    }
}
