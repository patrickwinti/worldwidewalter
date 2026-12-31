package ch.worldwidewalter.service;

import ch.worldwidewalter.GameProperties;
import ch.worldwidewalter.model.Deck;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Language;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.model.Round;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.temporal.ChronoUnit;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.IntStream;

import static ch.worldwidewalter.TimeHelper.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"game.maximum-players=200", "game.minimum-players=4"})
@ActiveProfiles("test")
@AutoConfigureMockMvc
class GameIntegrationTest {
    private static final String TOKEN_HEADER = "X-PLAYER-TOKEN";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private PlayerAuthenticationService authenticationService;
    
    @Autowired
    private GameService gameService;
    @Autowired
    private RoundService roundService;
    @Autowired
    private GameProperties gameProperties;
    
    @AfterEach
    void tearDown() {
        disableFixedClocked();
    }
    
    @Test
    void enterGame_StartsNewRound() throws InterruptedException {
        var game = gameService.createGame("Host", Language.EN, Deck.STANDARD, null);
        game.markStarted(); // bypass the lobby; these tests exercise round mechanics
        String gameId = game.getId();

        assertNull(gameService.getGame(gameId).getCurrentRound());
        
        int nrOfPlayers = Runtime.getRuntime().availableProcessors() * 2;
        ExecutorService service = Executors.newFixedThreadPool(nrOfPlayers);
        var callables = IntStream.range(0, nrOfPlayers)
                .mapToObj(value -> gameService.enterGame(gameId, "Sara" + value))
                .map(player -> (Callable<Round>) () -> {
                    gameService.enterRound(gameId, player.getId());
                    return gameService.getGame(gameId).getCurrentRound();
                })
                .toList();
        
        var futures = service.invokeAll(callables);
        service.shutdown();
        
        var distinctRounds = futures.stream()
                .map(roundFuture -> {
                    try {
                        return roundFuture.get();
                    } catch (Throwable e) {
                        return null;
                    }
                })
                .filter(Objects::nonNull)
                .distinct()
                .toList();
        assertEquals(1, distinctRounds.size());
        assertNotNull(distinctRounds.get(0));
    }
    
    @Test
    void playersGetDistinctUnguessableTokensThatAreNotTheirPublicIds() {
        var game = gameService.createGame("Host", Language.EN, Deck.STANDARD, null);
        Player host = game.getHost().orElseThrow();
        Player anna = gameService.enterGame(game.getId(), "Anna");

        for (Player player : List.of(host, anna)) {
            // 32 random bytes, URL-safe Base64 without padding
            assertTrue(player.getToken().matches("[A-Za-z0-9_-]{43}"), player.getToken());
            assertNotEquals(player.getId(), player.getToken());
            assertFalse(player.toString().contains(player.getToken()), "toString must not leak the token");
        }
        assertNotEquals(host.getToken(), anna.getToken());
        assertEquals(anna.getId(), authenticationService.authenticate(game.getId(), anna.getToken()).getId());
        assertThrows(PlayerError.InvalidTokenException.class,
                () -> authenticationService.authenticate(game.getId(), anna.getId()));
    }

