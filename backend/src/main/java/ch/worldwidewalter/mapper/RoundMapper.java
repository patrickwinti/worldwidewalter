package ch.worldwidewalter.mapper;

import ch.worldwidewalter.dto.AuthorGuessDto;
import ch.worldwidewalter.dto.PlayerDto;
import ch.worldwidewalter.dto.PropositionDto;
import ch.worldwidewalter.dto.PropositionSelectionDto;
import ch.worldwidewalter.dto.RoundDto;
import ch.worldwidewalter.dto.RoundDto.NextStepEnum;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Proposition;
import ch.worldwidewalter.model.Round;
import ch.worldwidewalter.utils.InstantWrapper;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Maps a round onto the round and proposition-selection payloads of the API contract.
 */
public final class RoundMapper {

    private RoundMapper() {
    }

    /**
     * Describes the round as the given player may see it.
     *
     * @param round    the round to map
     * @param playerId id of the player the payload is for
     * @return the round payload
     */
    public static RoundDto toDto(Round round, String playerId) {
        return new RoundDto(round.getId(), round.getPrompt().getStatement(), round.getPrompt().getWalters(),
                nextStepFor(round, playerId))
                .roundNumber(round.getNumber())
                .sphinx(sphinxFor(round, playerId))
                .endOfSubmissionsInUtc(round.getPropositionSubmissionEnd())
                .submissionRemainingMs(remainingMs(round.getPropositionSubmissionEnd()));
    }

    /**
     * Lists the round's propositions in random order for the given player to pick from. The sphinx,
     * who cannot pick, gets the players to guess the authors from instead.
     *
     * @param roundId  id the round was requested under, echoed back to the client
     * @param game     the game the round belongs to
     * @param round    the round to map
     * @param playerId id of the player the payload is for
     * @return the selection payload
     */
    public static PropositionSelectionDto toSelectionDto(String roundId, Game game, Round round, String playerId) {
        boolean isSphinx = isSphinx(round, playerId);
        List<PropositionDto> propositions = new ArrayList<>(round.getPropositions()
                .stream()
                .map(proposition -> new PropositionDto(
                        proposition.getId(),
                        proposition.getGaps(),
                        proposition.getPlayerIds().size(),
                        isReadOnly(proposition, playerId, isSphinx),
                        proposition.hasSubmitter(playerId)))
                .toList());
        Collections.shuffle(propositions);

        return new PropositionSelectionDto(roundId, propositions)
                .authorCandidates(isSphinx ? authorCandidates(game, round) : List.of())
                .authorGuesses(isSphinx ? authorGuesses(round) : List.of())
                .selectionSubmissionEndInUtc(round.getSelectionSubmissionEnd())
                .selectionRemainingMs(remainingMs(round.getSelectionSubmissionEnd()));
    }

    /**
     * The other players who submitted something. Which ones is no secret, since everybody sees whom
     * the round waits for, but the order must not follow that of the propositions.
     */
    private static List<PlayerDto> authorCandidates(Game game, Round round) {
        return round.getPropositions().stream()
                .flatMap(proposition -> proposition.getPlayerIds().stream())
                .filter(id -> !round.isSphinx(id))
                .map(id -> new PlayerDto(id, game.getPlayerNameFromId(id)))
                .filter(player -> player.getPlayerName() != null)
                .sorted(Comparator.comparing(PlayerDto::getPlayerName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    private static List<AuthorGuessDto> authorGuesses(Round round) {
        return round.getAuthorGuesses().entrySet().stream()
                .map(guess -> new AuthorGuessDto(guess.getKey(), guess.getValue()))
                .toList();
    }

    /**
     * @param deadline end of a phase, or null if it has none
     * @return the milliseconds left until then, never negative, or null without a deadline
     */
    private static Long remainingMs(Instant deadline) {
        return deadline == null ? null
                : Math.max(0, Duration.between(InstantWrapper.getNow(), deadline).toMillis());
    }

    private static NextStepEnum nextStepFor(Round round, String playerId) {
        if (round.isFinished() || round.findSelectionOf(playerId).isPresent()) {
            return NextStepEnum.RESULTS;
        }
        // In the extra time only the sphinx is still asked for an answer.
        if (round.acceptsPropositions() && round.findPropositionOf(playerId).isEmpty()
                && (!round.isInExtraTime() || round.isSphinx(playerId))) {
            return NextStepEnum.PROPOSE;
        }
        return NextStepEnum.SELECT;
    }

    private static PlayerDto sphinxFor(Round round, String playerId) {
        if (round.getSphinx() == null) {
            return null;
        }
        // For security reasons only the actual sphinx learns the sphinx's id.
        String id = isSphinx(round, playerId) ? round.getSphinx().getId() : "";
        return new PlayerDto(id, round.getSphinx().getName());
    }

    private static boolean isSphinx(Round round, String playerId) {
        return round.getSphinx() != null && round.getSphinx().getId().equals(playerId);
    }

    private static boolean isReadOnly(Proposition proposition, String playerId, boolean isSphinx) {
        return isSphinx || (proposition.getPlayerIds().contains(playerId) && proposition.getPlayerIds().size() == 1);
    }
}
