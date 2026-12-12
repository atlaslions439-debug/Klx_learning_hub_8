package pt.klx.learninghub;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * F0 smoke test against a real PostgreSQL 16 (Testcontainers): the context starts,
 * Flyway applies V1, health is public, everything else is denied by default.
 * Skipped (not failed) when no Docker daemon is reachable.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers(disabledWithoutDocker = true)
class ApplicationSmokeIT {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16-alpine");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
        registry.add("spring.flyway.url", POSTGRES::getJdbcUrl);
        registry.add("spring.flyway.user", POSTGRES::getUsername);
        registry.add("spring.flyway.password", POSTGRES::getPassword);
        // Test-only key (48 random-looking bytes, base64); never used outside tests.
        registry.add("klx.security.jwt-secret",
                () -> "dGVzdC1vbmx5LWtleS1mb3Itc21va2UtdGVzdHMtbm90LWEtcmVhbC1zZWNyZXQhIQ==");
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void healthIsPublicAndUp() throws Exception {
        mvc.perform(get("/actuator/health"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("UP"));
    }

    @Test
    void apiIsDeniedWithoutToken() throws Exception {
        mvc.perform(get("/api/v1/me"))
            .andExpect(status().isUnauthorized())
            .andExpect(header().string("X-Frame-Options", "DENY"))
            .andExpect(header().exists("Content-Security-Policy"));
    }

    @Test
    void forgedTokenIsRejected() throws Exception {
        // alg=none token: must never be accepted (SECURITY_ANALYSIS.md S02).
        String unsigned = "eyJhbGciOiJub25lIn0.eyJzdWIiOiJ4Iiwicm9sZSI6IlRSQUlOSU5HIn0.";
        mvc.perform(get("/api/v1/me").header("Authorization", "Bearer " + unsigned))
            .andExpect(status().isUnauthorized());
    }

    @Test
    void baselineMigrationApplied() {
        String initialized = jdbc.queryForObject(
                "select state_value from hub.system_state where state_key = 'INITIALIZED'", String.class);
        assertThat(initialized).isEqualTo("false");
    }
}
