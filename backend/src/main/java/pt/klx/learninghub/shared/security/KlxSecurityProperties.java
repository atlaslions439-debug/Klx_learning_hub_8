package pt.klx.learninghub.shared.security;

import java.time.Duration;
import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Security settings bound from {@code klx.security.*}. Secrets come from environment variables only.
 *
 * @param jwtSecret          base64-encoded HS256 key (at least 32 bytes once decoded)
 * @param tokenTtl           lifetime of an access token (ADR-03: 15 minutes)
 * @param corsAllowedOrigins browser origins allowed to call the API
 */
@Validated
@ConfigurationProperties("klx.security")
public record KlxSecurityProperties(
        @NotBlank String jwtSecret,
        @NotNull Duration tokenTtl,
        @NotEmpty List<String> corsAllowedOrigins) {
}
