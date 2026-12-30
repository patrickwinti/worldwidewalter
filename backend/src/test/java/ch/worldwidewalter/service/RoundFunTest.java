package ch.worldwidewalter.service;

import ch.worldwidewalter.dto.PropositionDto;
import ch.worldwidewalter.dto.SelectionDto;
import ch.worldwidewalter.mapper.LaughsMapper;
import ch.worldwidewalter.mapper.ResultMapper;
import ch.worldwidewalter.mapper.RoundMapper;
import ch.worldwidewalter.model.Deck;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Language;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.model.Proposition;
import ch.worldwidewalter.model.Round;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static ch.worldwidewalter.TimeHelper.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Laughs, the sphinx's guesses and what the results tell about them, against the real services.
 * The round has five players; two of the voters give the same answer.
 */
@SpringBootTest(properties = {"game.minimum-players=3", "round.phase-check.interval=PT1H",
        "round.proposition-submission-duration=5m", "round.selection-submission-duration=1m"})
@ActiveProfiles("test")
class RoundFunTest {
    private static final String SHARED = "shared";

    @Autowired
    private GameService gameService;
    @Autowired
    private RoundService roundService;
    @MockitoBean
    private GameNotifier gameNotifier;

    private Game game;
    private Round round;
    private Player sphinx;
    /** Two with an answer of their own, then two who share one. */
    private List<Player> voters;

