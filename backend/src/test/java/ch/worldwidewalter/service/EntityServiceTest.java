package ch.worldwidewalter.service;

import ch.worldwidewalter.model.Round;
import ch.worldwidewalter.repository.GameRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.List;
import java.util.Optional;

import static ch.worldwidewalter.TestHelper.createGame;
import static ch.worldwidewalter.TestHelper.createRound;
import static ch.worldwidewalter.TestHelper.registerPlayer;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@SpringBootTest
class EntityServiceTest {
    
    @MockitoBean
    private GameRepository gameRepository;
    @Autowired
    private EntityService entityService;
    
    @Test
    void findPlayerByTokenInGame() {
        var game = createGame("WXYZ");
        var anna = registerPlayer(game);
        when(gameRepository.findById("WXYZ")).thenReturn(Optional.of(game));

        assertEquals(anna, entityService.findPlayerByToken("wxyz", anna.getToken()).orElseThrow());
        assertTrue(entityService.findPlayerByToken("WXYZ", anna.getId()).isEmpty());
        assertThrows(GameError.NotFoundException.class, () -> entityService.findPlayerByToken("NONE", anna.getToken()));
    }

    @Test
    void findPlayerByTokenInGameOfRound() {
        var round = createRound();
        var game = createGame();
        game.addRound(round);
        var anna = registerPlayer(game);
        var other = createGame();
        var outsider = registerPlayer(other);
        when(gameRepository.findAll()).thenReturn(List.of(other, game));

        assertEquals(anna, entityService.findPlayerByTokenInGameOfRound(round.getId(), anna.getToken()).orElseThrow());
        assertTrue(entityService.findPlayerByTokenInGameOfRound(round.getId(), outsider.getToken()).isEmpty());
        assertThrows(RoundError.NotFoundException.class,
                () -> entityService.findPlayerByTokenInGameOfRound("no-round", anna.getToken()));
    }

    @Test
    void findRoundIfExits() {
        var roundToBeFound = createRound();
        var game1 = createGame();
        game1.addRound(createRound());
        var game2 = createGame();
        var game3 = createGame();
        game3.addRound(createRound());
        game3.addRound(createRound());
        game3.addRound(roundToBeFound);
        game3.addRound(createRound());
        when(gameRepository.findAll()).thenReturn(List.of(game1, game2, game3));
        
        final Round gameForRound = entityService.getRound(roundToBeFound.getId());
        assertNotNull(gameForRound);
        assertSame(roundToBeFound, gameForRound);
    }
    
    @Test
    void findRoundIfItDoesNotExits() {
        var game1 = createGame();
        game1.addRound(createRound());
        var game2 = createGame();
        var game3 = createGame();
        game3.addRound(createRound());
        when(gameRepository.findAll()).thenReturn(List.of(game1, game2, game3));
        
        final String roundToBeFound = "round does not exist";
        assertThrows(RoundError.NotFoundException.class, () -> entityService.getRound(roundToBeFound));
    }
    
    @Test
    void findGameByRound() {
        var game1 = createGame();
        Round roundToBeFound = createRound();
        game1.addRound(createRound());
        game1.addRound(roundToBeFound);
        game1.addRound(createRound());
        var game2 = createGame();
        game2.addRound(createRound());
        when(gameRepository.findAll()).thenReturn(List.of(game1, game2));
        
        assertEquals(game1, entityService.getGameForRound(roundToBeFound.getId()));
    }
    
    @Test
    void findGameByRound_doesNotExist() {
        var game1 = createGame();
        game1.addRound(createRound());
        var game2 = createGame();
        game2.addRound(createRound());
        when(gameRepository.findAll()).thenReturn(List.of(game1, game2));
        
        final String roundToBeFound = "round does not exist";
        assertThrows(RoundError.NotFoundException.class, () -> entityService.getGameForRound(roundToBeFound));
    }
    
    @Test
    void saveGame_refusedOnceTheMaximumOfOpenGamesIsReached() {
        var game = createGame();
        when(gameRepository.count()).thenReturn(3L);
        assertThrows(GameError.TooManyOpenGamesException.class, () -> entityService.saveNewGame(game, 3));
        verify(gameRepository, never()).save(any());
    }

    @Test
    void saveGame_acceptedBelowTheMaximumOfOpenGames() {
        var game = createGame();
        when(gameRepository.count()).thenReturn(2L);
        entityService.saveNewGame(game, 3);
        verify(gameRepository).save(game);
    }

    @Test
    void saveGame_ExistsAlready() {
        var game = createGame();
        when(gameRepository.existsById(game.getId())).thenReturn(true);
        assertThrows(GameError.ExistAlready.class, () -> entityService.saveNewGame(game, Integer.MAX_VALUE));
    }
}