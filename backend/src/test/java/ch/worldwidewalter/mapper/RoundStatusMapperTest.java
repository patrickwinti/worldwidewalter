package ch.worldwidewalter.mapper;

import ch.worldwidewalter.dto.RoundStatusDto.PhaseEnum;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.model.Round;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static ch.worldwidewalter.TestHelper.*;
import static ch.worldwidewalter.TimeHelper.*;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RoundStatusMapperTest {

    @BeforeEach
    void setUp() {
        enableFixedClocked();
    }

    @AfterEach
    void tearDown() {
        disableFixedClocked();
    }

    @Test
    void countsTheAnswerOfAPlayerWhoLeftWithoutHidingWhoIsMissing() {
        var ctx = startRound();
        ctx.round.addProposition(createProposition(ctx.players.get(1).getId(), "a"));
        ctx.game.removePlayer(ctx.players.get(1).getId());

        var status = RoundStatusMapper.toDto(ctx.game);

        assertEquals(PhaseEnum.PROPOSITIONS, status.getPhase());
        assertEquals(1, status.getCompleted());
        assertEquals(4, status.getExpected());
        assertEquals(3, status.getWaitingFor().size());
    }

    @Test
    void tellsHowLongThePlayersCanStillEnterTheRound() {
        var ctx = startRound();
        assertEquals(true, RoundStatusMapper.toDto(ctx.game).getJoinable());

        offsetFixedClockBy(DEFAULT_PROPOSITION_DURATION.minusSeconds(1));
        assertEquals(false, RoundStatusMapper.toDto(ctx.game).getJoinable());
    }

    @Test
    void showsTheExtraTimeOnlyWhileItRuns() {
        var ctx = startRound();
        assertNull(RoundStatusMapper.toDto(ctx.game).getExtraTimeRemainingMs());

        offsetFixedClockBy(DEFAULT_PROPOSITION_DURATION.plusSeconds(15));
        var extraTime = RoundStatusMapper.toDto(ctx.game);
        assertEquals(DEFAULT_SPHINX_EXTRA_TIME.minusSeconds(15).toMillis(), extraTime.getExtraTimeRemainingMs());
        assertEquals(List.of(ctx.round.getSphinx().getName()), extraTime.getWaitingFor());

        offsetFixedClockBy(DEFAULT_PROPOSITION_DURATION.plus(DEFAULT_SPHINX_EXTRA_TIME));
        var over = RoundStatusMapper.toDto(ctx.game);
        assertNull(over.getExtraTimeRemainingMs());
        assertEquals(PhaseEnum.FINISHED, over.getPhase());
    }

    @Test
    void neverReportsNegativeProgressAfterTheSphinxLeft() {
        var ctx = startRound();
        ctx.players.forEach(player -> ctx.round.addProposition(createProposition(player.getId(), player.getName())));
        ctx.round.closePropositionPhase();
        ctx.game.removePlayer(ctx.players.get(0).getId());

        var status = RoundStatusMapper.toDto(ctx.game);

        assertEquals(PhaseEnum.SELECTIONS, status.getPhase());
        assertEquals(0, status.getCompleted());
        assertEquals(3, status.getExpected());
        assertEquals(3, status.getWaitingFor().size());
    }

    @Test
    void namesTheOutstandingVotersWhenAPlayerWithoutAnAnswerIsPresentDuringTheVote() {
        var ctx = startRound();
        ctx.answer(0, 1, 2);
        ctx.round.closePropositionPhase();
        ctx.vote(1);

        var status = RoundStatusMapper.toDto(ctx.game);

        assertEquals(PhaseEnum.SELECTIONS, status.getPhase());
        assertEquals(1, status.getCompleted());
        assertEquals(3, status.getExpected());
        assertEquals(Set.of("Cleo", "Dave"), Set.copyOf(status.getWaitingFor()));
    }

    @Test
    void waitsForNobodyWhenAPlayerWithoutAnAnswerIsPresentAfterTheRound() {
        var ctx = startRound();
        ctx.answer(0, 1, 2);
        ctx.round.closePropositionPhase();
        ctx.vote(1, 2);
        ctx.round.closeSelectionPhase();

        assertFinishedWithTwoVotes(ctx);
    }

    @Test
    void waitsForVotesOnceTheTimeToAnswerIsUp() {
        var ctx = startRound();
        ctx.answer(0, 1);

        offsetFixedClockBy(DEFAULT_PROPOSITION_DURATION);
        var status = RoundStatusMapper.toDto(ctx.game);

        assertEquals(PhaseEnum.SELECTIONS, status.getPhase());
        assertEquals(0, status.getCompleted());
        assertEquals(3, status.getExpected());
        assertEquals(Set.of("Ben", "Cleo", "Dave"), Set.copyOf(status.getWaitingFor()));
    }

    @Test
    void waitsForNobodyOnceTheTimeToVoteIsUp() {
        var ctx = startRound();
        ctx.answer(0, 1, 2, 3);
        ctx.round.closePropositionPhase();
        ctx.vote(1, 2);

        offsetFixedClockBy(DEFAULT_SUBMISSION_DURATION);

        assertFinishedWithTwoVotes(ctx);
    }

    private static void assertFinishedWithTwoVotes(Context ctx) {
        var status = RoundStatusMapper.toDto(ctx.game);

        assertEquals(PhaseEnum.FINISHED, status.getPhase());
        assertEquals(2, status.getCompleted());
        assertEquals(2, status.getExpected());
        assertEquals(List.of(), status.getWaitingFor());
    }

    private record Context(Game game, Round round, List<Player> players) {
        /** Submits a proposition for each of the players at the given positions. */
        void answer(int... positions) {
            for (int position : positions) {
                var player = players.get(position);
                round.addProposition(createProposition(player.getId(), player.getName()));
            }
        }

        /** Lets the players at the given positions select the sphinx's proposition. */
        void vote(int... positions) {
            for (int position : positions) {
                round.addSelection(players.get(position).getId(), round.getSphinxAnswer().orElseThrow().getId());
            }
        }
    }

    /** A running round of four players, the first of them being the sphinx. */
    private static Context startRound() {
        var game = createGame();
        var round = createRound();
        game.addRound(round);
        var players = Stream.of("Anna", "Ben", "Cleo", "Dave").map(name -> createPlayer(name)).toList();
        players.forEach(player -> {
            game.registerPlayer(player);
            game.moveToActivePlayers(player);
        });
        round.setSphinx(players.get(0));
        return new Context(game, round, players);
    }
}
