package ch.worldwidewalter.service;

import ch.worldwidewalter.model.Deck;
import ch.worldwidewalter.model.Language;
import ch.worldwidewalter.model.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import static ch.worldwidewalter.TimeHelper.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Joining a game up to its maximum number of players, against the real in-memory repository.
 */
@SpringBootTest(properties = "game.maximum-players=5")
class GameCapacityIntegrationTest {
    private static final int MAXIMUM_PLAYERS = 5;
    
    @Autowired
    private GameService gameService;
    
    @AfterEach
    void tearDown() {
        disableFixedClocked();
    }
    
    @Test
    void joiningWorksUpToTheMaximumAndIsRefusedBeyondIt() {
        String gameId = gameService.createGame("Host", Language.EN, Deck.STANDARD, null).getId();
        // The host already holds the first seat.
        IntStream.range(1, MAXIMUM_PLAYERS).forEach(i -> gameService.enterGame(gameId, "p" + i));
        assertEquals(MAXIMUM_PLAYERS, countPlayers(gameId));
        
        assertThrows(GameError.FullCapacityException.class, () -> gameService.enterGame(gameId, "late"));
        assertEquals(MAXIMUM_PLAYERS, countPlayers(gameId));
    }
    
    @Test
    void absentPlayerKeepsTheSeatAndCanRejoinAFullGame() {
        enableFixedClocked();
        String gameId = gameService.createGame("Host", Language.EN, Deck.STANDARD, null).getId();
        Player player = gameService.enterGame(gameId, "p1");
        IntStream.range(2, MAXIMUM_PLAYERS).forEach(i -> gameService.enterGame(gameId, "p" + i));
        
        gameService.disconnectPlayer(gameId, player.getId());
        offsetFixedClockBy(Duration.ofMinutes(1));
        
        assertThrows(GameError.FullCapacityException.class, () -> gameService.enterGame(gameId, "late"));
        assertEquals(player.getId(), gameService.rejoinGame(gameId, player.getId()).getId());
        assertTrue(gameService.getGame(gameId).isPlayerConnected(player.getId()));
        assertEquals(MAXIMUM_PLAYERS, countPlayers(gameId));
    }
    
    @Test
    void leavingFreesASeat() {
        String gameId = gameService.createGame("Host", Language.EN, Deck.STANDARD, null).getId();
        Player player = gameService.enterGame(gameId, "p1");
        IntStream.range(2, MAXIMUM_PLAYERS).forEach(i -> gameService.enterGame(gameId, "p" + i));
        
        gameService.leaveGame(gameId, player.getId());
        
        assertDoesNotThrow(() -> gameService.enterGame(gameId, "late"));
        assertEquals(MAXIMUM_PLAYERS, countPlayers(gameId));
    }
    
    @Test
    void concurrentJoinsCannotExceedTheMaximum() throws InterruptedException {
        String gameId = gameService.createGame("Host", Language.EN, Deck.STANDARD, null).getId();
        int attempts = 40;
        var joins = IntStream.range(0, attempts)
                .mapToObj(i -> (Callable<Player>) () -> gameService.enterGame(gameId, "p" + i))
                .toList();
        
        int refused = 0;
        try (var executor = Executors.newFixedThreadPool(attempts)) {
            for (var join : executor.invokeAll(joins)) {
                try {
                    join.get();
                } catch (ExecutionException e) {
                    assertInstanceOf(GameError.FullCapacityException.class, e.getCause());
                    refused++;
                }
            }
        }
        
        assertEquals(MAXIMUM_PLAYERS, countPlayers(gameId));
        assertEquals(attempts - (MAXIMUM_PLAYERS - 1), refused);
    }
    
    private long countPlayers(String gameId) {
        return gameService.getGame(gameId).getAllPlayers().count();
    }
}