    @BeforeEach
    void startRound() {
        enableFixedClocked();
        game = gameService.createGame("Host", Language.EN, Deck.STANDARD, null);
        var players = new ArrayList<>(List.of(game.getHost().orElseThrow()));
        for (String name : List.of("Zoe", "Anna", "Mia", "ben")) {
            players.add(gameService.enterGame(game.getId(), name));
        }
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

    //region laughs
    @Test
    void laughsAreRefusedUntilTheVotingIsOver() {
        everybodyAnswers();
        String answer = answerOf(voters.getFirst()).getId();

        assertThrows(RoundError.IllegalStateException.class, () -> laugh(sphinx, answer, true));
        // The author gets the same refusal: "your own" would only be told once it is no secret.
        assertThrows(RoundError.IllegalStateException.class, () -> laugh(voters.getFirst(), answer, true));
        assertEquals(0, round.getLaughRevision());
    }

    @Test
    void aLaughCountsOncePerPlayerAndCanBeTakenBack() {
        everybodyVotes();
        Proposition answer = answerOf(voters.getFirst());

        laugh(sphinx, answer.getId(), true);
        laugh(sphinx, answer.getId(), true);
        laugh(voters.get(1), answer.getId(), true);
        assertEquals(2, laughsAbout(answer));
        verify(gameNotifier, times(2)).notifyLaughsChanged(game, round);

        laugh(sphinx, answer.getId(), false);
        laugh(sphinx, answer.getId(), false);
        assertEquals(1, laughsAbout(answer));
        verify(gameNotifier, times(3)).notifyLaughsChanged(game, round);
        assertEquals(3, LaughsMapper.toDto(round).getRevision());
    }

    @Test
    void nobodyLaughsAboutTheirOwnAnswerNotEvenASharedOne() {
        everybodyVotes();
        String shared = answerOf(voters.get(2)).getId();

        assertThrows(RoundError.IllegalOperationException.class, () -> laugh(voters.get(2), shared, true));
        assertThrows(RoundError.IllegalOperationException.class, () -> laugh(voters.get(3), shared, true));
        assertThrows(PropositionError.NotFoundException.class, () -> laugh(sphinx, "unknown", true));
        verify(gameNotifier, never()).notifyLaughsChanged(any(), any());
    }

    @Test
    void laughsGiveNoPointsAndStillWorkOnceOthersPlayTheNextRound() {
        everybodyVotes();
        Map<String, Integer> points = Map.copyOf(game.getPoints());
        gameService.enterRound(game.getId(), voters.getFirst().getId());
        assertNotSame(round, game.getCurrentRound());

        laugh(sphinx, answerOf(voters.getFirst()).getId(), true);

        assertEquals(1, laughsAbout(answerOf(voters.getFirst())));
        assertEquals(points, game.getPoints());
    }

    @Test
    void aLaughAboutARoundDroppedByARestartIsNotFound() {
        everybodyVotes();
        String answer = answerOf(voters.getFirst()).getId();
        gameService.restartGame(game.getId(), game.getHostId());

        assertThrows(RoundError.NotFoundException.class, () -> laugh(sphinx, answer, true));
    }
    //endregion

    //region guesses of the sphinx
    @Test
    void onlyTheSphinxLearnsWhomToGuessFromAndNotInTheOrderOfTheAnswers() {
        everybodyAnswers();

        var forSphinx = RoundMapper.toSelectionDto(round.getId(), game, round, sphinx.getId());
        assertEquals(voters.stream().map(Player::getName).sorted(String.CASE_INSENSITIVE_ORDER).toList(),
                forSphinx.getAuthorCandidates().stream().map(ch.worldwidewalter.dto.PlayerDto::getPlayerName).toList());
        assertEquals(List.of(answerOf(sphinx).getId()),
                forSphinx.getPropositions().stream().filter(PropositionDto::getOwn).map(PropositionDto::getId).toList());

        var forVoter = RoundMapper.toSelectionDto(round.getId(), game, round, voters.getFirst().getId());
        assertEquals(List.of(), forVoter.getAuthorCandidates());
        assertEquals(List.of(), forVoter.getAuthorGuesses());
    }

    @Test
    void guessesAreReplacedKeptForAReloadAndDoNotTouchTheVoting() {
        everybodyAnswers();
        var deadline = round.getSelectionSubmissionEnd();
        String answer = answerOf(voters.getFirst()).getId();

        guess(Map.of(answer, voters.get(1).getId()));
        guess(Map.of(answer, voters.get(0).getId()));

        assertEquals(Map.of(answer, voters.get(0).getId()), round.getAuthorGuesses());
        var saved = RoundMapper.toSelectionDto(round.getId(), game, round, sphinx.getId()).getAuthorGuesses();
        assertEquals(1, saved.size());
        assertEquals(voters.get(0).getId(), saved.getFirst().getPlayerId());
        assertEquals(List.of(), RoundMapper.toSelectionDto(round.getId(), game, round, voters.get(0).getId()).getAuthorGuesses());
        assertEquals(deadline, round.getSelectionSubmissionEnd());
        assertEquals(4, game.getPlayersMissingSelection(round).size());

        voters.forEach(this::vote);
        assertTrue(round.isFinished());
        assertThrows(RoundError.ConflictException.class, () -> guess(Map.of()));
    }

    @Test
    void guessesAreForTheSphinxDuringTheVotingOnly() {
        assertThrows(RoundError.IllegalStateException.class, () -> guess(Map.of()));
        everybodyAnswers();

        assertThrows(RoundError.IllegalOperationException.class,
                () -> roundService.guessAuthors(round.getId(), voters.getFirst().getId(), Map.of()));
    }

    @Test
    void onceTheHostHasEndedTheGameNothingIsGuessedOrLaughedAtInTheInterruptedRound() {
        everybodyAnswers();
        gameService.endGame(game.getId(), game.getHostId());

        assertThrows(GameError.EndedException.class, () -> guess(Map.of()));
        assertThrows(GameError.EndedException.class,
                () -> laugh(voters.get(1), answerOf(voters.getFirst()).getId(), true));
    }

    @Test
    void guessesThatCannotBeRightAreRefused() {
        everybodyAnswers();
        String first = answerOf(voters.get(0)).getId();
        String second = answerOf(voters.get(1)).getId();
        String anna = voters.get(0).getId();

        for (Map<String, String> guesses : List.of(
                Map.of("unknown", anna),
                Map.of(answerOf(sphinx).getId(), anna),
                Map.of(first, sphinx.getId()),
                Map.of(first, "unknown"),
                Map.of(first, anna, second, anna))) {
            assertThrows(RoundError.InvalidGuessException.class, () -> guess(guesses), guesses::toString);
        }
        assertEquals(Map.of(), round.getAuthorGuesses());
    }
    //endregion

    //region coming back after a reload
    @Test
    void aReloadKeepsThePlayerAtTheResults() {
        everybodyVotes();

        gameService.resumeRound(game.getId(), sphinx.getId());

        assertSame(round, game.getCurrentRound());
        assertSame(round, gameService.getRoundForPlayer(game.getId(), sphinx.getId()));
    }

    @Test
    void whoComesBackAfterTheOthersContinuedEntersTheNextRound() {
        everybodyVotes();
        gameService.enterRound(game.getId(), voters.getFirst().getId());

        gameService.resumeRound(game.getId(), sphinx.getId());

        assertNotSame(round, game.getCurrentRound());
        assertTrue(game.hasActivePlayer(sphinx.getId()));
    }

    @Test
    void whoMissedTheFinishedRoundHasNoResultsToComeBackTo() {
        everybodyVotes();
        Player late = gameService.enterGame(game.getId(), "Late");

        // The others are still looking at them, so the next round is not opened yet either.
        assertThrows(RoundError.IllegalStateException.class, () -> gameService.resumeRound(game.getId(), late.getId()));
        assertSame(round, game.getCurrentRound());

        gameService.enterRound(game.getId(), sphinx.getId());
        gameService.resumeRound(game.getId(), late.getId());

        assertNotSame(round, game.getCurrentRound());
        assertTrue(game.hasActivePlayer(late.getId()));
    }

    @Test
    void comingBackToAnEndedGameIsStillRefused() {
        everybodyVotes();
        gameService.endGame(game.getId(), game.getHostId());

        assertThrows(GameError.EndedException.class, () -> gameService.resumeRound(game.getId(), sphinx.getId()));
    }
    //endregion

    //region results
    @Test
    void theResultsTellAuthorsPointsGuessesAndLaughs() {
        everybodyAnswers();
        guess(Map.of(answerOf(voters.get(0)).getId(), voters.get(1).getId(),
                answerOf(voters.get(2)).getId(), voters.get(3).getId()));
        roundService.selectProposition(round.getId(), voters.get(0).getId(), answerOf(sphinx).getId());
        roundService.selectProposition(round.getId(), voters.get(1).getId(), answerOf(voters.get(0)).getId());
        roundService.selectProposition(round.getId(), voters.get(2).getId(), answerOf(voters.get(0)).getId());
        roundService.selectProposition(round.getId(), voters.get(3).getId(), answerOf(voters.get(3)).getId());
        laugh(sphinx, answerOf(voters.get(0)).getId(), true);

        SelectionDto sphinxAnswer = result(sphinx, sphinx);
        assertTrue(sphinxAnswer.getSphinxResponse());
        assertTrue(sphinxAnswer.getOwn());
        assertEquals(1, sphinxAnswer.getAuthorPoints());
        assertEquals(1, sphinxAnswer.getSelectorPoints());
        assertNull(sphinxAnswer.getSphinxGuess());

        // This voter found the sphinx as well, which is not a point for their answer.
        SelectionDto lured = result(voters.get(0), sphinx);
        assertEquals(2, lured.getAuthorPoints());
        assertEquals(0, lured.getSelectorPoints());
        assertEquals(voters.get(1).getName(), lured.getSphinxGuess().getPlayerName());
        assertFalse(lured.getSphinxGuess().getCorrect());
        assertTrue(lured.getLaughedByMe());
        assertFalse(result(voters.get(0), voters.get(1)).getLaughedByMe());

        SelectionDto shared = result(voters.get(2), voters.get(3));
        assertEquals(2, shared.getAuthors().size());
        assertEquals(0, shared.getAuthorPoints());
        assertTrue(shared.getOwn());
        assertTrue(shared.getSphinxGuess().getCorrect(), "one of several authors is enough");
    }

    @Test
    void theResultsStillNameAPlayerWhoLeft() {
        everybodyVotes();
        Player leaver = voters.getFirst();
        gameService.leaveGame(game.getId(), leaver.getId());

        assertEquals(List.of(leaver.getName()), result(leaver, sphinx).getAuthors());
        assertTrue(result(sphinx, sphinx).getSelectors().contains(leaver.getName()));
    }
    //endregion

    private void everybodyAnswers() {
        roundService.submitProposition(round.getId(), sphinx.getId(), gaps("sphinx"));
        roundService.submitProposition(round.getId(), voters.get(0).getId(), gaps("first"));
        roundService.submitProposition(round.getId(), voters.get(1).getId(), gaps("second"));
        roundService.submitProposition(round.getId(), voters.get(2).getId(), gaps(SHARED));
        roundService.submitProposition(round.getId(), voters.get(3).getId(), gaps(SHARED));
    }

    private void everybodyVotes() {
        everybodyAnswers();
        voters.forEach(this::vote);
    }

    private void vote(Player voter) {
        roundService.selectProposition(round.getId(), voter.getId(), answerOf(sphinx).getId());
    }

    private void laugh(Player player, String propositionId, boolean laughing) {
        roundService.setLaugh(round.getId(), player.getId(), propositionId, laughing);
    }

    private void guess(Map<String, String> guesses) {
        roundService.guessAuthors(round.getId(), sphinx.getId(), guesses);
    }

    private Proposition answerOf(Player player) {
        return round.findPropositionOf(player.getId()).orElseThrow();
    }

    private int laughsAbout(Proposition answer) {
        return LaughsMapper.toDto(round).getCounts().stream()
                .filter(count -> count.getPropositionId().equals(answer.getId()))
                .findFirst().orElseThrow().getCount();
    }

    private SelectionDto result(Player author, Player viewer) {
        return ResultMapper.toRoundResults(game, round, viewer.getId()).getSelections().stream()
                .filter(selection -> selection.getPropositionId().equals(answerOf(author).getId()))
                .findFirst().orElseThrow();
    }

    private List<String> gaps(String text) {
        return Collections.nCopies(round.getPrompt().getWalters().size(), text);
    }
}
