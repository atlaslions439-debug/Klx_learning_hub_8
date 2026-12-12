package pt.klx.learninghub.ai;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Flow;
import java.util.concurrent.TimeUnit;

import jakarta.validation.Validation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import pt.klx.learninghub.shared.api.ApiException;
import pt.klx.learninghub.shared.security.AppRole;
import pt.klx.learninghub.shared.security.CurrentUser;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GroqChatServiceTest {
    @Mock HttpClient http;
    @Mock HttpResponse<InputStream> response;
    private final JsonMapper json = JsonMapper.builder().build();
    private final CurrentUser user = new CurrentUser(7, "test@example.invalid", AppRole.EMPLOYEE);

    @Test
    void sends_only_the_current_message_and_fixed_instructions() throws Exception {
        when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<InputStream>>any()))
            .thenReturn(response);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(stream("{\"choices\":[{\"message\":{\"content\":\"Hello\"}}]}"));
        GroqChatService service = new GroqChatService("test-key", http, json);

        assertEquals("Hello", service.chat(user, "Explain Java").text());
        ArgumentCaptor<HttpRequest> request = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http).send(request.capture(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<InputStream>>any());
        assertEquals(URI.create("https://api.groq.com/openai/v1/chat/completions"), request.getValue().uri());
        JsonNode payload = json.readTree(readBody(request.getValue()));
        assertEquals(2, payload.path("messages").size());
        assertEquals("Explain Java", payload.path("messages").path(1).path("content").asText());
        assertFalse(payload.toString().contains(user.actor()));
        assertFalse(payload.toString().contains("test-key"));
    }

    @Test
    void rejects_missing_configuration_unauthorized_role_and_missing_consent() {
        GroqChatService unconfigured = new GroqChatService("", http, json);
        assertEquals("assistant.onlineNotConfigured", assertThrows(ApiException.class,
            () -> unconfigured.chat(user, "Hello")).code());
        GroqChatService configured = new GroqChatService("test-key", http, json);
        assertThrows(ApiException.class, () -> configured.chat(
            new CurrentUser(7, "test@example.invalid", AppRole.FINANCE), "Hello"));
        try (var factory = Validation.buildDefaultValidatorFactory()) {
            assertFalse(factory.getValidator().validate(new AssistantController.GeneralQuestion("Hello", false)).isEmpty());
            assertTrue(factory.getValidator().validate(new AssistantController.GeneralQuestion("Hello", true)).isEmpty());
            assertFalse(factory.getValidator().validate(new AssistantController.GeneralQuestion(" ", true)).isEmpty());
        }
        verifyNoInteractions(http);
    }

    @Test
    void surfaces_rate_limits_and_network_failures() throws Exception {
        when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<InputStream>>any()))
            .thenReturn(response).thenThrow(new IOException());
        when(response.statusCode()).thenReturn(429);
        when(response.body()).thenReturn(stream(""));
        GroqChatService service = new GroqChatService("test-key", http, json);
        assertEquals("assistant.onlineRateLimited", assertThrows(ApiException.class, () -> service.chat(user, "Hello")).code());
        assertEquals("assistant.onlineUnavailable", assertThrows(ApiException.class, () -> service.chat(user, "Hello")).code());
    }

    @Test
    void reports_rejected_groq_credentials_without_exposing_them() throws Exception {
        when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<InputStream>>any()))
            .thenReturn(response);
        when(response.statusCode()).thenReturn(401);
        when(response.body()).thenReturn(stream(""));
        ApiException error = assertThrows(ApiException.class,
            () -> new GroqChatService("test-key", http, json).chat(user, "Hello"));
        assertEquals("assistant.onlineCredentials", error.code());
        assertFalse(error.getMessage().contains("test-key"));
    }

    @Test
    void reports_empty_and_oversized_responses() throws Exception {
        when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<InputStream>>any()))
            .thenReturn(response);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn(stream(""), stream("x".repeat(65537)));
        GroqChatService service = new GroqChatService("test-key", http, json);
        assertEquals("assistant.onlineUnavailable", assertThrows(ApiException.class, () -> service.chat(user, "Hello")).code());
        assertEquals("assistant.onlineUnavailable", assertThrows(ApiException.class, () -> service.chat(user, "Hello")).code());
    }

    private static InputStream stream(String value) {
        return new ByteArrayInputStream(value.getBytes(StandardCharsets.UTF_8));
    }

    private static byte[] readBody(HttpRequest request) throws Exception {
        CompletableFuture<byte[]> result = new CompletableFuture<>();
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        request.bodyPublisher().orElseThrow().subscribe(new Flow.Subscriber<ByteBuffer>() {
            @Override public void onSubscribe(Flow.Subscription subscription) { subscription.request(Long.MAX_VALUE); }
            @Override public void onNext(ByteBuffer item) {
                byte[] bytes = new byte[item.remaining()];
                item.get(bytes);
                output.writeBytes(bytes);
            }
            @Override public void onError(Throwable error) { result.completeExceptionally(error); }
            @Override public void onComplete() { result.complete(output.toByteArray()); }
        });
        return result.get(5, TimeUnit.SECONDS);
    }
}
