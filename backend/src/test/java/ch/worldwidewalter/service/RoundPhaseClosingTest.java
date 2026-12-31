package ch.worldwidewalter.service;

import ch.worldwidewalter.dto.RoundStatusDto.PhaseEnum;
import ch.worldwidewalter.mapper.RoundStatusMapper;
import ch.worldwidewalter.model.Deck;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Language;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.model.Round;
import ch.worldwidewalter.utils.InstantWrapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static ch.worldwidewalter.TimeHelper.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.*;

/**
 * A phase whose last outstanding player drops out has to close just like one that somebody
 * completes by submitting. Runs against the real services, with the periodic check triggered by
 * hand.
 */
@SpringBootTest(properties = {"game.minimum-players=3", "round.phase-check.interval=PT1H",
        "round.proposition-submission-duration=5m", "round.selection-submission-duration=1m",
        "round.sphinx-extra-time=1m"})
@ActiveProfiles("test")
class RoundPhaseClosingTest {
    /** Just longer than the grace period after which a disconnected player counts as absent. */
    private static final Duration GRACE_ELAPSED = Duration.ofSeconds(11);
    private static final Duration SELECTION_DURATION = Duration.ofMinutes(1);
    private static final Duration PROPOSITION_DURATION = Duration.ofMinutes(5);
    private static final Duration EXTRA_TIME = Duration.ofMinutes(1);

    @Autowired
    private GameService gameService;
    @Autowired
    private RoundService roundService;
    @Autowired
    private RoundMaintenanceService roundMaintenanceService;
    @MockitoBean
    private GameNotifier gameNotifier;

    private Game game;
    private Round round;
    private Player sphinx;
    /** The four players of the round who are not the sphinx. */
    private List<Player> voters;

    @BeforeEach
    void startRound() {
        enableFixedClocked();
        game = gameService.createGame("Host", Language.EN, Deck.STANDARD, null);
        var players = new ArrayList<>(List.of(game.getHost().orElseThrow()));
        IntStream.range(0, 4).forEach(i -> players.add(gameService.enterGame(game.getId(), "Player " + i)));
        gameService.startGame(game.getId(), players.getFirst().getId());
        players.forEach(player -> gameService.enterRound(game.getId(), player.getId()));
        round = game.getCurrentRoundOptional().orElseThrow();
        sphinx = round.getSphinx();
        assertNotNull(sphinx);
        voters = players.stream().filter(player -> !round.isSphinx(player.getId())).toList();
    }

    @AfterEach
    void tearDown() {
        disableFixedClocked();
    }

    //region answer phase
    @Test
    void votingLastsItsFullTimeAfterADropoutCompletedTheAnswers() {
        everybodyAnswersBut(voters.getLast());
        dropOut(voters.getLast());

        var ready = roundService.getRoundReadyForSelections(round.getId(), voters.getFirst().getId());

        assertEquals(now().plus(SELECTION_DURATION), ready.getSelectionSubmissionEnd());
        verifyRoundBroadcasts(1);
    }

    @Test
    void votingLastsItsFullTimeAfterALeaverCompletedTheAnswers() {
        everybodyAnswersBut(voters.getLast());
        gameService.leaveGame(game.getId(), voters.getLast().getId());

        var ready = roundService.getRoundReadyForSelections(round.getId(), voters.getFirst().getId());

        assertEquals(getFixedClockInstant().plus(SELECTION_DURATION), ready.getSelectionSubmissionEnd());
    }

    @Test
    void aVoteClosesTheAnswerPhaseThatADropoutCompleted() {
        everybodyAnswersBut(voters.getLast());
        dropOut(voters.getLast());

        vote(voters.getFirst());

        assertEquals(now().plus(SELECTION_DURATION), round.getSelectionSubmissionEnd());
        assertFalse(round.acceptsPropositions());
    }