    /**
     * Everything another player can learn about Anna - the lobby, the round status, the round
     * itself - is not enough to act as her, and none of it contains a token.
     */
    @Test
    void impersonationWithPublicIdsOrForeignTokensIsRefused() throws Exception {
        String created = mvc.perform(post("/api/games").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"playerName\":\"Host\",\"language\":\"en\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String gameId = JsonPath.read(created, "$.gameId");
        String hostId = JsonPath.read(created, "$.host.id");
        String hostToken = JsonPath.read(created, "$.host.token");

        String joined = mvc.perform(post("/api/games/{gameId}/players", gameId).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"playerName\":\"Mallory\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String malloryId = JsonPath.read(joined, "$.id");
        String malloryToken = JsonPath.read(joined, "$.token");

        // The lobby shows the public ids, but no token.
        String lobby = mvc.perform(get("/api/games/{gameId}/lobby", gameId))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertEquals(hostId, JsonPath.read(lobby, "$.hostId"));
        assertFalse(lobby.contains(hostToken));
        assertFalse(lobby.contains(malloryToken));
        assertFalse(lobby.contains("token"));

        // The public id is no proof of identity: acting as the host with it is refused.
        for (String hostOnly : List.of("start", "extend", "end", "restart")) {
            mvc.perform(post("/api/games/{gameId}/" + hostOnly, gameId).header(TOKEN_HEADER, hostId))
                    .andExpect(status().isForbidden());
            mvc.perform(post("/api/games/{gameId}/" + hostOnly, gameId).header(TOKEN_HEADER, malloryToken))
                    .andExpect(status().isForbidden());
        }
        assertFalse(gameService.getGame(gameId).isEnded());

        // Mallory's own token does not let her remove, mark absent or take over the host's seat.
        mvc.perform(delete("/api/games/{gameId}/players/{playerId}", gameId, hostId).header(TOKEN_HEADER, malloryToken))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/games/{gameId}/players/{playerId}", gameId, hostId).header(TOKEN_HEADER, hostId))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/games/{gameId}/players/{playerId}/disconnect", gameId, hostId)
                        .contentType(MediaType.TEXT_PLAIN).content(malloryToken))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/games/{gameId}/players/{playerId}/rejoin", gameId, hostId).header(TOKEN_HEADER, malloryToken))
                .andExpect(status().isForbidden());
        var game = gameService.getGame(gameId);
        assertTrue(game.isHost(hostId));
        assertTrue(game.isPlayerConnected(hostId));
        assertEquals(2, game.getAllPlayers().count());

        // A token of another game is worth nothing here either.
        String otherGame = mvc.perform(post("/api/games").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"playerName\":\"Eve\",\"language\":\"en\"}"))
                .andReturn().getResponse().getContentAsString();
        mvc.perform(put("/api/games/{gameId}/rounds", gameId).header(TOKEN_HEADER, (String) JsonPath.read(otherGame, "$.host.token")))
                .andExpect(status().isForbidden());

