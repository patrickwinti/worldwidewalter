package ch.worldwidewalter.websocket;

import org.jspecify.annotations.NonNull;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.support.ChannelInterceptor;

import java.util.regex.Pattern;

/**
 * Lets clients send messages to the application only ({@code /app/...}), never to the broker, and
 * subscribe only to the lobby, round and laughs topics of one game they name.
 *
 * <p>The simple broker listens on the client inbound channel too and relays whatever a client
 * sends to a {@code /topic} destination to all its subscribers. Without this check anybody who
 * knows a game code could forge the lobby and round messages of that game. The server's own
 * broadcasts take the broker channel and never pass here.
 *
 * <p>The broker also treats the destination of a subscription as a pattern, so one to
 * {@code /topic/**} would receive the broadcasts of every game, without knowing any game code.
 *
 * <p>The check is on the message type, not on the STOMP command {@code SEND}: a client may just
 * as well send a {@code MESSAGE} frame, which Spring decodes to the same type and the broker
 * relays alike. All other frames (connect, unsubscribe, heartbeat, disconnect...) pass. A rejected
 * frame is dropped silently, like one over the rate limit.
 */
class ClientDestinationInterceptor implements ChannelInterceptor {

    private static final String ALLOWED_PREFIX = WebSocketConfig.APPLICATION_PREFIX + "/";

    /**
     * The topics {@link GameNotifierImpl} broadcasts to. The game id is limited to letters and
     * digits (room codes are letters), which rules out every pattern character.
     */
    private static final Pattern ALLOWED_TOPIC = Pattern.compile("/topic/games/[A-Za-z0-9]+/(lobby|round|laughs)");

    /**
     * Lets the frame through, or drops it ({@code null}) if it is a message that is not addressed
     * to the application, or a subscription to anything but a topic of one game.
     *
     * @param message the inbound STOMP frame
     * @param channel the client inbound channel
     * @return the message, or {@code null} to drop it
     */
    @Override
    public Message<?> preSend(@NonNull Message<?> message, @NonNull MessageChannel channel) {
        SimpMessageType type = SimpMessageHeaderAccessor.getMessageType(message.getHeaders());
        if (type != SimpMessageType.MESSAGE && type != SimpMessageType.SUBSCRIBE) {
            return message;
        }
        String destination = SimpMessageHeaderAccessor.getDestination(message.getHeaders());
        if (destination == null) {
            return null;
        }
        boolean allowed = type == SimpMessageType.MESSAGE
                ? destination.startsWith(ALLOWED_PREFIX)
                : ALLOWED_TOPIC.matcher(destination).matches();
        return allowed ? message : null;
    }
}