    @Test
    void readingTheAnswersAgainNeitherMovesTheDeadlineNorCountsAsActivity() {
        everybodyAnswersBut(voters.getLast());
        dropOut(voters.getLast());
        roundService.getRoundReadyForSelections(round.getId(), voters.getFirst().getId());
        var deadline = round.getSelectionSubmissionEnd();
        var lastEdit = game.getLastEdit();

        offsetFixedClockBy(GRACE_ELAPSED.plusSeconds(20));
        roundService.getRoundReadyForSelections(round.getId(), voters.get(1).getId());

        assertEquals(deadline, round.getSelectionSubmissionEnd());
        assertEquals(lastEdit, game.getLastEdit());
        verifyRoundBroadcasts(1);
    }

    @Test
    void pollingAnOpenAnswerPhaseDoesNotCountAsActivity() {
        everybodyAnswersBut(voters.getLast());
        var lastEdit = game.getLastEdit();
        offsetFixedClockBy(GRACE_ELAPSED);

        assertThrows(RoundError.IllegalStateException.class,
                () -> roundService.getRoundReadyForSelections(round.getId(), voters.getFirst().getId()));

        assertEquals(lastEdit, game.getLastEdit());
        assertTrue(round.acceptsPropositions());
        verifyRoundBroadcasts(0);
    }

    @Test
    void aReconnectingPlayerDoesNotReopenTheAnswersButMayVote() {
        everybodyAnswersBut(voters.getLast());
        dropOut(voters.getLast());

        gameService.connectPlayer(game.getId(), voters.getLast().getId());

        assertReturnedPlayerMayOnlyVote();
    }

    @Test
    void aRejoiningPlayerDoesNotReopenTheAnswersButMayVote() {
        everybodyAnswersBut(voters.getLast());
        dropOut(voters.getLast());

        gameService.rejoinGame(game.getId(), voters.getLast().getId());

        verifyRoundBroadcasts(1);
        assertReturnedPlayerMayOnlyVote();
    }

    @Test
    void theStatusNamesWhoOwesAVoteAfterAPlayerWithoutAnAnswerReturned() {
        var returned = voters.getLast();
        everybodyAnswersBut(returned);
        dropOut(returned);
        gameService.connectPlayer(game.getId(), returned.getId());

        voters.subList(0, 3).forEach(this::vote);
        var voting = RoundStatusMapper.toDto(game);
        assertEquals(PhaseEnum.SELECTIONS, voting.getPhase());
        assertEquals(List.of(returned.getName()), voting.getWaitingFor());
        assertEquals(3, voting.getCompleted());
        assertEquals(4, voting.getExpected());

        vote(returned);
        var finished = RoundStatusMapper.toDto(game);
        assertEquals(PhaseEnum.FINISHED, finished.getPhase());
        assertEquals(List.of(), finished.getWaitingFor());
    }

    private void assertReturnedPlayerMayOnlyVote() {
        var returned = voters.getLast();
        assertThrows(RoundError.ConflictException.class, () -> answer(returned));
        voters.subList(0, 3).forEach(voter -> assertDoesNotThrow(() -> vote(voter)));
        assertFalse(game.isRoundFinished(round), "the round waits for the vote of the returned player");
        assertDoesNotThrow(() -> roundService.getRoundReadyForSelections(round.getId(), returned.getId()));
        vote(returned);
        assertTrue(game.isRoundFinished(round));
    }

    @Test
    void aReconnectWithinTheGracePeriodKeepsTheAnswerPhaseOpen() {
        everybodyAnswersBut(voters.getLast());
        gameService.disconnectPlayer(game.getId(), voters.getLast().getId());
        offsetFixedClockBy(Duration.ofSeconds(9));

        gameService.connectPlayer(game.getId(), voters.getLast().getId());

        assertDoesNotThrow(() -> answer(voters.getLast()));
    }
    //endregion

