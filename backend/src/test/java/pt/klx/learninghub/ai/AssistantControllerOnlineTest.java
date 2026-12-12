package pt.klx.learninghub.ai;

import java.net.http.HttpClient;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import pt.klx.learninghub.shared.api.GlobalExceptionHandler;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AssistantControllerOnlineTest {
    private final JsonMapper json = JsonMapper.builder().build();

    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void missing_groq_key_is_returned_as_an_actionable_problem_code() throws Exception {
        Jwt jwt = Jwt.withTokenValue("test").header("alg", "none").claim("emp", 1L)
            .claim("email", "test@example.invalid").claim("role", "EMPLOYEE").build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
        GroqChatService groq = new GroqChatService("", mock(HttpClient.class), json);
        MockMvc mvc = MockMvcBuilders.standaloneSetup(new AssistantController(
            mock(AssistantService.class), mock(AssistantConversationService.class), groq))
            .setControllerAdvice(new GlobalExceptionHandler()).build();

        String response = mvc.perform(post("/api/v1/assistant/general-chat")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"question\":\"Hello\",\"acknowledged\":true}"))
            .andExpect(status().isServiceUnavailable()).andReturn().getResponse().getContentAsString();
        assertEquals("assistant.onlineNotConfigured", json.readTree(response).path("code").asText());
    }
}
