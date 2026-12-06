package ch.worldwidewalter.websocket;

import ch.worldwidewalter.service.GameService;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.messaging.SessionDisconnectEvent;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class WebSocketEventListenerTest {

    private final PlayerSessionRegistry registry = new PlayerSessionRegistry();
    private final GameService gameService = mock(GameService.class);
    private final WebSocketEventListener listener =
            new WebSocketEventListener(registry, new SessionPresenceHandler(registry, gameService));

    @Test
    void closingOldSessionKeepsPlayerWithAnotherLiveSessionConnected() {
        registry.register("old", "WXYZ", "player-1");
        registry.register("new", "WXYZ", "player-1");

        listener.handleDisconnect(disconnectOf("old"));

        verify(gameService, never()).disconnectPlayer("WXYZ", "player-1");
    }

    @Test
    void closingLastSessionDisconnectsPlayer() {
        registry.register("old", "WXYZ", "player-1");
        registry.register("new", "WXYZ", "player-1");

        listener.handleDisconnect(disconnectOf("old"));
        listener.handleDisconnect(disconnectOf("new"));

        verify(gameService).disconnectPlayer("WXYZ", "player-1");
        verify(gameService, never()).connectPlayer("WXYZ", "player-1");
    }

    @Test
    void closingUnknownSessionDoesNothing() {
        listener.handleDisconnect(disconnectOf("unknown"));

        verifyNoInteractions(gameService);
    }

    @Test
    void closingSessionThatWasMovedToAnotherGameDisconnectsOnlyTheNewOwner() {
        registry.register("s1", "WXYZ", "player-1");
        registry.register("s1", "ABCD", "player-2");

        listener.handleDisconnect(disconnectOf("s1"));

        verify(gameService).disconnectPlayer("ABCD", "player-2");
        verify(gameService, never()).disconnectPlayer("WXYZ", "player-1");
    }

    private static SessionDisconnectEvent disconnectOf(String sessionId) {
        SessionDisconnectEvent event = mock(SessionDisconnectEvent.class);
        when(event.getSessionId()).thenReturn(sessionId);
        return event;
    }
}
