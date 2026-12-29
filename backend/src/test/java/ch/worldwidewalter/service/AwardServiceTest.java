package ch.worldwidewalter.service;

import ch.worldwidewalter.model.Award;
import ch.worldwidewalter.model.Award.Winner;
import ch.worldwidewalter.model.AwardType;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Language;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.model.Proposition;
import ch.worldwidewalter.model.Round;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static ch.worldwidewalter.TestHelper.*;
import static ch.worldwidewalter.TimeHelper.*;
import static org.junit.jupiter.api.Assertions.*;

class AwardServiceTest {
    private final AwardService awardService = new AwardServiceImpl();
    private final Game game = createGame();
    private final Player anna = join("Anna");
    private final Player ben = join("Ben");
    private final Player cleo = join("Cleo");
    private final Player dora = join("Dora");

    @BeforeEach
    void setUp() {
        enableFixedClocked();
    }

    @AfterEach
    void tearDown() {
        disableFixedClocked();
    }

    @Test
    void aMatchWithoutRoundsHasNoAwards() {
        assertEquals(List.of(), awardService.getAwards(game));
    }

    @Test
    void theBestBlufferLuredTheMostVotes() {
        // Anna gets 3 votes as a bluffer, Ben 1. Those for Cleo's answer as the sphinx are no bluff.
        finish(round(cleo, answer(cleo, "c"), answer(anna, "a"), answer(ben, "b")),
                vote(ben, "a"), vote(dora, "a"), vote(anna, "b"));
        finish(round(cleo, answer(cleo, "c"), answer(anna, "a")),
                vote(ben, "a"), vote(dora, "c"), vote(anna, "c"));

        assertAward(AwardType.BEST_BLUFFER, 3, "Anna");
    }

    @Test
    void votesForAnAnswerOfSeveralAuthorsAreNoBluff() {
        for (int i = 0; i < 2; i++) {
            finish(round(cleo, answer(cleo, "c"), answer(anna, "same"), answer(ben, "same")),
                    vote(ben, "same"), vote(anna, "same"), vote(dora, "same"));
        }

        assertNoAward(AwardType.BEST_BLUFFER);
    }

    @Test
    void theBestReaderFoundTheSphinxMostOften() {
        finish(round(cleo, answer(cleo, "c"), answer(anna, "a")), vote(ben, "c"), vote(anna, "c"));
        finish(round(dora, answer(dora, "d"), answer(anna, "a")), vote(ben, "d"), vote(cleo, "a"));

        assertAward(AwardType.BEST_SPHINX_READER, 2, "Ben");
    }

    @Test
    void theMostPredictableSphinxIsFoundByTheLargestShareNotTheLargestNumber() {
        // Cleo is found by 3 of 6 votes, Dora by 2 of 2.
        finish(round(cleo, answer(cleo, "c"), answer(anna, "a")), vote(ben, "c"), vote(anna, "c"), vote(dora, "a"));
        finish(round(cleo, answer(cleo, "c"), answer(anna, "a")), vote(ben, "c"), vote(cleo, "a"), vote(dora, "a"));
        finish(round(dora, answer(dora, "d"), answer(anna, "a")), vote(ben, "d"), vote(cleo, "d"));

        assertAward(AwardType.MOST_PREDICTABLE_SPHINX, 100, "Dora");
    }

    @Test
    void aSphinxFoundByFewIsNotPredictable() {
        finish(round(cleo, answer(cleo, "c"), answer(anna, "a")), vote(ben, "a"), vote(anna, "c"), vote(dora, "a"));
        finish(round(dora, answer(dora, "d"), answer(anna, "a")), vote(ben, "a"), vote(cleo, "a"));

        assertNoAward(AwardType.MOST_PREDICTABLE_SPHINX);
    }

    @Test
    void theOnlySphinxWithAnAnswerCannotBeCompared() {
        finish(round(cleo, answer(cleo, "c"), answer(anna, "a")), vote(ben, "c"), vote(anna, "c"));
        finish(round(dora, answer(anna, "a"), answer(ben, "b")), vote(cleo, "a"), vote(anna, "b"));

        assertNoAward(AwardType.MOST_PREDICTABLE_SPHINX);
    }

    @Test
    void aSingleRoundIsTooLittleForPlayersButNotForAFunnyAnswer() {
        Round round = finish(round(cleo, answer(cleo, "c"), answer(anna, "a")), vote(ben, "a"), vote(dora, "a"));
        laugh(round, "a", ben, dora);

        List<Award> awards = awardService.getAwards(game);

        assertEquals(List.of(new Award(AwardType.FUNNIEST_ANSWER, 2,
                List.of(new Winner(List.of("Anna"), round.getPrompt().getStatement(), List.of("a"))))), awards);
    }

