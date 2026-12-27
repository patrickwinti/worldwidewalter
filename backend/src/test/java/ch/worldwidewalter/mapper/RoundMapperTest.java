package ch.worldwidewalter.mapper;

import ch.worldwidewalter.dto.RoundDto.NextStepEnum;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.model.Round;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static ch.worldwidewalter.TestHelper.*;
import static ch.worldwidewalter.TimeHelper.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

class RoundMapperTest {
    private final Player player = createPlayer("Anna");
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

    private NextStepEnum nextStep() {
        return RoundMapper.toDto(round, player.getId()).getNextStep();
    }
}
