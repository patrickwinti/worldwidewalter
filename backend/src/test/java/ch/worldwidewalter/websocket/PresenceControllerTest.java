package ch.worldwidewalter.websocket;

import ch.worldwidewalter.service.GameService;
import ch.worldwidewalter.websocket.PlayerSessionRegistry.PlayerKey;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PresenceControllerTest {

    private final PlayerSessionRegistry registry = mock(PlayerSessionRegistry.class);
    private final GameService gameService = mock(GameService.class);
    private final SessionPresenceHandler presenceHandler = mock(SessionPresenceHandler.class);
    private final PresenceController controller = new PresenceController(registry, gameService, presenceHandler);

    @Test
    void registerPresenceRegistersSessionAndMarksPlayerConnected() {
        when(registry.register("session-1", "WXYZ", "player-1")).thenReturn(Optional.empty());

        controller.registerPresence("session-1", "WXYZ", "player-1");

        verify(registry).register("session-1", "WXYZ", "player-1");
        verify(gameService).connectPlayer("WXYZ", "player-1");
        verify(presenceHandler, never()).lastSessionClosed(any());
    }

    @Test
    void registerPresenceDisconnectsPreviousOwnerWhenMovingTheirLastSession() {
        PlayerKey previous = new PlayerKey("ABCD", "player-2");
        when(registry.register("session-1", "WXYZ", "player-1")).thenReturn(Optional.of(previous));

        controller.registerPresence("session-1", "WXYZ", "player-1");

        verify(presenceHandler).lastSessionClosed(previous);
        verify(gameService).connectPlayer("WXYZ", "player-1");
    }
}
