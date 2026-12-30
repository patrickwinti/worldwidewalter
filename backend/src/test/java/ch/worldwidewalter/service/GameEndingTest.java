package ch.worldwidewalter.service;

import ch.worldwidewalter.dto.RankingDto;
import ch.worldwidewalter.mapper.ResultMapper;
import ch.worldwidewalter.mapper.RoundStatusMapper;
import ch.worldwidewalter.model.Deck;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Language;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.model.Round;
import ch.worldwidewalter.model.Standing;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static ch.worldwidewalter.TimeHelper.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * The last round, extending it, ending the game and handing on the host role. Runs against the
 * real services, with the periodic checks triggered by hand.
 */
@SpringBootTest(properties = {"game.minimum-players=3", "round.phase-check.interval=PT1H",
        "lobby.host-check.interval=PT1H", "round.extension-wait-duration=2m"})
@ActiveProfiles("test")
class GameEndingTest {
    /** Just longer than the grace period after which a disconnected player counts as absent. */
    private static final Duration GRACE_ELAPSED = Duration.ofSeconds(11);
    private static final Duration EXTENSION_WAIT = Duration.ofMinutes(2);

    @Autowired
    private GameService gameService;
    @Autowired
    private RoundService roundService;
    @Autowired
    private RoundMaintenanceService roundMaintenanceService;
    @Autowired
    private AwardService awardService;
    @MockitoBean
    private GameNotifier gameNotifier;

    private Game game;
    private String gameId;
    private Player host;
    private List<Player> players;

    @BeforeEach
    void startGameOfTwoRounds() {
        enableFixedClocked();
        game = gameService.createGame("Host", Language.EN, Deck.STANDARD, 2);
        gameId = game.getId();
        host = game.getHost().orElseThrow();
        players = new ArrayList<>(List.of(host));
        IntStream.range(0, 3).forEach(i -> players.add(gameService.enterGame(gameId, "Player " + i)));
        gameService.startGame(gameId, host.getId());
    }

    @AfterEach
    void tearDown() {
        disableFixedClocked();
    }

    //region length of the game
    @Test
    void aGameWithoutAChosenLengthLastsTheDefault() {
        assertEquals(10, gameService.createGame("Host", Language.EN, Deck.STANDARD, null).getNumberOfRounds());
    }

    @Test
    void theStatusShowsTheProgress() {
        var before = RoundStatusMapper.toDto(game);
        assertEquals(0, before.getRoundNumber());

        playRound();

        var status = RoundStatusMapper.toDto(game);
        assertEquals(1, status.getRoundNumber());
        assertEquals(2, status.getNumberOfRounds());
        assertEquals(host.getId(), status.getHostId());
        assertEquals(true, status.getGameStarted());
        assertNull(status.getExtensionRemainingMs(), "there is another round to come");
        assertEquals(1, game.getCurrentRound().getNumber());
    }

    @Test
    void theGameEndsByItselfOnceTheHostLetTheTimeToExtendItPass() {
        playRound();
        playRound();
        assertEquals(EXTENSION_WAIT.toMillis(), RoundStatusMapper.toDto(game).getExtensionRemainingMs());
        var lastEdit = game.getLastEdit();

        offsetFixedClockBy(EXTENSION_WAIT.minusSeconds(1));
        roundMaintenanceService.maintainRounds();
        assertFalse(game.isEnded());
        assertEquals(lastEdit, game.getLastEdit(), "waiting for the host is no activity");

        clearInvocations(gameNotifier);
        offsetFixedClockBy(EXTENSION_WAIT);
        roundMaintenanceService.maintainRounds();
        assertTrue(game.isEnded());
        verify(gameNotifier).notifyRoundChanged(game);
        assertNull(RoundStatusMapper.toDto(game).getExtensionRemainingMs());
    }