    //region extra time of the sphinx
    @Test
    void whenTheTimeIsUpEverybodyWaitsForTheSphinxOnly() {
        voters.subList(0, 3).forEach(this::answer);
        clearInvocations(gameNotifier);
        offsetFixedClockBy(PROPOSITION_DURATION);

        assertThrows(RoundError.IllegalStateException.class,
                () -> roundService.getRoundReadyForSelections(round.getId(), voters.getFirst().getId()));

        verifyRoundBroadcasts(1);
        var status = RoundStatusMapper.toDto(game);
        assertEquals(PhaseEnum.PROPOSITIONS, status.getPhase());
        assertEquals(List.of(sphinx.getName()), status.getWaitingFor());
        assertEquals(EXTRA_TIME.toMillis(), status.getExtraTimeRemainingMs());
        assertThrows(RoundError.IllegalStateException.class, () -> voteForAnyAnswer(voters.getFirst()));

        // The voter without an answer had their time, so the vote opens at once.
        offsetFixedClockBy(PROPOSITION_DURATION.plusSeconds(40));
        answer(sphinx);
        var ready = roundService.getRoundReadyForSelections(round.getId(), voters.getFirst().getId());
        assertEquals(now().plus(SELECTION_DURATION), ready.getSelectionSubmissionEnd());
        assertNull(RoundStatusMapper.toDto(game).getExtraTimeRemainingMs());
        assertDoesNotThrow(() -> vote(voters.getLast()));
    }

    @Test
    void anAnswerInTheExtraTimeCountsEvenIfNobodyHadNoticedItsStart() {
        voters.forEach(this::answer);
        offsetFixedClockBy(PROPOSITION_DURATION.plusSeconds(1));

        answer(sphinx);

        assertTrue(game.canAcceptSelectionForRound(round));
        assertEquals(now().plus(SELECTION_DURATION), round.getSelectionSubmissionEnd());
    }

    @Test
    void withoutAnAnswerInTheExtraTimeTheRoundEndsWithoutVoteOrPoints() {
        voters.forEach(this::answer);
        offsetFixedClockBy(PROPOSITION_DURATION);
        roundMaintenanceService.maintainRounds();

        offsetFixedClockBy(PROPOSITION_DURATION.plus(EXTRA_TIME));

        assertRoundIsOverWithoutAVote();
        assertThrows(RoundError.ConflictException.class, () -> answer(sphinx));
        assertDoesNotThrow(() -> gameService.enterRound(game.getId(), voters.getFirst().getId()));
        assertNotSame(round, game.getCurrentRound());
    }

    @Test
    void anAbsentSphinxGetsTheExtraTimeAsSoonAsNobodyElseHasAnythingLeftToDo() {
        voters.subList(0, 3).forEach(this::answer);
        dropOut(sphinx);
        roundMaintenanceService.maintainRounds();
        assertFalse(round.isInExtraTime(), "somebody is still writing");

        answer(voters.getLast());

        assertTrue(round.isInExtraTime());
        assertEquals(now().plus(EXTRA_TIME), round.getPropositionSubmissionEnd());
        assertEquals(List.of(sphinx.getName()), RoundStatusMapper.toDto(game).getWaitingFor());

        gameService.connectPlayer(game.getId(), sphinx.getId());
        answer(sphinx);
        voters.forEach(this::vote);
        assertTrue(game.isRoundFinished(round));
    }

    @Test
    void aSphinxDroppingOutLastStartsTheExtraTimeOnce() {
        voters.forEach(this::answer);
        dropOut(sphinx);

        roundMaintenanceService.maintainRounds();
        var end = round.getPropositionSubmissionEnd();
        assertEquals(now().plus(EXTRA_TIME), end);
        verify(gameNotifier, atLeastOnce()).notifyRoundChanged(argThat(g -> g.getId().equals(game.getId())));
        clearInvocations(gameNotifier);
        offsetFixedClockBy(GRACE_ELAPSED.plusSeconds(10));
        roundMaintenanceService.maintainRounds();

        assertEquals(end, round.getPropositionSubmissionEnd());
        verifyRoundBroadcasts(0);
    }

