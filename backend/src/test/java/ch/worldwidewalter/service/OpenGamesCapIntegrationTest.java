package ch.worldwidewalter.service;

import ch.worldwidewalter.model.Deck;
import ch.worldwidewalter.model.Language;
import ch.worldwidewalter.repository.GameRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.time.Duration;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import static ch.worldwidewalter.TimeHelper.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The global cap on open games ({@code game.maximum-open-games}) against the real in-memory
 * repository: creation is refused with 503 once it is reached, and possible again once idle
 * games have been cleaned up.
 */
@SpringBootTest(properties = "game.maximum-open-games=4")
@ActiveProfiles("test")
@AutoConfigureMockMvc
class OpenGamesCapIntegrationTest {
    private static final int MAXIMUM_OPEN_GAMES = 4;

    @Autowired
    private MockMvc mvc;
    @Autowired
    private GameService gameService;
    @Autowired
    private GameRepository repository;
    @Autowired
    private CleanUpService cleanUpService;

    @BeforeEach
    void setUp() {
        repository.deleteAll();
        enableFixedClocked();
    }

    @AfterEach
    void tearDown() {
        disableFixedClocked();
        repository.deleteAll();
    }

    private ResultActions createGame() throws Exception {
        return mvc.perform(post("/api/games").contentType(MediaType.APPLICATION_JSON)
                .content("{\"playerName\":\"Host\",\"language\":\"en\"}"));
    }

    @Test
    void creationIsRefusedWhenFullAndPossibleAgainAfterCleanUp() throws Exception {
        for (int i = 0; i < MAXIMUM_OPEN_GAMES; i++) {
            createGame().andExpect(status().isOk());
        }
        createGame()
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "60"));
        assertEquals(MAXIMUM_OPEN_GAMES, repository.count());

        offsetFixedClockBy(Duration.ofHours(1));
        cleanUpService.runGameCleanUp();

        createGame().andExpect(status().isOk());
    }

    @Test
    void concurrentCreationsCannotExceedTheCap() throws InterruptedException {
        int attempts = 20;
        var creations = IntStream.range(0, attempts)
                .mapToObj(i -> (Callable<String>) () -> gameService.createGame("Host" + i, Language.EN, Deck.STANDARD, null).getId())
                .toList();
        int created = 0;
        int refused = 0;
        try (var executor = Executors.newFixedThreadPool(8)) {
            for (Future<String> result : executor.invokeAll(creations)) {
                try {
                    result.get();
                    created++;
                } catch (ExecutionException e) {
                    assertInstanceOf(GameError.TooManyOpenGamesException.class, e.getCause());
                    refused++;
                }
            }
        }
        assertEquals(MAXIMUM_OPEN_GAMES, created);
        assertEquals(attempts - MAXIMUM_OPEN_GAMES, refused);
        assertEquals(MAXIMUM_OPEN_GAMES, repository.count());
    }
}
