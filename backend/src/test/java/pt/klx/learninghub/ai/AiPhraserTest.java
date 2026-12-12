package pt.klx.learninghub.ai;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class AiPhraserTest {

    @Test void grounded_number_passes() {
        assertNull(AiPhraser.ungrounded("Your compliance rate is 42.5%.", "42.5"));
    }

    @Test void ungrounded_number_rejected() {
        String result = AiPhraser.ungrounded("There are 99 pending items.", "42");
        assertNotNull(result);
        assertTrue(result.contains("99"));
    }

    @Test void comma_decimal_accepted() {
        assertNull(AiPhraser.ungrounded("Le taux est de 42,50%.", "42.50"));
    }

    @Test void trailing_zero_normalized() {
        assertNull(AiPhraser.ungrounded("Score: 3.1", "3.10"));
    }

    @Test void grounded_email_passes() {
        assertNull(AiPhraser.ungrounded("Contact alice@test.com for details.", "alice@test.com"));
    }

    @Test void ungrounded_email_rejected() {
        String result = AiPhraser.ungrounded("Contact bob@evil.com for details.", "alice@test.com");
        assertNotNull(result);
        assertTrue(result.contains("e-mail"));
    }

    @Test void no_numbers_no_emails_passes() {
        assertNull(AiPhraser.ungrounded("Everything looks good.", "Some facts here"));
    }

    @Test void disabled_when_no_key() {
        AiPhraser phraser = new AiPhraser("", "anthropic", new OllamaPhraser());
        assertFalse(phraser.enabled());
    }

    @Test void disabled_outcome() {
        AiPhraser phraser = new AiPhraser("", "anthropic", new OllamaPhraser());
        AiPhraser.Outcome out = phraser.phrase("en", "test?", "answer", "[]");
        assertTrue(out.text().isEmpty());
        assertFalse(out.attempted());
    }

    @Test void ollama_provider_uses_local_phraser() {
        OllamaPhraser local = mock(OllamaPhraser.class);
        AiPhraser.Outcome response = new AiPhraser.Outcome(java.util.Optional.of("Answer"), true, null, "local");
        when(local.phrase(anyString(), anyString(), anyString())).thenReturn(response);
        AiPhraser phraser = new AiPhraser("", "ollama", local);
        assertTrue(phraser.enabled());
        assertEquals(response, phraser.phrase("en", "question", "answer", "[]"));
        verify(local).phrase(anyString(), anyString(), anyString());
    }

    @Test void rules_provider_never_calls_local_model() {
        OllamaPhraser local = mock(OllamaPhraser.class);
        AiPhraser phraser = new AiPhraser("not-a-real-key", "rules", local);
        assertFalse(phraser.enabled());
        assertFalse(phraser.phrase("en", "question", "answer", "[]").attempted());
        verifyNoInteractions(local);
    }

    @Test void rejects_unknown_provider() {
        assertThrows(IllegalArgumentException.class, () -> new AiPhraser("", "unknown", new OllamaPhraser()));
    }
}
