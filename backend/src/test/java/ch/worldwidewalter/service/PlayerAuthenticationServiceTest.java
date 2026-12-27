package ch.worldwidewalter.service;

import ch.worldwidewalter.model.Player;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class PlayerAuthenticationServiceTest {
    private static final String GAME_ID = "WXYZ";
    private static final String ROUND_ID = "round-1";

    private final EntityService entityService = mock(EntityService.class);
    private final PlayerAuthenticationService service = new PlayerAuthenticationServiceImpl(entityService);
    private final Player anna = new Player("anna-id", "anna-token", "Anna");

    @Test
    void authenticateReturnsTheTokensOwner() {
        when(entityService.findPlayerByToken(GAME_ID, "anna-token")).thenReturn(Optional.of(anna));

        assertSame(anna, service.authenticate(GAME_ID, "anna-token"));
    }

    @Test
    void authenticateRefusesAnUnknownToken() {
        when(entityService.findPlayerByToken(any(), any())).thenReturn(Optional.empty());

        assertThrows(PlayerError.InvalidTokenException.class, () -> service.authenticate(GAME_ID, "anna-id"));
    }

    @Test
    void authenticatePassesOnAMissingGame() {
        when(entityService.findPlayerByToken(any(), any())).thenThrow(new GameError.NotFoundException(GAME_ID));

        assertThrows(GameError.NotFoundException.class, () -> service.authenticate(GAME_ID, "anna-token"));
    }

    @Test
    void authenticateAsAcceptsTheNamedPlayerOnly() {
        when(entityService.findPlayerByToken(GAME_ID, "anna-token")).thenReturn(Optional.of(anna));

        assertSame(anna, service.authenticateAs(GAME_ID, "anna-id", "anna-token"));
        // Anna's valid token does not let her act on somebody else's seat.
        assertThrows(PlayerError.InvalidTokenException.class,
                () -> service.authenticateAs(GAME_ID, "bert-id", "anna-token"));
    }

    @Test
    void authenticateForRoundLooksInTheRoundsGame() {
        when(entityService.findPlayerByTokenInGameOfRound(ROUND_ID, "anna-token")).thenReturn(Optional.of(anna));
        when(entityService.findPlayerByTokenInGameOfRound(ROUND_ID, "anna-id")).thenReturn(Optional.empty());

        assertSame(anna, service.authenticateForRound(ROUND_ID, "anna-token"));
        assertThrows(PlayerError.InvalidTokenException.class, () -> service.authenticateForRound(ROUND_ID, "anna-id"));
    }

    @Test
    void findPlayerIsBestEffort() {
        when(entityService.findPlayerByToken(GAME_ID, "anna-token")).thenReturn(Optional.of(anna));
        when(entityService.findPlayerByToken("GONE", "anna-token")).thenThrow(new GameError.NotFoundException("GONE"));

        assertEquals(Optional.of(anna), service.findPlayer(GAME_ID, "anna-token"));
        assertEquals(Optional.empty(), service.findPlayer("GONE", "anna-token"));
    }
}
