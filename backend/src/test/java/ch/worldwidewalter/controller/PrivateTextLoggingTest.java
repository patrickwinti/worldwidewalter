package ch.worldwidewalter.controller;

import ch.worldwidewalter.model.Deck;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Language;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.model.Round;
import ch.worldwidewalter.service.CustomPromptService;
import ch.worldwidewalter.service.GameService;
import ch.worldwidewalter.service.RoundService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** What players write is private: the log may say which round was asked for, but not what is in it. */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class PrivateTextLoggingTest {
    private static final String PRIVATE_PROMPT = "Private sentence";
    private static final String PRIVATE_ANSWER = "Private answer";
    private static final String PRIVATE_NAME = "Private name";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private GameController gameController;
    @Autowired
    private RoundController roundController;
    @Autowired
    private GameService gameService;
    @Autowired
    private RoundService roundService;
    @Autowired
    private CustomPromptService customPromptService;

    @Test
    void neitherPromptsNorAnswersAreLogged(CapturedOutput output) {
        Game game = gameService.createGame("Anna", Language.EN, Deck.STANDARD, 2);
        Player host = game.getHost().orElseThrow();
        List<Player> players = Stream.concat(Stream.of(host),
                Stream.of("Ben", "Cleo").map(name -> gameService.enterGame(game.getId(), name))).toList();
        customPromptService.addPrompt(game.getId(), host.getId(), PRIVATE_PROMPT + " about WALTER");
        gameService.startGame(game.getId(), host.getId());
        players.forEach(player -> gameService.enterRound(game.getId(), player.getId()));

        gameController.getRound(game.getId(), host.getToken());
        Round round = game.getCurrentRound();
        assertTrue(round.getPrompt().getStatement().startsWith(PRIVATE_PROMPT));
        players.forEach(player -> roundService.submitProposition(round.getId(), player.getId(),
                List.of(PRIVATE_ANSWER + " of " + player.getName())));
        roundController.getAllPropositionForRound(round.getId(), host.getToken());

        assertTrue(output.getAll().contains("get current round " + round.getId()));
        assertTrue(output.getAll().contains("round selections returned " + round.getId()));
        for (String text : List.of(output.getAll(), round.toString(), game.toString())) {
            assertFalse(text.contains(PRIVATE_PROMPT));
            assertFalse(text.contains(PRIVATE_ANSWER));
        }
    }

    @Test
    void rejectedInputIsNotLogged(CapturedOutput output) throws Exception {
        Game game = gameService.createGame("Anna", Language.EN, Deck.STANDARD, 2);
        String token = game.getHost().orElseThrow().getToken();
        String tooLong = "x".repeat(200);

        reject("/api/games/" + game.getId() + "/prompts", token,
                "{\"text\":\"" + PRIVATE_PROMPT + " about WALTER " + tooLong + "\"}");
        reject("/api/rounds/any/propositions", token, "{\"gaps\":[\"" + PRIVATE_ANSWER + tooLong + "\"]}");
        reject("/api/games/" + game.getId() + "/players", token, "{\"playerName\":\"" + PRIVATE_NAME + tooLong + "\"}");

        for (String text : List.of(PRIVATE_PROMPT, PRIVATE_ANSWER, PRIVATE_NAME)) {
            assertFalse(output.getAll().contains(text), text);
        }
    }

    private void reject(String path, String token, String body) throws Exception {
        mvc.perform(post(path).header("X-PLAYER-TOKEN", token).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
    }
}