        // Her own seat she does control: marking herself absent, rejoining and leaving work.
        mvc.perform(post("/api/games/{gameId}/players/{playerId}/disconnect", gameId, malloryId)
                        .contentType(MediaType.TEXT_PLAIN).content(malloryToken))
                .andExpect(status().isNoContent());
        String rejoined = mvc.perform(post("/api/games/{gameId}/players/{playerId}/rejoin", gameId, malloryId)
                        .header(TOKEN_HEADER, malloryToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        assertEquals(malloryToken, JsonPath.read(rejoined, "$.token"));
        mvc.perform(delete("/api/games/{gameId}/players/{playerId}", gameId, malloryId).header(TOKEN_HEADER, malloryToken))
                .andExpect(status().isNoContent());
        // And the real host still runs the game.
        mvc.perform(post("/api/games/{gameId}/restart", gameId).header(TOKEN_HEADER, hostToken))
                .andExpect(status().isNoContent());
    }

    @Test
    void roundActionsCannotBeTakenInSomebodyElsesName() throws Exception {
        var game = gameService.createGame("Host", Language.EN, Deck.STANDARD, null);
        game.markStarted();
        withoutTheHost(game);
        String gameId = game.getId();
        var players = IntStream.range(1, 5)
                .mapToObj(value -> gameService.enterGame(gameId, "p" + value))
                .peek(player -> gameService.enterRound(gameId, player.getId()))
                .toList();
        Round round = Objects.requireNonNull(gameService.getGame(gameId).getCurrentRound());
        String roundId = round.getId();
        Player victim = players.get(0);
        Player attacker = players.get(1);

        // Submitting with the victim's public id is refused, and nothing is recorded for them.
        mvc.perform(post("/api/rounds/{roundId}/propositions", roundId)
                        .header(TOKEN_HEADER, victim.getId())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(gapsJson(answer(round, "forged"))))
                .andExpect(status().isForbidden());
        assertTrue(gameService.getGame(gameId).getCurrentRound().getPropositions().isEmpty());

        // With their own token, the attacker submits as themselves - not as the victim.
        mvc.perform(post("/api/rounds/{roundId}/propositions", roundId)
                        .header(TOKEN_HEADER, attacker.getToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(gapsJson(answer(round, "mine"))))
                .andExpect(status().isNoContent());
        var propositions = gameService.getGame(gameId).getCurrentRound().getPropositions();
        assertEquals(1, propositions.size());
        assertEquals(List.of(attacker.getId()), List.copyOf(propositions.get(0).getPlayerIds()));
    }

    /** For tests whose host only creates the game: the first round would wait for them to enter. */
    private void withoutTheHost(Game game) {
        gameService.leaveGame(game.getId(), game.getHostId());
    }

    @Test
    void testStartOfGame() {
        var game = gameService.createGame("Host", Language.EN, Deck.STANDARD, null);
        game.markStarted();
        withoutTheHost(game);
        var mariaPlayer = gameService.enterGame(game.getId(), "Maria");
        gameService.enterRound(game.getId(), mariaPlayer.getId());
        assertThrows(RoundError.IllegalStateException.class, () -> gameService.getRoundForPlayer(game.getId(), mariaPlayer.getId()));
        var jesusPlayerId = gameService.enterGame(game.getId(), "Jesus");
        gameService.enterRound(game.getId(), jesusPlayerId.getId());
        assertThrows(RoundError.IllegalStateException.class, () -> gameService.getRoundForPlayer(game.getId(), jesusPlayerId.getId()));
        var rockyPlayerId = gameService.enterGame(game.getId(), "Rocky");
        gameService.enterRound(game.getId(), rockyPlayerId.getId());
        assertThrows(RoundError.IllegalStateException.class, () -> gameService.getRoundForPlayer(game.getId(), rockyPlayerId.getId()));
        var bellaPlayer = gameService.enterGame(game.getId(), "Bella");
        gameService.enterRound(game.getId(), bellaPlayer.getId());
        var round = gameService.getRoundForPlayer(game.getId(), bellaPlayer.getId());
        assertNotNull(round);
    }
    
    @Test
    void testWaitingRoomWhileRoundRunning() {
        enableFixedClocked();
        var game = gameService.createGame("Host", Language.EN, Deck.STANDARD, null);
        game.markStarted();
        withoutTheHost(game);
        var gameId = game.getId();
        var caelanPlayer = gameService.enterGame(gameId, " Caelan");
        var cardeaPlayer = gameService.enterGame(gameId, "Cardea");
        var grifudPlayer = gameService.enterGame(gameId, "Grifud");
        var shulamitPlayer = gameService.enterGame(gameId, "Shulamit");
        
        gameService.enterRound(gameId, caelanPlayer.getId());
        gameService.enterRound(gameId, cardeaPlayer.getId());
        gameService.enterRound(gameId, grifudPlayer.getId());
        gameService.enterRound(gameId, shulamitPlayer.getId());
        
        var round1 = gameService.getRoundForPlayer(gameId, shulamitPlayer.getId());
        roundService.submitProposition(round1.getId(), caelanPlayer.getId(), answer(round1, " Perikles"));
        roundService.submitProposition(round1.getId(), cardeaPlayer.getId(), answer(round1, "Eleonore"));
        
        // can't participate in round anymore
        offsetFixedClockBy(gameProperties.getPropositionSubmissionDuration().minus(gameProperties.getRoundEnterLimitDuration()).plus(1, ChronoUnit.SECONDS));
        var neusPlayer = gameService.enterGame(gameId, "Neus ");
        assertThrows(RoundError.IllegalStateException.class, () -> gameService.enterRound(gameId, neusPlayer.getId()));
        assertThrows(RoundError.IllegalStateException.class, () -> gameService.getRoundForPlayer(gameId, neusPlayer.getId()));
        
        roundService.submitProposition(round1.getId(), grifudPlayer.getId(), answer(round1, "Lysistrata"));
        roundService.submitProposition(round1.getId(), shulamitPlayer.getId(), answer(round1, "Yedidia"));
        
        assertThrows(RoundError.IllegalStateException.class, () -> gameService.getRoundForPlayer(gameId, neusPlayer.getId()));
        
        // Done with selections
        offsetFixedClockBy(gameProperties.getSelectionSubmissionDuration()
                .plus(gameProperties.getPropositionSubmissionDuration())
                .plus(1, ChronoUnit.SECONDS));
        
        assertThrows(RoundError.IllegalStateException.class, () -> gameService.getRoundForPlayer(gameId, neusPlayer.getId()));
        gameService.enterRound(gameId, caelanPlayer.getId());     //creates new round
        
        assertThrows(RoundError.IllegalStateException.class, () -> gameService.getRoundForPlayer(gameId, neusPlayer.getId()));
        gameService.enterRound(gameId, cardeaPlayer.getId());     //selects sphinx
        assertThrows(RoundError.IllegalStateException.class, () -> gameService.getRoundForPlayer(gameId, neusPlayer.getId()));
        
        gameService.enterRound(gameId, grifudPlayer.getId());
        gameService.enterRound(gameId, shulamitPlayer.getId());
        
        var round2 = gameService.getRoundForPlayer(gameId, caelanPlayer.getId());
        var cardeaRoundResponse = gameService.getRoundForPlayer(gameId, cardeaPlayer.getId());
        var grifudRoundResponse = gameService.getRoundForPlayer(gameId, grifudPlayer.getId());
        var shulamitRoundResponse = gameService.getRoundForPlayer(gameId, shulamitPlayer.getId());
        assertThrows(RoundError.IllegalStateException.class, () -> gameService.getRoundForPlayer(gameId, neusPlayer.getId()));
        gameService.enterRound(gameId, neusPlayer.getId());
        var neusRoundResponse = gameService.getRoundForPlayer(gameId, neusPlayer.getId());
        
        assertNotEquals(round1.getId(), round2.getId());
        assertEquals(round2.getId(), cardeaRoundResponse.getId());
        assertEquals(round2.getId(), grifudRoundResponse.getId());
        assertEquals(round2.getId(), shulamitRoundResponse.getId());
        assertEquals(round2.getId(), neusRoundResponse.getId());
    }
    
    @Test
    void testNextRoundWaitsForAllPlayersToContinue() {
        var game = gameService.createGame("Host", Language.EN, Deck.STANDARD, null);
        game.markStarted();
        withoutTheHost(game);
        var gameId = game.getId();
        // Five players play round one (one more than the minimum of four).
        var players = IntStream.range(1, 6)
                .mapToObj(value -> gameService.enterGame(gameId, "p" + value))
                .peek(player -> gameService.enterRound(gameId, player.getId()))
                .toList();
        String round1Id = Objects.requireNonNull(game.getCurrentRound()).getId();
        var gaps = answer(game.getCurrentRound(), "answer");
        players.forEach(player -> roundService.submitProposition(round1Id, player.getId(), gaps));
        var round1 = roundService.getRoundReadyForSelections(round1Id, players.get(0).getId());
        players.forEach(player -> {
            if (!round1.isSphinx(player.getId())) {
                roundService.selectProposition(round1Id, player.getId(), round1.getPropositions().get(0).getId());
            }
        });
        roundService.getRoundClosedForSelections(round1Id, players.get(0).getId()); // round one finished

        // Four of five click "Continue": enough for the minimum, but not everyone -> round two stays closed.
        players.subList(0, 4).forEach(player -> gameService.enterRound(gameId, player.getId()));
        assertThrows(RoundError.IllegalStateException.class,
                () -> gameService.getRoundForPlayer(gameId, players.get(0).getId()));

        // The fifth clicks "Continue" -> round two opens for everyone.
        gameService.enterRound(gameId, players.get(4).getId());
        var round2 = gameService.getRoundForPlayer(gameId, players.get(0).getId());
        assertNotEquals(round1Id, round2.getId());
    }

    @Test
    void retriedSubmissionsAndSelectionsDoNotScoreTwice() {
        var game = gameService.createGame("Host", Language.EN, Deck.STANDARD, null);
        game.markStarted();
        withoutTheHost(game);
        var gameId = game.getId();
        var players = IntStream.range(1, 5)
                .mapToObj(value -> gameService.enterGame(gameId, "p" + value))
                .peek(player -> gameService.enterRound(gameId, player.getId()))
                .toList();
        String roundId = Objects.requireNonNull(game.getCurrentRound()).getId();
        for (int i = 0; i < players.size(); i++) {
            var gaps = answer(game.getCurrentRound(), "answer " + i);
            roundService.submitProposition(roundId, players.get(i).getId(), gaps);
            // A retry after a lost response, also for the last one, which closed the phase.
            roundService.submitProposition(roundId, players.get(i).getId(), gaps);
        }
        var round = roundService.getRoundReadyForSelections(roundId, players.get(0).getId());
        assertEquals(players.size(), round.getPropositions().size());
        var sphinxId = Objects.requireNonNull(round.getSphinx()).getId();
        var sphinxPropositionId = round.findPropositionOf(sphinxId).orElseThrow().getId();
        
        players.stream().filter(player -> !round.isSphinx(player.getId())).forEach(player -> {
            roundService.selectProposition(roundId, player.getId(), sphinxPropositionId);
            roundService.selectProposition(roundId, player.getId(), sphinxPropositionId);
        });
        
        var finished = roundService.getRoundClosedForSelections(roundId, players.get(0).getId());
        players.stream().filter(player -> !round.isSphinx(player.getId()))
                .forEach(player -> assertEquals(1, finished.getPointsAwarded().get(player.getId())));
        assertNull(finished.getPointsAwarded().get(sphinxId));
    }
    
    @Test
    void testRacingConditionAtEndOfRound() {
        var game = gameService.createGame("Host", Language.EN, Deck.STANDARD, null);
        game.markStarted();
        withoutTheHost(game);
        var gameId = game.getId();
        var players = IntStream.range(1, 5)
                .mapToObj(value -> gameService.enterGame(gameId, "p" + value))
                .peek(player -> gameService.enterRound(gameId, player.getId()))
                .toList();
        String round1Id = Objects.requireNonNull(game.getCurrentRound()).getId();
        var gaps = answer(game.getCurrentRound(), "one");
        players.forEach(player -> roundService.submitProposition(round1Id, player.getId(), gaps));
        Round roundReadyForSelections = roundService.getRoundReadyForSelections(round1Id, players.get(0).getId());
        assertEquals(round1Id, roundReadyForSelections.getId());
        
        players.forEach(player -> {
            if (!player.equals(roundReadyForSelections.getSphinx())) {
                roundService.selectProposition(round1Id, player.getId(), roundReadyForSelections.getPropositions().get(0).getId());
            }
        });
        
        var player1 = players.get(0).getId();
        var roundCloseForSelection1 = roundService.getRoundClosedForSelections(round1Id, player1);
        assertEquals(round1Id, roundCloseForSelection1.getId());
        
        gameService.enterRound(gameId, player1);
        var player2 = players.get(1).getId();
        
        var roundCloseForSelection2 = roundService.getRoundClosedForSelections(round1Id, player2);
        assertEquals(round1Id, roundCloseForSelection2.getId());
    }
    
    /**
     * Ending and restarting while a round is still running must not carry that round into the
     * next match: the players would land in a round they already answered, or be locked out of it.
     */
    @Test
    void restartingMidRoundStartsTheNextMatchWithAFreshRound() {
        var game = gameService.createGame("Host", Language.EN, Deck.STANDARD, null);
        String gameId = game.getId();
        String hostId = game.getHostId();
        IntStream.range(1, 4).forEach(i -> gameService.enterGame(gameId, "p" + i));
        List<Player> players = game.getAllPlayers().toList();
        gameService.startGame(gameId, hostId);
        players.forEach(player -> gameService.enterRound(gameId, player.getId()));
        Round unfinished = gameService.getRoundForPlayer(gameId, hostId);
        List<String> oldAnswer = answer(unfinished, "old");
        roundService.submitProposition(unfinished.getId(), hostId, oldAnswer);

        gameService.endGame(gameId, hostId);
        gameService.restartGame(gameId, hostId);
        assertNull(game.getCurrentRound());
        gameService.startGame(gameId, hostId);
        players.forEach(player -> gameService.enterRound(gameId, player.getId()));

        Round fresh = gameService.getRoundForPlayer(gameId, hostId);
        assertNotEquals(unfinished.getId(), fresh.getId());
        assertNotEquals(unfinished.getPrompt(), fresh.getPrompt(), "the deck must continue, not repeat");
        assertTrue(fresh.getPropositions().isEmpty());
        // A client that still shows the abandoned round can no longer play - and score - in it.
        assertThrows(RoundError.NotFoundException.class, () -> roundService.submitProposition(
                unfinished.getId(), players.get(1).getId(), oldAnswer));
    }

    /** One gap per walter of the round's prompt: the default deck mixes one- and two-walter prompts. */
    private static List<String> answer(Round round, String text) {
        return Collections.nCopies(Objects.requireNonNull(round).getPrompt().getWalters().size(), text);
    }

    /** The request body for submitting these gaps; they must not need JSON escaping. */
    private static String gapsJson(List<String> gaps) {
        return "{\"gaps\":[\"" + String.join("\",\"", gaps) + "\"]}";
    }
}
