package ch.worldwidewalter.service;

import ch.worldwidewalter.TestHelper;
import ch.worldwidewalter.TimeHelper;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.repository.GameRepository;
import ch.worldwidewalter.websocket.PlayerSessionRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Duration;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

@SpringBootTest
class CleanUpServiceTest {
    @Autowired
    private CleanUpService cleanUpService;
    
    @MockitoBean
    private GameRepository gameRepository;
    
    @Autowired
    private PlayerSessionRegistry sessionRegistry;
    
    @Value("${game.idle-time-before-removal-while-connected}")
    private Duration gameIdleTimeBeforeRemovalWhileConnected;
    
    @Value("${game.idle-time-before-removal}")
    private Duration gameIdleTimeBeforeRemoval;
    
    private final Duration ONE_MINUTE = Duration.ofMinutes(1);
    
    @Test
    void cleanUpInactiveGameAndSkipActiveGame() {
        TimeHelper.enableFixedClocked();
        
        Game inactiveGame = TestHelper.createGame();
        Game activeGame = TestHelper.createGame();
        activeGame.setLastEdit(TimeHelper.getFixedClockInstant().plus(ONE_MINUTE));
        inactiveGame.setLastEdit(TimeHelper.getFixedClockInstant().minus(ONE_MINUTE));
        
        when(gameRepository.findAll()).thenReturn(List.of(activeGame, inactiveGame));
        
        TimeHelper.offsetFixedClockBy(gameIdleTimeBeforeRemoval);
        
        cleanUpService.runGameCleanUp();
        
        verify(gameRepository).delete(inactiveGame);
        verify(gameRepository, never()).delete(activeGame);
    }
    
    @Test
    void keepsAnIdleGameWhileSomebodyIsConnectedButNotForever() {
        TimeHelper.enableFixedClocked();
        Game game = TestHelper.createGame();
        TestHelper.registerPlayer(game);
        Player connected = TestHelper.registerPlayer(game);
        game.setLastEdit(TimeHelper.getFixedClockInstant());
        when(gameRepository.findAll()).thenReturn(List.of(game));
        sessionRegistry.register("session", game.getId(), connected.getId());
        
        TimeHelper.offsetFixedClockBy(gameIdleTimeBeforeRemovalWhileConnected.minus(ONE_MINUTE));
        cleanUpService.runGameCleanUp();
        verify(gameRepository, never()).delete(game);
        
        TimeHelper.offsetFixedClockBy(gameIdleTimeBeforeRemovalWhileConnected);
        cleanUpService.runGameCleanUp();
        verify(gameRepository).delete(game);
        sessionRegistry.remove("session");
    }
    
    @Test
    void removesAnIdleGameWhosePlayersNeverOpenedAConnection() {
        TimeHelper.enableFixedClocked();
        Game game = TestHelper.createGame();
        assertTrue(TestHelper.registerPlayer(game).isConnected());
        game.setLastEdit(TimeHelper.getFixedClockInstant());
        when(gameRepository.findAll()).thenReturn(List.of(game));
        
        TimeHelper.offsetFixedClockBy(gameIdleTimeBeforeRemoval);
        cleanUpService.runGameCleanUp();
        
        verify(gameRepository).delete(game);
    }
}