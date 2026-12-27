package ch.worldwidewalter.websocket;

import ch.worldwidewalter.service.GameService;
import ch.worldwidewalter.websocket.PlayerSessionRegistry.PlayerKey;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SessionPresenceHandlerTest {

    private static final PlayerKey PLAYER = new PlayerKey("WXYZ", "player-1");

    private final PlayerSessionRegistry registry = mock(PlayerSessionRegistry.class);
    private final GameService gameService = mock(GameService.class);
    private final SessionPresenceHandler handler = new SessionPresenceHandler(registry, gameService);

    @Test
    void lastSessionClosedMarksPlayerDisconnected() {
        when(registry.hasSession("WXYZ", "player-1")).thenReturn(false);

        handler.lastSessionClosed(PLAYER);

        verify(gameService).disconnectPlayer("WXYZ", "player-1");
        verify(gameService, never()).connectPlayer("WXYZ", "player-1");
    }

    @Test
    void lastSessionClosedReconnectsPlayerWhenANewSessionRegisteredMeanwhile() {
        when(registry.hasSession("WXYZ", "player-1")).thenReturn(true);

        handler.lastSessionClosed(PLAYER);

        InOrder order = inOrder(gameService);
        order.verify(gameService).disconnectPlayer("WXYZ", "player-1");
        order.verify(gameService).connectPlayer("WXYZ", "player-1");
    }
}
