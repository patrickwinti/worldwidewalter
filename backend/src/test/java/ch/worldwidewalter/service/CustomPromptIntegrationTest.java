package ch.worldwidewalter.service;

import ch.worldwidewalter.GameProperties;
import ch.worldwidewalter.model.CustomPrompt;
import ch.worldwidewalter.model.Deck;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Language;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.model.Round;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Prompts of the players through the real HTTP stack and the real services; only the broadcasts are
 * mocked. The limit per game is lowered, because a full table does not reach the real one.
 */
@SpringBootTest(properties = "game.custom-prompts.maximum-per-game=6")
@ActiveProfiles("test")
@AutoConfigureMockMvc
@WebAppConfiguration
class CustomPromptIntegrationTest {
    private static final String TOKEN_HEADER = "X-PLAYER-TOKEN";
    private static final int MAX_LENGTH = 200;

    @Autowired
    private MockMvc mvc;
    @Autowired
    private GameService gameService;
    @Autowired
    private CustomPromptService customPromptService;
    @Autowired
    private GameProperties gameProperties;
    @MockitoBean
    private GameNotifier gameNotifier;
    private final JsonMapper json = new JsonMapper();

    private String gameId;
    private Player host;
    private Player guest;

    @BeforeEach
    void setUp() {
        Game game = gameService.createGame("Host", Language.EN, Deck.STANDARD, null);
        gameId = game.getId();
        host = game.getHost().orElseThrow();
        guest = gameService.enterGame(gameId, "Guest");
        clearInvocations(gameNotifier);
    }

    @Test
    void anyPlayerCanAddPrompts_andOnlySeesTheirOwn() throws Exception {
        add(host, "My host loves walter.").andExpect(status().isOk())
                .andExpect(jsonPath("$.text").value("My host loves WALTER."));
        add(guest, "The guest prefers Walter").andExpect(status().isOk());

        list(host).andExpect(status().isOk())
                .andExpect(jsonPath("$.prompts", hasSize(1)))
                .andExpect(jsonPath("$.maximumPerPlayer").value(gameProperties.getMaximumCustomPromptsPerPlayer()))
                .andExpect(jsonPath("$.maximumPerGame").value(gameProperties.getMaximumCustomPromptsPerGame()))
                .andExpect(jsonPath("$.maximumGaps").value(gameProperties.getMaximumCustomPromptGaps()))
                .andExpect(content().string(not(containsString("guest"))));
        mvc.perform(get("/api/games/{gameId}/lobby", gameId))
                .andExpect(jsonPath("$.customPrompts").value(2))
                .andExpect(content().string(not(containsString("prefers"))));
    }

    @Test
    void theLobbyLearnsOfEveryChange() {
        CustomPrompt prompt = customPromptService.addPrompt(gameId, guest.getId(), "I like WALTER");
        verify(gameNotifier).notifyLobbyChanged(any());
        clearInvocations(gameNotifier);

        customPromptService.removePrompt(gameId, guest.getId(), prompt.id());
        verify(gameNotifier).notifyLobbyChanged(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "No placeholder", "My Skywalter", "Walter", "Walter? Walter!",
            "Walter walter Walter walter are too many"})
    void rejectsWhatCannotBePlayed(String text) throws Exception {
        add(guest, text).andExpect(status().isBadRequest());

        assertTrue(gameService.getGame(gameId).getCustomPrompts().isEmpty());
        verify(gameNotifier, never()).notifyLobbyChanged(any());
    }

    @Test
    void rejectsOverlongAndMissingText() throws Exception {
        String longest = "WALTER " + "x".repeat(MAX_LENGTH - 7);
        add(guest, longest + "x").andExpect(status().isBadRequest());
        add(guest, "WALTER " + "x".repeat(100_000)).andExpect(status().isBadRequest());
        mvc.perform(post("/api/games/{gameId}/prompts", gameId).header(TOKEN_HEADER, guest.getToken())
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isBadRequest());
        add(guest, longest).andExpect(status().isOk());
    }

    @Test
    void rejectsTheSamePromptTwice_evenFromSomebodyElse() throws Exception {
        add(host, "My cat eats Walter.").andExpect(status().isOk());

        add(host, "My cat eats Walter.").andExpect(status().isUnprocessableContent());
        add(guest, "  my cat eats WALTER!").andExpect(status().isUnprocessableContent());
        add(guest, "My dog eats Walter.").andExpect(status().isOk());
    }

    @Test
    void limitsThePromptsPerPlayer() throws Exception {
        String last = "";
        for (int i = 0; i < gameProperties.getMaximumCustomPromptsPerPlayer(); i++) {
            last = "WALTER number " + i;
            add(guest, last).andExpect(status().isOk());
        }

        add(guest, "WALTER is one too many").andExpect(status().isConflict());
        add(guest, last).andExpect(status().isUnprocessableContent());
        add(host, "WALTER by somebody else").andExpect(status().isOk());

        CustomPrompt first = customPromptService.getPrompts(gameId, guest.getId()).getFirst();
        remove(guest, first.id()).andExpect(status().isNoContent());
        add(guest, "WALTER fits again").andExpect(status().isOk());
    }

