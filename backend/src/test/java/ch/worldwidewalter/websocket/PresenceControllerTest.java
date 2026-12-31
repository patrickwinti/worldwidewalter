package ch.worldwidewalter.websocket;

import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.service.GameService;
import ch.worldwidewalter.service.PlayerAuthenticationService;
import ch.worldwidewalter.websocket.PlayerSessionRegistry.PlayerKey;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class PresenceControllerTest {

    private final PlayerSessionRegistry registry = mock(PlayerSessionRegistry.class);
    private final GameService gameService = mock(GameService.class);
    private final SessionPresenceHandler presenceHandler = mock(SessionPresenceHandler.class);
    private final PlayerAuthenticationService authenticationService = mock(PlayerAuthenticationService.class);
    private final PresenceController controller =
            new PresenceController(registry, gameService, presenceHandler, authenticationService);

    @BeforeEach
    void setUp() {
        when(authenticationService.findPlayer(any(), any())).thenReturn(Optional.empty());
        when(authenticationService.findPlayer("WXYZ", "secret-1"))
                .thenReturn(Optional.of(new Player("player-1", "secret-1", "Anna")));
    }

    @Test
    void registerPresenceRegistersSessionAndMarksPlayerConnected() {
        when(registry.register("session-1", "WXYZ", "player-1")).thenReturn(Optional.empty());

        controller.registerPresence("session-1", "WXYZ", "secret-1");

        // keyed on the resolved public id, never on the token
        verify(registry).register("session-1", "WXYZ", "player-1");
        verify(gameService).connectPlayer("WXYZ", "player-1");
        verify(presenceHandler, never()).lastSessionClosed(any());
    }

    @Test
    void registerPresenceDisconnectsPreviousOwnerWhenMovingTheirLastSession() {
        PlayerKey previous = new PlayerKey("ABCD", "player-2");
        when(registry.register("session-1", "WXYZ", "player-1")).thenReturn(Optional.of(previous));

        controller.registerPresence("session-1", "WXYZ", "secret-1");

        verify(presenceHandler).lastSessionClosed(previous);
        verify(gameService).connectPlayer("WXYZ", "player-1");
    }

    @Test
    void registerPresenceIgnoresUnknownToken() {
        // e.g. somebody presenting another player's public id instead of a token
        controller.registerPresence("session-1", "WXYZ", "player-1");

        verifyNoInteractions(registry, gameService, presenceHandler);
    }

    @Test
    void registerPresenceIgnoresMissingGameId() {
        controller.registerPresence("session-1", null, "secret-1");

        verifyNoInteractions(authenticationService, registry, gameService, presenceHandler);
    }

    @Test
    void registerPresenceIgnoresMissingToken() {
        controller.registerPresence("session-1", "WXYZ", null);

        verifyNoInteractions(registry, gameService, presenceHandler);
    }
}
