package ch.worldwidewalter.ratelimit;

import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.Duration;
import java.util.List;

import static ch.worldwidewalter.TimeHelper.*;
import static org.junit.jupiter.api.Assertions.*;

class RateLimitFilterTest {
    /** create 2, join 3, api 5, websocket handshake 1 per minute and client (see TestLimits). */
    private final RateLimitFilter filter = new RateLimitFilter(TestLimits.properties(),
            new ClientIpResolver(List.of(IpRange.parse("127.0.0.0/8"))));

    @BeforeEach
    void setUp() {
        enableFixedClocked();
    }

    @AfterEach
    void tearDown() {
        disableFixedClocked();
    }

    private MockHttpServletResponse send(String method, String uri, String client) throws Exception {
        var request = new MockHttpServletRequest(method, uri);
        request.setRemoteAddr(client);
        var response = new MockHttpServletResponse();
        FilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        return response;
    }

    private int countAccepted(String method, String uri, String client, int attempts) throws Exception {
        int accepted = 0;
        for (int i = 0; i < attempts; i++) {
            if (send(method, uri, client).getStatus() == 200) {
                accepted++;
            }
        }
        return accepted;
    }

    @Test
    void eachKindOfRequestHasItsOwnLimit() throws Exception {
        String client = "203.0.113.9";
        assertEquals(2, countAccepted("POST", "/api/games", client, 10));
        assertEquals(3, countAccepted("POST", "/api/games/ABCD/players", client, 10));
        assertEquals(1, countAccepted("GET", "/ws", client, 10));
        assertEquals(5, countAccepted("GET", "/api/games/ABCD/lobby", client, 10));
    }

    @Test
    void otherPlayerEndpointsAreNotJoins() throws Exception {
        String client = "203.0.113.9";
        // Rejoin and leave share the general limit rather than eating into the join limit.
        assertEquals(5, countAccepted("POST", "/api/games/ABCD/players/p1/rejoin", client, 10));
        assertEquals(3, countAccepted("POST", "/api/games/ABCD/players", client, 10));
    }

    @Test
    void disguisedPathsCountLikeTheControllerTheyReach() throws Exception {
        String client = "203.0.113.9";
        assertEquals(2, countAccepted("POST", "/api/games", client, 5));
        // Spring MVC routes all of these to the same controller method.
        for (String uri : List.of("/api/%67ames", "/%61pi/games", "/api/games;x=1", "/api;x/games")) {
            assertEquals(429, send("POST", uri, client).getStatus(), uri);
        }
        assertEquals(3, countAccepted("POST", "/api/games/ABCD;x/player%73", client, 5));
    }

    @Test
    void aGatewayHidingManyClientsGetsAMultipleOfTheLimit() throws Exception {
        // 127.0.0.1 is a trusted proxy here: factor 3 on "create 2" (see TestLimits).
        assertEquals(6, countAccepted("POST", "/api/games", "127.0.0.1", 10));
    }

    @Test
    void staticFilesAreNotLimited() throws Exception {
        assertEquals(50, countAccepted("GET", "/index.html", "203.0.113.9", 50));
        assertEquals(50, countAccepted("GET", "/", "203.0.113.9", 50));
    }

    @Test
    void refusalCarries429AndRetryAfter() throws Exception {
        send("POST", "/api/games", "203.0.113.9");
        send("POST", "/api/games", "203.0.113.9");
        var refused = send("POST", "/api/games", "203.0.113.9");
        assertEquals(429, refused.getStatus());
        assertEquals("30", refused.getHeader("Retry-After"));
        assertTrue(refused.getContentAsString().contains("30"));
    }

    @Test
    void retryAfterIsRoundedUpToWholeSeconds() throws Exception {
        send("POST", "/api/games", "203.0.113.9");
        send("POST", "/api/games", "203.0.113.9");
        offsetFixedClockBy(Duration.ofMillis(29_500));
        assertEquals("1", send("POST", "/api/games", "203.0.113.9").getHeader("Retry-After"));
    }

    @Test
    void clientsAreLimitedSeparately() throws Exception {
        assertEquals(2, countAccepted("POST", "/api/games", "203.0.113.9", 5));
        assertEquals(2, countAccepted("POST", "/api/games", "198.51.100.1", 5));
    }

    @Test
    void evictionKeepsExhaustedClientsLimited() throws Exception {
        countAccepted("POST", "/api/games", "203.0.113.9", 5);
        filter.evictIdleClients();
        assertEquals(429, send("POST", "/api/games", "203.0.113.9").getStatus());
    }
}
