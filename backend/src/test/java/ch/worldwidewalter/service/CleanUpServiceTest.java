package ch.worldwidewalter.service;

import ch.worldwidewalter.TestHelper;
import ch.worldwidewalter.TimeHelper;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.repository.GameRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Duration;
import java.util.List;

import static org.mockito.Mockito.*;

@SpringBootTest
class CleanUpServiceTest {
    @Autowired
    private CleanUpService cleanUpService;
    
    @MockitoBean
    private GameRepository gameRepository;
    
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
}