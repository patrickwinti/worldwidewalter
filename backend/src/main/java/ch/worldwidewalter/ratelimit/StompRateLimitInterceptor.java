package ch.worldwidewalter.ratelimit;

import org.jspecify.annotations.NonNull;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Duration;

/**
 * Limits the STOMP frames one WebSocket session may send, so a single open socket cannot keep
 * the server busy with {@code /app/presence/register} lookups (each takes the game lock).
 *
 * <p>Heartbeats are never counted or dropped: the broker needs them to see the client is alive,
 * and dropping one would disconnect a well-behaved player. {@code DISCONNECT} always passes, so
 * the session's own cleanup runs. A frame over the limit is dropped silently; the client is
 * well-behaved only once it sends a handful of frames per connection.
 */
public class StompRateLimitInterceptor implements ChannelInterceptor {
    private final RateLimiter limiter;

    /**
     * @param properties the {@code websocketMessages} limit and the tracking cap
     */
    public StompRateLimitInterceptor(RateLimitProperties properties) {
        this.limiter = new RateLimiter("websocket-messages", properties.websocketMessages(),
                properties.maxTrackedClients());
    }

    /**
     * Lets the frame through, or drops it ({@code null}) if its session is over the limit.
     *
     * @param message the inbound STOMP frame
     * @param channel the client inbound channel
     * @return the message, or {@code null} to drop it
     */
    @Override
    public Message<?> preSend(@NonNull Message<?> message, @NonNull MessageChannel channel) {
        SimpMessageType type = SimpMessageHeaderAccessor.getMessageType(message.getHeaders());
        String sessionId = SimpMessageHeaderAccessor.getSessionId(message.getHeaders());
        if (sessionId == null || type == SimpMessageType.HEARTBEAT || type == SimpMessageType.DISCONNECT
                || type == SimpMessageType.DISCONNECT_ACK) {
            return message;
        }
        Duration wait = limiter.tryAcquire(sessionId);
        return wait.isZero() ? message : null;
    }

    /**
     * Forgets the sessions whose buckets have refilled; closed sessions disappear this way too.
     */
    @Scheduled(fixedRateString = "${rate-limit.eviction-interval}", initialDelayString = "${rate-limit.eviction-interval}")
    public void evictIdleSessions() {
        limiter.evictIdle();
    }
}
