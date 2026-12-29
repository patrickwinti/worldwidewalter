package ch.worldwidewalter.mapper;

import ch.worldwidewalter.dto.LaughCountDto;
import ch.worldwidewalter.dto.LaughsDto;
import ch.worldwidewalter.model.Round;

/**
 * Maps the laughs of a round onto the payload shared by the REST API and the WebSocket topic.
 */
public final class LaughsMapper {

    private LaughsMapper() {
    }

    /**
     * Counts the laughs per proposition. To be used for finished rounds only.
     *
     * @param round the round to map
     * @return the counts, without telling who laughed
     */
    public static LaughsDto toDto(Round round) {
        // Read before the counts: a laugh arriving in between then makes them newer than the
        // revision says, which its own broadcast sets right. The other way round, a client would
        // take the outdated counts for the newest ones.
        int revision = round.getLaughRevision();
        return new LaughsDto(round.getId(), revision, round.getPropositions().stream()
                .map(proposition -> new LaughCountDto(proposition.getId(), proposition.getLaughs().size()))
                .toList());
    }
}
