package ch.worldwidewalter.websocket;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

/**
 * Listens for WebSocket disconnect events and marks a player disconnected once their last live
 * session for the game has closed.
 */
@Component
public class WebSocketEventListener {

    private final PlayerSessionRegistry registry;
    private final SessionPresenceHandler presenceHandler;

    WebSocketEventListener(PlayerSessionRegistry registry, SessionPresenceHandler presenceHandler) {
        this.registry = registry;
        this.presenceHandler = presenceHandler;
    }

    /**
     * Forgets the closed session. A player who still has another live session (a second tab, or
     * a new socket that registered before this old one's close event arrived) stays connected.
     *
     * @param event the STOMP session disconnect event
     */
    @EventListener
    public void handleDisconnect(SessionDisconnectEvent event) {
        registry.remove(event.getSessionId()).ifPresent(presenceHandler::lastSessionClosed);
    }
}