    @Test
    void limitsThePromptsPerGame() {
        int perPlayer = gameProperties.getMaximumCustomPromptsPerPlayer();
        int perGame = gameProperties.getMaximumCustomPromptsPerGame();
        List<Player> authors = new ArrayList<>(List.of(host, guest));
        while (authors.size() * perPlayer <= perGame) {
            authors.add(gameService.enterGame(gameId, "Player " + authors.size()));
        }
        for (int i = 0; i < perGame; i++) {
            customPromptService.addPrompt(gameId, authors.get(i / perPlayer).getId(), "WALTER number " + i);
        }

        assertThrows(CustomPromptError.LimitReachedException.class,
                () -> customPromptService.addPrompt(gameId, authors.getLast().getId(), "WALTER is one too many"));
        assertEquals(perGame, gameService.getGame(gameId).getCustomPrompts().size());
    }

    @Test
    void onlyTheOwnTokenCounts() throws Exception {
        add(guest, "I like Walter").andExpect(status().isOk());
        String promptId = customPromptService.getPrompts(gameId, guest.getId()).getFirst().id();

        // The public id, which everybody knows, is no proof of identity.
        mvc.perform(get("/api/games/{gameId}/prompts", gameId).header(TOKEN_HEADER, guest.getId()))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/games/{gameId}/prompts", gameId).header(TOKEN_HEADER, "made-up")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"text\":\"I am Walter\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/games/{gameId}/prompts/{promptId}", gameId, promptId).header(TOKEN_HEADER, "made-up"))
                .andExpect(status().isForbidden());
        remove(host, promptId).andExpect(status().isNotFound());
        assertEquals(1, gameService.getGame(gameId).getCustomPrompts().size());
    }

    @Test
    void unknownGame() throws Exception {
        mvc.perform(get("/api/games/{gameId}/prompts", "0000").header(TOKEN_HEADER, guest.getToken()))
                .andExpect(status().isNotFound());
    }

    @Test
    void anOwnPromptOpensTheGame_andCanOnlyBeChangedInTheLobby() throws Exception {
        add(host, "The host fears Walter").andExpect(status().isOk());
        add(guest, "The guest fears Walter").andExpect(status().isOk());
        String promptId = customPromptService.getPrompts(gameId, guest.getId()).getFirst().id();
        gameService.enterGame(gameId, "Third");
        gameService.startGame(gameId, host.getId());

        add(guest, "Too late for Walter").andExpect(status().isConflict());
        remove(guest, promptId).andExpect(status().isConflict());

        gameService.enterRound(gameId, host.getId());
        Round round = gameService.getGame(gameId).getCurrentRound();
        assertTrue(round.getPrompt().getStatement().endsWith("fears <<walter>>"), round.getPrompt().getStatement());
        assertEquals(1, gameService.getGame(gameId).getCustomPrompts().size());

        // Back in the lobby only the prompt that has not been played is left.
        gameService.restartGame(gameId, host.getId());
        assertEquals(1, customPromptService.getPrompts(gameId, host.getId()).size()
                + customPromptService.getPrompts(gameId, guest.getId()).size());
        add(guest, "Another round for Walter").andExpect(status().isOk());
    }

    @Test
    void aPlayerWhoLeavesTakesTheirPromptsAlong() throws Exception {
        add(guest, "I like Walter").andExpect(status().isOk());

        gameService.leaveGame(gameId, guest.getId());

        assertTrue(gameService.getGame(gameId).getCustomPrompts().isEmpty());
        assertThrows(PlayerError.NotFoundException.class,
                () -> customPromptService.addPrompt(gameId, guest.getId(), "WALTER is still here"));
    }

    @Test
    void markupIsKeptAsPlainText() throws Exception {
        String markup = "<img src=x onerror=alert(1)> & WALTER";

        add(guest, markup).andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.text").value(markup));
    }

    private ResultActions add(Player player, String text) throws Exception {
        return mvc.perform(post("/api/games/{gameId}/prompts", gameId)
                .header(TOKEN_HEADER, player.getToken())
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("text", text))));
    }

    private ResultActions list(Player player) throws Exception {
        return mvc.perform(get("/api/games/{gameId}/prompts", gameId).header(TOKEN_HEADER, player.getToken()));
    }

    private ResultActions remove(Player player, String promptId) throws Exception {
        return mvc.perform(delete("/api/games/{gameId}/prompts/{promptId}", gameId, promptId)
                .header(TOKEN_HEADER, player.getToken()));
    }
}
