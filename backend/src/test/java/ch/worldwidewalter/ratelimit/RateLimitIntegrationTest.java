package ch.worldwidewalter.ratelimit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.messaging.support.ExecutorSubscribableChannel;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Duration;

import static ch.worldwidewalter.TimeHelper.*;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The rate limits through the real filter chain (including Spring's ForwardedHeaderFilter from
 * {@code server.request.header.forwarded.strategy=framework}) and the real services. MockMvc's requests
 * come from 127.0.0.1, a trusted proxy, so each test client is told apart by the
 * {@code X-Forwarded-For} header Caddy would add.
 */
@SpringBootTest(properties = {
        "rate-limit.create-game.capacity=3", "rate-limit.create-game.refill-period=3m",
        "rate-limit.join-game.capacity=4", "rate-limit.join-game.refill-period=4m",
        "rate-limit.api.capacity=20", "rate-limit.api.refill-period=1m"})
@ActiveProfiles("test")
@AutoConfigureMockMvc
class RateLimitIntegrationTest {
    private static final String CREATE_BODY = "{\"playerName\":\"Host\",\"language\":\"en\"}";

    @Autowired
    private MockMvc mvc;
    @Autowired
    @Qualifier("clientInboundChannel")
    private ExecutorSubscribableChannel clientInboundChannel;

    @BeforeEach
    void setUp() {
        enableFixedClocked();
    }

    @AfterEach
    void tearDown() {
        disableFixedClocked();
    }

    private static MockHttpServletRequestBuilder from(MockHttpServletRequestBuilder request, String client) {
        return request.header("X-Forwarded-For", client);
    }

    private ResultActions createGame(String client) throws Exception {
        return mvc.perform(from(post("/api/games"), client)
                .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY));
    }

    private String createdGameId(String client) throws Exception {
        String body = createGame(client).andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return body.replaceAll(".*\"gameId\":\"([^\"]+)\".*", "$1");
    }

    @Test
    void creatingGamesIsThrottledAndRecovers() throws Exception {
        String client = "203.0.113.10";
        for (int i = 0; i < 3; i++) {
            createGame(client).andExpect(status().isOk());
        }
        createGame(client)
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "60"))
                .andExpect(header().exists("Content-Security-Policy"));

        createGame("198.51.100.10").andExpect(status().isOk());

        offsetFixedClockBy(Duration.ofMinutes(1));
        createGame(client).andExpect(status().isOk());
        createGame(client).andExpect(status().isTooManyRequests());
    }

    @Test
    void joiningIsThrottledPerClient() throws Exception {
        String gameId = createdGameId("203.0.113.20");
        String attacker = "203.0.113.21";
        for (int i = 0; i < 4; i++) {
            join(gameId, attacker, "fake" + i).andExpect(status().isOk());
        }
        join(gameId, attacker, "fake4").andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "60"));

        join(gameId, "198.51.100.20", "Maria").andExpect(status().isOk());
    }

    @Test
    void spoofedForwardedHeadersDoNotOpenANewBucket() throws Exception {
        String client = "203.0.113.30";
        for (int i = 0; i < 3; i++) {
            // A client-written hop left of the one Caddy appended, and an RFC 7239 header:
            // both ignored.
            mvc.perform(post("/api/games")
                            .header("X-Forwarded-For", "10.9.9." + i + ", " + client)
                            .header("Forwarded", "for=192.0.2." + i)
                            .contentType(MediaType.APPLICATION_JSON).content(CREATE_BODY))
                    .andExpect(status().isOk());
        }
        createGame(client).andExpect(status().isTooManyRequests());
    }

    @Test
    void generalApiLimitIsLooseButExists() throws Exception {
        String gameId = createdGameId("203.0.113.40");
        String client = "203.0.113.41";
        for (int i = 0; i < 20; i++) {
            mvc.perform(from(get("/api/games/" + gameId + "/lobby"), client)).andExpect(status().isOk());
        }
        mvc.perform(from(get("/api/games/" + gameId + "/lobby"), client))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "3"));
        // Its own budget: creating a game is still possible.
        createGame(client).andExpect(status().isOk());

        offsetFixedClockBy(Duration.ofSeconds(3));
        mvc.perform(from(get("/api/games/" + gameId + "/lobby"), client)).andExpect(status().isOk());
    }

    @Test
    void staticPagesAreNotLimited() throws Exception {
        for (int i = 0; i < 30; i++) {
            int code = mvc.perform(from(get("/swagger-ui.html"), "203.0.113.50")).andReturn().getResponse().getStatus();
            assertNotEquals(429, code);
        }
    }

    @Test
    void stompFramesAreLimitedOnTheInboundChannel() {
        assertTrue(clientInboundChannel.getInterceptors().stream()
                .anyMatch(StompRateLimitInterceptor.class::isInstance));
    }

    private ResultActions join(String gameId, String client, String name) throws Exception {
        return mvc.perform(from(post("/api/games/" + gameId + "/players"), client)
                .contentType(MediaType.APPLICATION_JSON).content("{\"playerName\":\"" + name + "\"}"));
    }
}
