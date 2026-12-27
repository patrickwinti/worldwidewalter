package ch.worldwidewalter.ratelimit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.support.MessageBuilder;

import java.time.Duration;

import static ch.worldwidewalter.TimeHelper.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class StompRateLimitInterceptorTest {
    private final MessageChannel channel = mock(MessageChannel.class);
    /** Two frames per minute and session (see TestLimits). */
    private final StompRateLimitInterceptor interceptor = new StompRateLimitInterceptor(TestLimits.properties());

    @BeforeEach
    void setUp() {
        enableFixedClocked();
    }

    @AfterEach
    void tearDown() {
        disableFixedClocked();
    }

    private static Message<byte[]> frame(SimpMessageType type, String sessionId) {
        var accessor = SimpMessageHeaderAccessor.create(type);
        accessor.setSessionId(sessionId);
        return MessageBuilder.createMessage(new byte[0], accessor.getMessageHeaders());
    }

    @Test
    void dropsFramesOverTheLimitOfTheirSession() {
        assertNotNull(interceptor.preSend(frame(SimpMessageType.CONNECT, "s1"), channel));
        assertNotNull(interceptor.preSend(frame(SimpMessageType.MESSAGE, "s1"), channel));
        assertNull(interceptor.preSend(frame(SimpMessageType.MESSAGE, "s1"), channel));
        assertNotNull(interceptor.preSend(frame(SimpMessageType.MESSAGE, "s2"), channel), "other sessions are unaffected");
    }

    @Test
    void neverDropsHeartbeatsOrDisconnects() {
        interceptor.preSend(frame(SimpMessageType.CONNECT, "s1"), channel);
        interceptor.preSend(frame(SimpMessageType.SUBSCRIBE, "s1"), channel);
        for (int i = 0; i < 10; i++) {
            assertNotNull(interceptor.preSend(frame(SimpMessageType.HEARTBEAT, "s1"), channel));
        }
        assertNotNull(interceptor.preSend(frame(SimpMessageType.DISCONNECT, "s1"), channel));
    }

    @Test
    void acceptsFramesAgainOnceRefilled() {
        interceptor.preSend(frame(SimpMessageType.MESSAGE, "s1"), channel);
        interceptor.preSend(frame(SimpMessageType.MESSAGE, "s1"), channel);
        assertNull(interceptor.preSend(frame(SimpMessageType.MESSAGE, "s1"), channel));

        offsetFixedClockBy(Duration.ofSeconds(30));
        assertNotNull(interceptor.preSend(frame(SimpMessageType.MESSAGE, "s1"), channel));
        offsetFixedClockBy(Duration.ofMinutes(5));
        interceptor.evictIdleSessions();
    }

    @Test
    void passesFramesWithoutSession() {
        var message = MessageBuilder.withPayload(new byte[0]).build();
        for (int i = 0; i < 5; i++) {
            assertSame(message, interceptor.preSend(message, channel));
        }
    }
}
