package ch.worldwidewalter.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Runs without a Spring profile, i.e. with the production configuration, and marks requests as
 * HTTPS the way the reverse proxy does.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ProductionHardeningTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void httpsResponsesCarryAllSecurityHeaders() throws Exception {
        mvc.perform(get("/api/version").header("X-Forwarded-Proto", "https"))
                .andExpect(status().isOk())
                .andExpect(header().string("Strict-Transport-Security", "max-age=31536000"))
                .andExpect(header().string("Content-Security-Policy", SecurityHeadersFilter.CONTENT_SECURITY_POLICY))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().string("Referrer-Policy", "strict-origin-when-cross-origin"))
                .andExpect(header().string("X-Frame-Options", "DENY"));
    }

    @Test
    void httpRedirectCarriesTheHeadersExceptHsts() throws Exception {
        mvc.perform(get("/api/version"))
                .andExpect(status().isMovedPermanently())
                .andExpect(header().doesNotExist("Strict-Transport-Security"))
                .andExpect(header().exists("Content-Security-Policy"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api-docs", "/api-docs.yaml", "/api-docs/swagger-config",
            "/swagger-ui.html", "/swagger-ui/index.html"})
    void apiDocumentationIsOff(String path) throws Exception {
        mvc.perform(get(path).header("X-Forwarded-Proto", "https"))
                .andExpect(status().isNotFound());
    }
}
