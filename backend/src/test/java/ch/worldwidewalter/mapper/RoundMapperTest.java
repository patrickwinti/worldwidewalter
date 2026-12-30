package ch.worldwidewalter.mapper;

import ch.worldwidewalter.dto.RoundDto.NextStepEnum;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.model.Round;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static ch.worldwidewalter.TestHelper.*;
import static ch.worldwidewalter.TimeHelper.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RoundMapperTest {
    private Player player = createPlayer("Anna");
    private Round round;

    @BeforeEach
    void setUp() {
        enableFixedClocked();
        round = createRound();
        round.setSphinx(createPlayer("Ben"));
    }

    @AfterEach
    void tearDown() {
        disableFixedClocked();
    }

    @Test
    void nextStepFollowsWhatThePlayerHasAlreadyDone() {
        assertEquals(NextStepEnum.PROPOSE, nextStep());

        round.addProposition(createProposition(player.getId(), "a"));
        assertEquals(NextStepEnum.SELECT, nextStep(), "an answer is given only once");

        round.closePropositionPhase();
        assertEquals(NextStepEnum.SELECT, nextStep());

        round.addSelection(player.getId(), "any");
        assertEquals(NextStepEnum.RESULTS, nextStep());
    }

    @Test
    void nextStepFollowsTheTimersForAPlayerWhoDidNothing() {
        offsetFixedClockBy(DEFAULT_PROPOSITION_DURATION);
        assertEquals(NextStepEnum.SELECT, nextStep());

        offsetFixedClockBy(DEFAULT_PROPOSITION_DURATION.plus(DEFAULT_SUBMISSION_DURATION));
        assertEquals(NextStepEnum.RESULTS, nextStep());
    }

    @Test
    void onlyTheSphinxIsAskedForAnAnswerInTheExtraTime() {
        offsetFixedClockBy(DEFAULT_PROPOSITION_DURATION);
        assertEquals(NextStepEnum.SELECT, nextStep());
        assertEquals(DEFAULT_SPHINX_EXTRA_TIME.toMillis(), submissionRemainingMs());

        player = round.getSphinx();
        assertEquals(NextStepEnum.PROPOSE, nextStep());

        offsetFixedClockBy(DEFAULT_PROPOSITION_DURATION.plus(DEFAULT_SPHINX_EXTRA_TIME));
        assertEquals(NextStepEnum.RESULTS, nextStep(), "without an answer there is no vote");
    }

    @Test
    void sendsTheTimeLeftOfEachPhase() {
        assertEquals(DEFAULT_PROPOSITION_DURATION.toMillis(), submissionRemainingMs());

        offsetFixedClockBy(Duration.ofMillis(1500));
        assertEquals(DEFAULT_PROPOSITION_DURATION.toMillis() - 1500, submissionRemainingMs());

        round.addProposition(createProposition(round.getSphinx().getId(), "a"));
        round.closePropositionPhase();
        assertEquals(0, submissionRemainingMs());
        assertEquals(DEFAULT_SUBMISSION_DURATION.toMillis(), selectionRemainingMs());
    }

    @Test
    void timeLeftIsNeverNegative() {
        offsetFixedClockBy(DEFAULT_PROPOSITION_DURATION.plus(DEFAULT_SUBMISSION_DURATION).plusSeconds(5));

        assertEquals(0, submissionRemainingMs());
        assertEquals(0, selectionRemainingMs());
    }

    @Test
    void sendsNoTimeLeftBeforeTheRoundHasADeadline() {
        round = createRound();

        assertNull(submissionRemainingMs());
        assertNull(selectionRemainingMs());
    }

    private Long submissionRemainingMs() {
        return RoundMapper.toDto(round, player.getId()).getSubmissionRemainingMs();
    }

    private Long selectionRemainingMs() {
        return RoundMapper.toSelectionDto(round.getId(), createGame(), round, player.getId()).getSelectionRemainingMs();
    }

    private NextStepEnum nextStep() {
        return RoundMapper.toDto(round, player.getId()).getNextStep();
    }
}
