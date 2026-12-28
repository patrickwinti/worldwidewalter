package ch.worldwidewalter.websocket;

import org.jspecify.annotations.NonNull;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.support.ChannelInterceptor;

/**
 * Lets clients send messages to the application only ({@code /app/...}), never to the broker.
 *
 * <p>The simple broker listens on the client inbound channel too and relays whatever a client
 * sends to a {@code /topic} destination to all its subscribers. Without this check anybody who
 * knows a game code could forge the lobby and round messages of that game. The server's own
 * broadcasts take the broker channel and never pass here.
 *
 * <p>The check is on the message type, not on the STOMP command {@code SEND}: a client may just
 * as well send a {@code MESSAGE} frame, which Spring decodes to the same type and the broker
 * relays alike. All other frames (connect, subscribe, heartbeat, disconnect...) pass. A rejected
 * frame is dropped silently, like one over the rate limit.
 */
class ClientDestinationInterceptor implements ChannelInterceptor {

    private static final String ALLOWED_PREFIX = WebSocketConfig.APPLICATION_PREFIX + "/";

    /**
     * Lets the frame through, or drops it ({@code null}) if it is a message that is not addressed
     * to the application.
     *
     * @param message the inbound STOMP frame
     * @param channel the client inbound channel
     * @return the message, or {@code null} to drop it
     */
    @Override
    public Message<?> preSend(@NonNull Message<?> message, @NonNull MessageChannel channel) {
        if (SimpMessageHeaderAccessor.getMessageType(message.getHeaders()) != SimpMessageType.MESSAGE) {
            return message;
        }
        String destination = SimpMessageHeaderAccessor.getDestination(message.getHeaders());
        return destination != null && destination.startsWith(ALLOWED_PREFIX) ? message : null;
    }
}