    @Test
    void noFurtherRoundStartsAfterTheLastOneUnlessTheHostAddsIt() {
        playRound();
        Round last = playRound();

        // Somebody who reloads comes back to the results of the last round.
        gameService.enterRound(gameId, host.getId());
        assertSame(last, gameService.getRoundForPlayer(gameId, host.getId()));

        // Somebody who was not part of it has nothing to come back to and waits.
        var late = gameService.enterGame(gameId, "Late");
        assertThrows(RoundError.IllegalStateException.class, () -> gameService.enterRound(gameId, late.getId()));

        gameService.extendGame(gameId, host.getId());
        gameService.enterRound(gameId, host.getId());
        gameService.enterRound(gameId, late.getId());
        assertEquals(3, game.getRoundNumber());
        assertTrue(game.hasActivePlayer(late.getId()));
    }
    //endregion

    //region extending
    @Test
    void theHostCanExtendTheGameInEveryLastRound() {
        playRound();
        startRound();
        clearInvocations(gameNotifier);

        gameService.extendGame(gameId, host.getId());
        assertEquals(3, game.getNumberOfRounds());
        assertFalse(game.isInLastRound());
        verify(gameNotifier).notifyRoundChanged(game);

        finishRound();
        assertFalse(game.isAwaitingExtension());
        playRound();
        assertTrue(game.isAwaitingExtension());

        gameService.extendGame(gameId, host.getId());
        assertEquals(4, game.getNumberOfRounds());
        assertFalse(game.isAwaitingExtension());
    }

    @Test
    void extendingIsRefusedBeforeTheLastRoundAndForOthersThanTheHost() {
        startRound();
        assertThrows(GameError.NotLastRoundException.class, () -> gameService.extendGame(gameId, host.getId()));
        finishRound();
        startRound();
        assertThrows(GameError.NotHostException.class,
                () -> gameService.extendGame(gameId, players.getLast().getId()));
        assertEquals(2, game.getNumberOfRounds());
    }

