package ch.worldwidewalter.mapper;

import ch.worldwidewalter.dto.PlayerDto;
import ch.worldwidewalter.dto.PropositionDto;
import ch.worldwidewalter.dto.PropositionSelectionDto;
import ch.worldwidewalter.dto.RoundDto;
import ch.worldwidewalter.dto.RoundDto.NextStepEnum;
import ch.worldwidewalter.model.Proposition;
import ch.worldwidewalter.model.Round;
import ch.worldwidewalter.utils.InstantWrapper;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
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
     * Lists the round's propositions in random order for the given player to pick from.
     *
     * @param roundId  id the round was requested under, echoed back to the client
     * @param round    the round to map
     * @param playerId id of the player the payload is for
     * @return the selection payload
     */
    public static PropositionSelectionDto toSelectionDto(String roundId, Round round, String playerId) {
        boolean isSphinx = isSphinx(round, playerId);
        List<PropositionDto> propositions = new ArrayList<>(round.getPropositions()
                .stream()
                .map(proposition -> new PropositionDto(
                        proposition.getId(),
                        proposition.getGaps(),
                        proposition.getPlayerIds().size(),
                        isReadOnly(proposition, playerId, isSphinx)))
                .toList());
        Collections.shuffle(propositions);

        return new PropositionSelectionDto(roundId, propositions)
                .selectionSubmissionEndInUtc(round.getSelectionSubmissionEnd())
                .selectionRemainingMs(remainingMs(round.getSelectionSubmissionEnd()));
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
        if (round.acceptsPropositions() && round.findPropositionOf(playerId).isEmpty()) {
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