    @Test
    void theFunniestAnswerCanBeTheSphinxsAndHaveSeveralAuthors() {
        Round round = finish(round(cleo, answer(cleo, "same"), answer(anna, "same"), answer(ben, "b")), vote(dora, "b"));
        laugh(round, "same", ben, dora);
        laugh(round, "b", anna);

        assertEquals(List.of("Cleo", "Anna"), award(AwardType.FUNNIEST_ANSWER).orElseThrow().winners().getFirst().playerNames());
    }

    @Test
    void oneLaughIsNotEnough() {
        laugh(finish(round(cleo, answer(cleo, "c"), answer(anna, "a")), vote(ben, "a")), "a", ben);

        assertNoAward(AwardType.FUNNIEST_ANSWER);
    }

    @Test
    void tiedWinnersShareAnAwardInAStableOrder() {
        for (int i = 0; i < 2; i++) {
            finish(round(cleo, answer(cleo, "c"), answer(anna, "a"), answer(ben, "b")), vote(ben, "a"), vote(anna, "b"));
        }

        assertAward(AwardType.BEST_BLUFFER, 2, "Anna", "Ben");
    }

    @Test
    void anAwardWonByNearlyEverybodyIsLeftOut() {
        Player emil = join("Emil");
        for (int i = 0; i < 2; i++) {
            finish(round(emil, answer(emil, "e"), answer(anna, "a")),
                    vote(anna, "e"), vote(ben, "e"), vote(cleo, "e"), vote(dora, "e"));
        }

        assertNoAward(AwardType.BEST_SPHINX_READER);
    }

    @Test
    void aPlayerWhoLeftCannotWinButTheirVotesCount() {
        for (int i = 0; i < 2; i++) {
            finish(round(cleo, answer(cleo, "c"), answer(anna, "a"), answer(dora, "d")),
                    vote(ben, "a"), vote(dora, "a"), vote(anna, "d"));
        }
        game.removePlayer(anna.getId());

        assertAward(AwardType.BEST_BLUFFER, 2, "Dora");
        game.removePlayer(ben.getId());
        assertAward(AwardType.BEST_BLUFFER, 2, "Dora");
    }

    @Test
    void aRunningRoundDoesNotCountNotEvenOnceTheGameEndedAndItsTimeIsUp() {
        Round round = round(cleo, answer(cleo, "c"), answer(anna, "a"));
        round.closePropositionPhase();
        laugh(round, "a", ben, dora);
        assertNoAward(AwardType.FUNNIEST_ANSWER);

        game.markEnded();
        offsetFixedClockBy(DEFAULT_SUBMISSION_DURATION.plusSeconds(1));

        assertNoAward(AwardType.FUNNIEST_ANSWER);
    }

    @Test
    void aRestartDropsTheAwards() {
        laugh(finish(round(cleo, answer(cleo, "c"), answer(anna, "a")), vote(ben, "a")), "a", ben, dora);
        assertTrue(award(AwardType.FUNNIEST_ANSWER).isPresent());

        game.restart();

        assertEquals(List.of(), awardService.getAwards(game));
    }

    private record Answer(Player player, String gap) {
    }

    private static Answer answer(Player player, String gap) {
        return new Answer(player, gap);
    }

    private static Answer vote(Player player, String gap) {
        return new Answer(player, gap);
    }

    private Player join(String name) {
        Player player = createPlayer(name);
        game.registerPlayer(player);
        return player;
    }

    private Round round(Player sphinx, Answer... answers) {
        Round round = createRound();
        round.setSphinx(sphinx);
        for (Answer answer : answers) {
            find(round, answer.gap()).ifPresentOrElse(
                    proposition -> proposition.submittedBy(answer.player().getId()),
                    () -> round.addProposition(createProposition(answer.player().getId(), answer.gap())));
        }
        game.addRound(round);
        return round;
    }

    private static Round finish(Round round, Answer... votes) {
        round.closePropositionPhase();
        Arrays.stream(votes).forEach(vote ->
                round.addSelection(vote.player().getId(), find(round, vote.gap()).orElseThrow().getId()));
        round.closeSelectionPhase();
        return round;
    }

    private static void laugh(Round round, String gap, Player... players) {
        Arrays.stream(players).forEach(player ->
                round.setLaugh(player.getId(), find(round, gap).orElseThrow(), true));
    }

    private static Optional<Proposition> find(Round round, String gap) {
        return round.getPropositions().stream().filter(proposition -> proposition.hasSameGaps(List.of(gap), Language.EN)).findFirst();
    }

    private Optional<Award> award(AwardType type) {
        return awardService.getAwards(game).stream().filter(award -> award.type() == type).findFirst();
    }

    private void assertAward(AwardType type, int value, String... winners) {
        assertEquals(new Award(type, value, Arrays.stream(winners).map(Winner::player).toList()), award(type).orElseThrow());
    }

    private void assertNoAward(AwardType type) {
        assertEquals(Optional.empty(), award(type));
    }
}