    @Test
    void ofTwoSimultaneousExtensionsOnlyOneCounts() throws Exception {
        playRound();
        playRound();

        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<Boolean> extend = () -> {
                try {
                    gameService.extendGame(gameId, host.getId());
                    return true;
                } catch (GameError.NotLastRoundException e) {
                    return false;
                }
            };
            var succeeded = 0;
            for (var result : executor.invokeAll(List.of(extend, extend))) {
                succeeded += result.get() ? 1 : 0;
            }
            assertEquals(1, succeeded);
        }
        assertEquals(3, game.getNumberOfRounds());
    }

    @Test
    void anExtensionInTimeKeepsTheGameFromEnding() {
        playRound();
        playRound();
        offsetFixedClockBy(EXTENSION_WAIT.minusSeconds(1));
        gameService.extendGame(gameId, host.getId());

        offsetFixedClockBy(EXTENSION_WAIT.plusMinutes(1));
        roundMaintenanceService.maintainRounds();

        assertFalse(game.isEnded());
    }

    @Test
    void anExtensionAfterTheEndIsRefused() {
        playRound();
        playRound();
        gameService.endGame(gameId, host.getId());

        assertThrows(GameError.EndedException.class, () -> gameService.extendGame(gameId, host.getId()));
        assertEquals(2, game.getNumberOfRounds());
    }
    //endregion

    //region ending
    @Test
    void everyRequestOfARunningRoundLearnsThatTheGameHasEnded() {
        Round round = startRound();
        String player = host.getId();
        answer(host);
        gameService.endGame(gameId, player);

        assertThrows(GameError.EndedException.class, () -> gameService.enterRound(gameId, player));
        assertThrows(GameError.EndedException.class, () -> gameService.getRoundForPlayer(gameId, player));
        assertThrows(GameError.EndedException.class, () -> answer(players.getLast()));
        assertThrows(GameError.EndedException.class,
                () -> roundService.getRoundReadyForSelections(round.getId(), player));
        assertThrows(GameError.EndedException.class,
                () -> roundService.selectProposition(round.getId(), player, round.getPropositions().getFirst().getId()));
        assertThrows(GameError.EndedException.class,
                () -> roundService.getRoundClosedForSelections(round.getId(), player));
    }

    @Test
    void theResultsOfAFinishedRoundStayAvailableAfterTheEnd() {
        Round round = playRound();
        gameService.endGame(gameId, host.getId());
        assertDoesNotThrow(() -> roundService.getRoundClosedForSelections(round.getId(), host.getId()));
    }

    @Test
    void votesOfARoundThatIsCutOffDoNotCount() {
        playRound();
        var standing = List.copyOf(game.getPoints().entrySet());
        startRound();
        players.forEach(this::answer);
        vote(voters().getFirst());
        assertNotEquals(standing, List.copyOf(game.getPoints().entrySet()));

        gameService.endGame(gameId, host.getId());

        assertEquals(standing, List.copyOf(game.getPoints().entrySet()));
    }

    @Test
    void theFinalRankingOutlivesPlayersWhoLeave() {
        playRound();
        gameService.endGame(gameId, host.getId());
        var ranking = game.getFinalStandings();
        assertEquals(4, ranking.size());

        gameService.leaveGame(gameId, players.getLast().getId());
        gameService.enterGame(gameId, "Next match");

        assertEquals(ranking, ResultMapper.toGameResults(game, List.of()).getRanking().stream()
                .map(entry -> new Standing(entry.getPlayerName(), entry.getPoints()))
                .toList());
    }

    @Test
    void theAwardsOutliveWinnersWhoLeaveTheFinalScreen() {
        playRound();
        playRound();
        gameService.endGame(gameId, host.getId());
        var awards = awardService.getAwards(game);
        assertFalse(awards.isEmpty());

        players.forEach(player -> gameService.leaveGame(gameId, player.getId()));

        assertEquals(awards, awardService.getAwards(game));
    }

    @Test
    void whoeverLeftBeforeTheEndWinsNoAward() {
        playRound();
        playRound();
        assertFalse(awardService.getAwards(game).isEmpty());
        players.forEach(player -> gameService.leaveGame(gameId, player.getId()));

        assertTrue(awardService.getAwards(game).isEmpty());
    }

    @Test
    void theRankingShowsTheVotesOfARoundOnlyOnceItIsOver() {
        Round first = playRound();
        var standing = pointsShown();
        startRound();
        players.forEach(this::answer);

        vote(voters().getFirst());

        assertNotEquals(game.getSettledPoints(), game.getPoints(), "votes score at once");
        assertEquals(standing, pointsShown());
        assertEquals(standing, ResultMapper.toRoundResults(game, first, host.getId()).getRanking().stream()
                .collect(Collectors.toMap(RankingDto::getPlayerName, RankingDto::getPoints)),
                "somebody still looking at the results of the previous round learns nothing either");

        voters().stream().skip(1).forEach(this::vote);
        assertNotEquals(standing, pointsShown());
        assertEquals(game.getPoints(), game.getSettledPoints());
    }

    private Map<String, Integer> pointsShown() {
        return ResultMapper.toGameResults(game, List.of()).getRanking().stream()
                .collect(Collectors.toMap(RankingDto::getPlayerName, RankingDto::getPoints));
    }

    @Test
    void endingTwiceIsHarmlessAndALobbyCannotBeEnded() {
        gameService.endGame(gameId, host.getId());
        assertDoesNotThrow(() -> gameService.endGame(gameId, host.getId()));

        gameService.restartGame(gameId, host.getId());
        assertThrows(GameError.NotRunningException.class, () -> gameService.endGame(gameId, host.getId()));
        assertThrows(GameError.NotLastRoundException.class, () -> gameService.extendGame(gameId, host.getId()));
    }

    @Test
    void aRestartBringsBackTheChosenLengthAndTellsBothScreens() {
        playRound();
        playRound();
        gameService.extendGame(gameId, host.getId());
        gameService.endGame(gameId, host.getId());
        clearInvocations(gameNotifier);

        gameService.restartGame(gameId, host.getId());

        assertEquals(2, game.getNumberOfRounds());
        assertEquals(0, game.getRoundNumber());
        assertTrue(game.getFinalStandings().isEmpty());
        verify(gameNotifier).notifyLobbyChanged(game);
        verify(gameNotifier).notifyRoundChanged(game);
        assertEquals(false, RoundStatusMapper.toDto(game).getGameStarted());
    }
    //endregion

    //region host
    @Test
    void theHostRoleMovesOnWhenTheHostLeavesARunningGame() {
        startRound();
        gameService.leaveGame(gameId, host.getId());
        assertNewHostIsPresent();
    }

    @Test
    void theHostRoleMovesOnWhenTheHostDropsOutOfARunningGame() {
        startRound();
        dropOutHost();
        roundMaintenanceService.maintainRounds();
        assertNewHostIsPresent();

        var lastEdit = game.getLastEdit();
        offsetFixedClockBy(Duration.ofSeconds(30));
        roundMaintenanceService.maintainRounds();
        assertEquals(lastEdit, game.getLastEdit(), "checking the host is no activity");
    }

    @Test
    void theHostRoleMovesOnOnTheFinalScreen() {
        startRound();
        gameService.endGame(gameId, host.getId());
        dropOutHost();
        roundMaintenanceService.maintainRounds();

        assertNewHostIsPresent();
        assertDoesNotThrow(() -> gameService.restartGame(gameId, game.getHostId()));
    }

    @Test
    void aGameEverybodyDroppedOutOfGetsAHostOnceSomebodyReturns() {
        startRound();
        players.forEach(player -> gameService.disconnectPlayer(gameId, player.getId()));
        offsetFixedClockBy(GRACE_ELAPSED);
        roundMaintenanceService.maintainRounds();
        assertTrue(game.isHost(host.getId()));

        gameService.connectPlayer(gameId, players.getLast().getId());
        roundMaintenanceService.maintainRounds();
        assertTrue(game.isHost(players.getLast().getId()));
    }

    private void dropOutHost() {
        gameService.disconnectPlayer(gameId, host.getId());
        offsetFixedClockBy(GRACE_ELAPSED);
        clearInvocations(gameNotifier);
    }

    private void assertNewHostIsPresent() {
        assertFalse(game.isHost(host.getId()));
        assertTrue(game.isHostPresent());
        verify(gameNotifier, atLeastOnce()).notifyRoundChanged(game);
        assertEquals(game.getHostId(), RoundStatusMapper.toDto(game).getHostId());
    }
    //endregion

    private Round playRound() {
        Round round = startRound();
        finishRound();
        return round;
    }

    private Round startRound() {
        players.forEach(player -> gameService.enterRound(gameId, player.getId()));
        Round round = game.getCurrentRound();
        assertNotNull(round.getSphinx());
        return round;
    }

    private void finishRound() {
        players.forEach(this::answer);
        voters().forEach(this::vote);
        assertTrue(game.isRoundFinished(game.getCurrentRound()));
    }

    private List<Player> voters() {
        return players.stream().filter(player -> !game.getCurrentRound().isSphinx(player.getId())).toList();
    }

    private void answer(Player player) {
        Round round = game.getCurrentRound();
        roundService.submitProposition(round.getId(), player.getId(),
                Collections.nCopies(round.getPrompt().getWalters().size(), "Answer of " + player.getName()));
    }

    private void vote(Player player) {
        Round round = game.getCurrentRound();
        var choice = round.findPropositionOf(round.getSphinx().getId()).orElseThrow();
        roundService.selectProposition(round.getId(), player.getId(), choice.getId());
    }
}
