package pt.klx.learninghub.shared.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Base64;

import org.junit.jupiter.api.Test;

class JwtKeysTest {

    @Test
    void acceptsA256BitKey() {
        String secret = Base64.getEncoder().encodeToString(new byte[32]);
        assertThat(JwtKeys.hmacKey(secret).getAlgorithm()).isEqualTo("HmacSHA256");
    }

    @Test
    void rejectsMissingSecret() {
        assertThatThrownBy(() -> JwtKeys.hmacKey(" "))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("not set");
    }

    @Test
    void rejectsShortKey() {
        String secret = Base64.getEncoder().encodeToString(new byte[16]);
        assertThatThrownBy(() -> JwtKeys.hmacKey(secret))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("at least 32 bytes");
    }

    @Test
    void rejectsNonBase64() {
        assertThatThrownBy(() -> JwtKeys.hmacKey("not base64 !!"))
            .isInstanceOf(IllegalStateException.class)
            .hasMessageContaining("base64");
    }
}