    @Test
    void theExtraTimeDoesNotStartEarlyWhenEverybodyIsGone() {
        voters.forEach(this::answer);
        voters.forEach(voter -> gameService.disconnectPlayer(game.getId(), voter.getId()));
        dropOut(sphinx);

        roundMaintenanceService.maintainRounds();

        assertFalse(round.isInExtraTime());
    }

    @Test
    void theRoundEndsAtOnceWhenTheSphinxLeavesWithoutAnAnswer() {
        voters.subList(0, 2).forEach(this::answer);
        gameService.leaveGame(game.getId(), sphinx.getId());

        roundMaintenanceService.maintainRounds();

        assertRoundIsOverWithoutAVote();
    }

    @Test
    void whoLeavesAfterAnsweringCannotComeBackForASecondAnswer() {
        Player leaver = voters.getFirst();
        answer(leaver);
        gameService.leaveGame(game.getId(), leaver.getId());
        Player returned = gameService.enterGame(game.getId(), leaver.getName());

        assertThrows(RoundError.IllegalStateException.class,
                () -> gameService.enterRound(game.getId(), returned.getId()));

        // The others finish the round without them, and the next one is open to them again.
        answer(sphinx);
        voters.stream().skip(1).forEach(this::answer);
        voters.stream().skip(1).forEach(this::vote);
        gameService.enterRound(game.getId(), sphinx.getId());
        gameService.enterRound(game.getId(), returned.getId());
        assertTrue(game.hasActivePlayer(returned.getId()));
    }

    @Test
    void whoLeavesWithoutAnAnswerMayComeBackIntoTheRound() {
        Player leaver = voters.getFirst();
        gameService.leaveGame(game.getId(), leaver.getId());
        Player returned = gameService.enterGame(game.getId(), leaver.getName());

        gameService.enterRound(game.getId(), returned.getId());

        assertTrue(game.hasActivePlayer(returned.getId()));
    }

    private void assertRoundIsOverWithoutAVote() {
        assertTrue(game.isRoundFinished(round));
        assertEquals(PhaseEnum.FINISHED, RoundStatusMapper.toDto(game).getPhase());
        assertThrows(RoundError.ConflictException.class,
                () -> roundService.getRoundReadyForSelections(round.getId(), voters.getFirst().getId()));
        assertThrows(RoundError.class, () -> voteForAnyAnswer(voters.getFirst()));
        assertDoesNotThrow(() -> roundService.getRoundClosedForSelections(round.getId(), voters.getFirst().getId()));
        assertEquals(Map.of(), round.getPointsAwarded());
    }

    private void voteForAnyAnswer(Player player) {
        var choice = round.getPropositions().stream()
                .filter(proposition -> !proposition.hasSubmitter(player.getId())).findFirst().orElseThrow();
        roundService.selectProposition(round.getId(), player.getId(), choice.getId());
    }
    //endregion

    //region voting phase
    @Test
    void aRoundFinishedByADropoutStaysFinishedAfterItsResultsWereRead() {
        everybodyVotesBut(voters.getLast());
        dropOut(voters.getLast());

        roundService.getRoundClosedForSelections(round.getId(), voters.getFirst().getId());
        verifyRoundBroadcasts(1);
        gameService.connectPlayer(game.getId(), voters.getLast().getId());

        assertRoundStaysFinished();
    }

    @Test
    void aRoundFinishedByADropoutStaysFinishedWhenThePlayerReturnsFirst() {
        everybodyVotesBut(voters.getLast());
        dropOut(voters.getLast());

        gameService.connectPlayer(game.getId(), voters.getLast().getId());

        assertRoundStaysFinished();
    }

