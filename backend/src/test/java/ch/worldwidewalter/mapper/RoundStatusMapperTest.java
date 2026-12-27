package ch.worldwidewalter.mapper;

import ch.worldwidewalter.dto.RoundStatusDto.PhaseEnum;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.model.Round;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Stream;

import static ch.worldwidewalter.TestHelper.*;
import static org.junit.jupiter.api.Assertions.assertEquals;

class RoundStatusMapperTest {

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

    private record Context(Game game, Round round, List<Player> players) {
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
