package pt.klx.learninghub.ai;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import tools.jackson.databind.json.JsonMapper;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OllamaPhraserTest {
    @Mock HttpClient http;
    @Mock HttpResponse<String> response;
    private OllamaPhraser phraser;

    @BeforeEach void setUp() {
        phraser = new OllamaPhraser(http, JsonMapper.builder().build());
    }

    @Test void calls_only_local_endpoint_and_returns_grounded_answer() throws Exception {
        when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any())).thenReturn(response);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn("{\"message\":{\"content\":\"There are 3 courses.\"}}");

        AiPhraser.Outcome outcome = phraser.phrase("system", "question", "There are 3 courses.");

        assertEquals("There are 3 courses.", outcome.text().orElseThrow());
        ArgumentCaptor<HttpRequest> request = ArgumentCaptor.forClass(HttpRequest.class);
        verify(http).send(request.capture(), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());
        assertEquals(URI.create("http://127.0.0.1:11434/api/chat"), request.getValue().uri());
        assertEquals("llama3.2:3b", outcome.model());
    }

    @Test void rejects_ungrounded_output() throws Exception {
        when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any())).thenReturn(response);
        when(response.statusCode()).thenReturn(200);
        when(response.body()).thenReturn("{\"message\":{\"content\":\"There are 99 courses.\"}}");
        AiPhraser.Outcome outcome = phraser.phrase("system", "question", "There are 3 courses.");
        assertTrue(outcome.text().isEmpty());
        assertTrue(outcome.rejectedReason().contains("number not in facts"));
    }

    @Test void returns_failure_when_local_service_is_unavailable() throws Exception {
        when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any())).thenThrow(new IOException());
        AiPhraser.Outcome outcome = phraser.phrase("system", "question", "facts");
        assertTrue(outcome.attempted());
        assertTrue(outcome.text().isEmpty());
        assertEquals("local AI unavailable", outcome.rejectedReason());
    }

    @Test void rejects_http_errors_and_malformed_responses() throws Exception {
        when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any())).thenReturn(response);
        when(response.statusCode()).thenReturn(404, 200);
        when(response.body()).thenReturn("{invalid");
        assertTrue(phraser.phrase("system", "question", "facts").text().isEmpty());
        assertEquals("local AI unavailable", phraser.phrase("system", "question", "facts").rejectedReason());
    }
}
