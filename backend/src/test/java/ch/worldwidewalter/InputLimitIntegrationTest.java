package ch.worldwidewalter;

import ch.worldwidewalter.model.Deck;
import ch.worldwidewalter.model.Language;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.model.Round;
import ch.worldwidewalter.service.GameService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sends over-long, blank and mis-shaped input through the real HTTP stack and the real services,
 * without mocks: the limits come from {@code api/} (Bean Validation on the generated DTOs) and
 * from {@code RoundService} (gap count against the prompt), and must end in a 400 before
 * anything reaches the game state other players see.
 */
@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@WebAppConfiguration
class InputLimitIntegrationTest {
    private static final String HEADER_PLAYER = "X-PLAYER-TOKEN";
    private static final int LIMIT = 42;
    private static final int NAME_LIMIT = 20;

    @Autowired
    private MockMvc mvc;
    @Autowired
    private GameService gameService;
    private final JsonMapper json = new JsonMapper();

    @Test
    void createGame_rejectsOverlongAndBlankNames() throws Exception {
        createGame("x".repeat(NAME_LIMIT + 1)).andExpect(status().isBadRequest());
        createGame("x".repeat(100_000)).andExpect(status().isBadRequest());
        createGame("   ").andExpect(status().isBadRequest());
        createGame("\u200B").andExpect(status().isBadRequest());
        createGame("\u00A0").andExpect(status().isBadRequest());
        createGame("x".repeat(NAME_LIMIT)).andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{'playerName':'Ann','language':'de','numberOfRounds':1.5}",
            "{'playerName':'Ann','language':'de','numberOfRounds':'5'}",
            "{'playerName':'Ann','language':'de','numberOfRounds':true}",
            "{'playerName':'Ann','language':'de','dirtyDeck':'true'}",
            "{'playerName':'Ann','language':'de','dirtyDeck':1}",
            "{'playerName':7,'language':'de'}",
            "{'playerName':true,'language':'de'}"})
    void createGame_rejectsValuesOfAnotherType(String body) throws Exception {
        createGameFrom(body).andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{'playerName':'Ann','language':'de'}",
            "{'playerName':'7','language':'de','deck':'mixed','numberOfRounds':5}",
            "{'playerName':'Ann','language':'de','dirtyDeck':true,'numberOfRounds':null}"})
    void createGame_acceptsValuesOfTheRightType(String body) throws Exception {
        createGameFrom(body).andExpect(status().isOk());
    }

    @Test
    void joinGame_rejectsOverlongAndBlankNames_andKeepsTheLobbyClean() throws Exception {
        String gameId = gameService.createGame("Host", Language.EN, Deck.STANDARD, null).getId();

        join(gameId, "y".repeat(NAME_LIMIT + 1)).andExpect(status().isBadRequest());
        join(gameId, "").andExpect(status().isBadRequest());
        join(gameId, " \u200B ").andExpect(status().isBadRequest());
        join(gameId, " Maria ").andExpect(status().isOk());
        join(gameId, "maria").andExpect(status().isUnprocessableContent());
        join(gameId, "Maria\u200B").andExpect(status().isUnprocessableContent());
        join(gameId, " HOST").andExpect(status().isUnprocessableContent());

        assertEquals(List.of("Host", "Maria"),
                gameService.getGame(gameId).getAllPlayers().map(p -> p.getName()).sorted().toList());
    }

    @Test
    void submitProposition_rejectsInputThatDoesNotFitThePrompt() throws Exception {
        String gameId = gameService.createGame("Host", Language.EN, Deck.STANDARD, null).getId();
        gameService.getGame(gameId).markStarted(); // bypass the lobby, as GameIntegrationTest does
        gameService.leaveGame(gameId, gameService.getGame(gameId).getHostId()); // or the round waits for them
        List<Player> players = IntStream.range(0, 4)
                .mapToObj(i -> gameService.enterGame(gameId, "p" + i))
                .peek(player -> gameService.enterRound(gameId, player.getId()))
                .toList();
        Round round = Objects.requireNonNull(gameService.getGame(gameId).getCurrentRound());
        int walters = round.getPrompt().getWalters().size();
        // The request authenticates with the player's secret token, not their public id.
        String player = players.stream()
                .filter(p -> !round.isSphinx(p.getId()))
                .map(Player::getToken)
                .findFirst()
                .orElseThrow();

        List<String> tooMany = new ArrayList<>(Collections.nCopies(walters, "a"));
        tooMany.add("smuggled");
        submit(round.getId(), player, tooMany).andExpect(status().isBadRequest());
        submit(round.getId(), player, Collections.nCopies(walters + 50, "a")).andExpect(status().isBadRequest());
        submit(round.getId(), player, Collections.nCopies(walters, "z".repeat(LIMIT + 1)))
                .andExpect(status().isBadRequest());
        submit(round.getId(), player, Collections.nCopies(walters, " ")).andExpect(status().isBadRequest());
        submit(round.getId(), player, List.of()).andExpect(status().isBadRequest());
        for (Object other : List.of(1, 1.5, true)) {
            submit(round.getId(), player, Collections.nCopies(walters, other)).andExpect(status().isBadRequest());
        }
        assertTrue(gameService.getGame(gameId).getCurrentRound().getPropositions().isEmpty(),
                "a rejected proposition must not reach the round");

        submit(round.getId(), player, Collections.nCopies(walters, "z".repeat(LIMIT)))
                .andExpect(status().isNoContent());
        assertEquals(1, gameService.getGame(gameId).getCurrentRound().getPropositions().size());
    }

    private ResultActions createGame(String name) throws Exception {
        return mvc.perform(post("/api/games")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("playerName", name, "language", "de"))));
    }

    /** Takes single quotes for readability. */
    private ResultActions createGameFrom(String body) throws Exception {
        return mvc.perform(post("/api/games")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body.replace('\'', '"')));
    }

    private ResultActions join(String gameId, String name) throws Exception {
        return mvc.perform(post("/api/games/{gameId}/players", gameId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("playerName", name))));
    }

    private ResultActions submit(String roundId, String playerToken, List<?> gaps) throws Exception {
        return mvc.perform(post("/api/rounds/{roundId}/propositions", roundId)
                .header(HEADER_PLAYER, playerToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("gaps", gaps))));
    }
}
