package pt.klx.learninghub.ai;

import java.io.IOException;
import java.net.URI;
import java.net.ProxySelector;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Rephrases authorized deterministic answers using a local Ollama model only. */
@Component
public class OllamaPhraser {
    private static final Logger LOG = LoggerFactory.getLogger(OllamaPhraser.class);
    static final String MODEL = "llama3.2:3b";
    private static final URI ENDPOINT = URI.create("http://127.0.0.1:11434/api/chat");
    private final HttpClient http;
    private final JsonMapper json;

    public OllamaPhraser() {
        this(HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2))
            .proxy(ProxySelector.of(null))
            .followRedirects(HttpClient.Redirect.NEVER).build(), JsonMapper.builder().build());
    }

    OllamaPhraser(HttpClient http, JsonMapper json) {
        this.http = http;
        this.json = json;
    }

    AiPhraser.Outcome phrase(String system, String user, String grounding) {
        String body = json.writeValueAsString(Map.of(
            "model", MODEL,
            "stream", false,
            "messages", List.of(Map.of("role", "system", "content", system),
                Map.of("role", "user", "content", user)),
            "options", Map.of("temperature", 0)));
        HttpRequest request = HttpRequest.newBuilder(ENDPOINT)
            .timeout(Duration.ofSeconds(90))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body)).build();
        try {
            HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status != 200) {
                LOG.warn("Local AI request failed with HTTP status {}", status);
                return rejected("local AI unavailable");
            }
            JsonNode result = json.readTree(response.body());
            String text = result.path("message").path("content").asText("").trim();
            if (text.isEmpty()) return rejected("empty response");
            String problem = AiPhraser.ungrounded(text, grounding);
            return problem == null
                ? new AiPhraser.Outcome(Optional.of(text), true, null, MODEL)
                : rejected(problem);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            LOG.warn("Local AI request interrupted");
            return rejected("local AI interrupted");
        } catch (IOException | tools.jackson.core.JacksonException e) {
            LOG.warn("Local AI request failed: {}", e.getClass().getSimpleName());
            return rejected("local AI unavailable");
        }
    }

    private static AiPhraser.Outcome rejected(String reason) {
        return new AiPhraser.Outcome(Optional.empty(), true, reason, MODEL);
    }
}
