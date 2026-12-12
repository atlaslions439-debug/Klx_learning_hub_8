package pt.klx.learninghub.ai;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import pt.klx.learninghub.shared.api.ApiException;
import pt.klx.learninghub.shared.security.AppRole;
import pt.klx.learninghub.shared.security.CurrentUser;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Stateless, explicitly requested general chat; no Learning Hub records or conversation history are sent. */
@Service
public class GroqChatService {
    public record Reply(String text, String model) {}

    private static final Logger LOG = LoggerFactory.getLogger(GroqChatService.class);
    private static final URI ENDPOINT = URI.create("https://api.groq.com/openai/v1/chat/completions");
    private static final String MODEL = "openai/gpt-oss-20b";
    private static final int MAX_RESPONSE_BYTES = 65536;
    private final String apiKey;
    private final HttpClient http;
    private final JsonMapper json;

    @Autowired
    public GroqChatService(@Value("${GROQ_API_KEY:}") String apiKey) {
        this(apiKey, HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER).build(), JsonMapper.builder().build());
    }

    GroqChatService(String apiKey, HttpClient http, JsonMapper json) {
        this.apiKey = apiKey;
        this.http = http;
        this.json = json;
    }

    public Reply chat(CurrentUser user, String question) {
        user.require(AppRole.EMPLOYEE, AppRole.MANAGER, AppRole.TRAINING);
        if (apiKey == null || apiKey.isBlank()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "assistant.onlineNotConfigured", "Online AI is not configured");
        }
        String body = json.writeValueAsString(Map.of(
            "model", MODEL,
            "max_completion_tokens", 1024,
            "reasoning_effort", "low",
            "messages", List.of(
                Map.of("role", "system", "content", "You are a general learning assistant. You have no access to the user's Learning Hub records. Do not claim that you have seen them."),
                Map.of("role", "user", "content", question))));
        HttpRequest request = HttpRequest.newBuilder(ENDPOINT)
            .timeout(Duration.ofSeconds(30))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer " + apiKey)
            .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        try {
            HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream stream = response.body()) {
                if (response.statusCode() == 429) {
                    throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "assistant.onlineRateLimited", "Online AI rate limit reached");
                }
                if (response.statusCode() == 401 || response.statusCode() == 403) {
                    LOG.warn("Online AI rejected the configured credentials");
                    throw new ApiException(HttpStatus.BAD_GATEWAY, "assistant.onlineCredentials", "Online AI credentials rejected");
                }
                if (response.statusCode() != 200) {
                    LOG.warn("Online AI returned HTTP {}", response.statusCode());
                    throw unavailable();
                }
                byte[] bytes = stream.readNBytes(MAX_RESPONSE_BYTES + 1);
                if (bytes.length > MAX_RESPONSE_BYTES) {
                    LOG.warn("Online AI response exceeded size limit");
                    throw unavailable();
                }
                JsonNode root = json.readTree(bytes);
                if (root == null) {
                    LOG.warn("Online AI returned an empty response");
                    throw unavailable();
                }
                String text = root.path("choices").path(0).path("message").path("content").asText("").trim();
                if (text.isEmpty()) {
                    LOG.warn("Online AI returned an empty response");
                    throw unavailable();
                }
                return new Reply(text, MODEL);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LOG.warn("Online AI request interrupted");
            throw unavailable();
        } catch (IOException | tools.jackson.core.JacksonException e) {
            LOG.warn("Online AI request failed: {}", e.getClass().getSimpleName());
            throw unavailable();
        }
    }

    private static ApiException unavailable() {
        return new ApiException(HttpStatus.BAD_GATEWAY, "assistant.onlineUnavailable", "Online AI is unavailable");
    }
}