    private void assertRoundStaysFinished() {
        assertTrue(game.isRoundFinished(round));
        assertDoesNotThrow(() -> roundService.getRoundClosedForSelections(round.getId(), voters.getFirst().getId()));
        assertThrows(RoundError.ConflictException.class, () -> vote(voters.getLast()));
        assertThrows(RoundError.ConflictException.class,
                () -> roundService.getRoundReadyForSelections(round.getId(), voters.getLast().getId()));
    }
    //endregion

    //region periodic check
    @Test
    void thePeriodicCheckClosesTheAnswerPhaseOnceWithoutAnyRequest() {
        everybodyAnswersBut(voters.getLast());
        roundMaintenanceService.maintainRounds();
        dropOut(voters.getLast());

        roundMaintenanceService.maintainRounds();
        var closedAt = now();
        offsetFixedClockBy(GRACE_ELAPSED.plusSeconds(2));
        roundMaintenanceService.maintainRounds();

        assertEquals(closedAt.plus(SELECTION_DURATION), round.getSelectionSubmissionEnd());
        assertEquals(closedAt, game.getLastEdit(), "only the check that closed the phase may edit the game");
        verifyRoundBroadcasts(1);
    }

    @Test
    void thePeriodicCheckClosesTheVotingPhase() {
        everybodyVotesBut(voters.getLast());
        dropOut(voters.getLast());

        roundMaintenanceService.maintainRounds();

        assertTrue(round.isFinished());
        verifyRoundBroadcasts(1);
    }

    @Test
    void thePeriodicCheckAnnouncesAnAbsentPlayerWithoutEditingTheGame() {
        roundMaintenanceService.maintainRounds();
        dropOut(voters.getLast());
        var lastEdit = game.getLastEdit();

        roundMaintenanceService.maintainRounds();
        roundMaintenanceService.maintainRounds();

        assertTrue(round.acceptsPropositions());
        assertEquals(lastEdit, game.getLastEdit());
        verifyRoundBroadcasts(1);
    }

    @Test
    void thePeriodicCheckSkipsEndedGamesAndLobbies() {
        everybodyAnswersBut(voters.getLast());
        gameService.endGame(game.getId(), game.getHostId());
        dropOut(voters.getLast());
        var lobby = gameService.createGame("Host", Language.EN, Deck.STANDARD, null);

        roundMaintenanceService.maintainRounds();

        assertTrue(round.acceptsPropositions());
        verifyRoundBroadcasts(0);
        verify(gameNotifier, never()).notifyRoundChanged(argThat(g -> g.getId().equals(lobby.getId())));
    }
    //endregion

    private void everybodyAnswersBut(Player missing) {
        answer(sphinx);
        voters.stream().filter(voter -> voter != missing).forEach(this::answer);
        clearInvocations(gameNotifier);
    }

    private void everybodyVotesBut(Player missing) {
        everybodyAnswersBut(null);
        voters.stream().filter(voter -> voter != missing).forEach(this::vote);
        clearInvocations(gameNotifier);
    }

    private void answer(Player player) {
        int gaps = round.getPrompt().getWalters().size();
        roundService.submitProposition(round.getId(), player.getId(),
                Collections.nCopies(gaps, "Answer of " + player.getName()));
    }

    private void vote(Player player) {
        var choice = round.findPropositionOf(sphinx.getId()).orElseThrow();
        roundService.selectProposition(round.getId(), player.getId(), choice.getId());
    }

    /** Lets the player's grace period elapse, which causes neither a request nor an event. */
    private void dropOut(Player player) {
        gameService.disconnectPlayer(game.getId(), player.getId());
        offsetFixedClockBy(GRACE_ELAPSED);
        clearInvocations(gameNotifier);
    }

    private static Instant now() {
        return InstantWrapper.getNow();
    }

    private void verifyRoundBroadcasts(int times) {
        verify(gameNotifier, times(times)).notifyRoundChanged(argThat(g -> g.getId().equals(game.getId())));
    }
}
