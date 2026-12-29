package ch.worldwidewalter.service;

import ch.worldwidewalter.model.Award;
import ch.worldwidewalter.model.Award.Winner;
import ch.worldwidewalter.model.AwardType;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.model.Proposition;
import ch.worldwidewalter.model.Round;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
class AwardServiceImpl implements AwardService {
    /** After a single round, the awards for players would only repeat its result. */
    private static final int MIN_ROUNDS_FOR_PLAYER_AWARDS = 2;
    /** Votes lured, Sphinx answers found, or laughs: once is luck. */
    private static final int MIN_COUNT = 2;
    /** Votes a Sphinx must have been up against before their share means anything. */
    private static final int MIN_VOTES_FOR_SPHINX = 2;
    /** A Sphinx whom most voters missed is not predictable, even if the others were missed more. */
    private static final int MIN_PREDICTABLE_PERCENT = 50;
    /** "Most predictable" needs somebody to compare with. */
    private static final int MIN_SPHINXES_TO_COMPARE = 2;
    /** With more winners than this, an award no longer singles anybody out. */
    private static final int MAX_WINNERS = 3;

    @Override
    public List<Award> getAwards(Game game) {
        List<Round> rounds = game.getFinishedRounds();
        Map<String, String> names = game.getAllPlayers()
                .collect(Collectors.toMap(Player::getId, Player::getName, (first, second) -> first));
        List<Award> awards = new ArrayList<>();
        if (rounds.size() >= MIN_ROUNDS_FOR_PLAYER_AWARDS) {
            playerAward(AwardType.BEST_BLUFFER, votesLured(rounds), MIN_COUNT, names).ifPresent(awards::add);
            playerAward(AwardType.BEST_SPHINX_READER, sphinxAnswersFound(rounds), MIN_COUNT, names).ifPresent(awards::add);
            mostPredictableSphinx(rounds, names).ifPresent(awards::add);
        }
        funniestAnswer(rounds, names).ifPresent(awards::add);
        return List.copyOf(awards);
    }

    private static Map<String, Integer> votesLured(List<Round> rounds) {
        Map<String, Integer> votes = new HashMap<>();
        for (Round round : rounds) {
            round.getPropositions().stream()
                    .filter(proposition -> !proposition.hasDuplicates() && !round.isSphinxAnswer(proposition))
                    .forEach(proposition -> votes.merge(proposition.getPlayerIds().getFirst(),
                            round.getSelectorsOf(proposition).size(), Integer::sum));
        }
        return votes;
    }

    private static Map<String, Integer> sphinxAnswersFound(List<Round> rounds) {
        Map<String, Integer> found = new HashMap<>();
        for (Round round : rounds) {
            round.getSphinxAnswer().ifPresent(answer ->
                    round.getSelectorsOf(answer).forEach(playerId -> found.merge(playerId, 1, Integer::sum)));
        }
        return found;
    }

    private static Optional<Award> mostPredictableSphinx(List<Round> rounds, Map<String, String> names) {
        Map<String, Integer> votes = new HashMap<>();
        Map<String, Integer> hits = new HashMap<>();
        for (Round round : rounds) {
            Player sphinx = round.getSphinx();
            Optional<Proposition> answer = round.getSphinxAnswer();
            if (sphinx == null || answer.isEmpty()) {
                continue;
            }
            votes.merge(sphinx.getId(), round.getNumberOfSelectionsSubmitted(), Integer::sum);
            hits.merge(sphinx.getId(), round.getSelectorsOf(answer.get()).size(), Integer::sum);
        }
        votes.values().removeIf(count -> count < MIN_VOTES_FOR_SPHINX);
        if (votes.size() < MIN_SPHINXES_TO_COMPARE) {
            return Optional.empty();
        }
        Map<String, Integer> percent = new HashMap<>();
        votes.forEach((playerId, count) ->
                percent.put(playerId, Math.round(100f * hits.getOrDefault(playerId, 0) / count)));
        return playerAward(AwardType.MOST_PREDICTABLE_SPHINX, percent, MIN_PREDICTABLE_PERCENT, names);
    }

    private static Optional<Award> funniestAnswer(List<Round> rounds, Map<String, String> names) {
        return award(AwardType.FUNNIEST_ANSWER,
                rounds.stream().flatMap(round -> round.getPropositions().stream()
                        .map(proposition -> new Candidate(proposition.getLaughs().size(), new Winner(
                                namesOf(proposition.getPlayerIds(), names),
                                round.getPrompt().getStatement(),
                                proposition.getGaps())))),
                MIN_COUNT);
    }

    private static Optional<Award> playerAward(AwardType type, Map<String, Integer> valuePerPlayer, int minimum,
                                               Map<String, String> names) {
        return award(type,
                valuePerPlayer.entrySet().stream()
                        .filter(entry -> names.containsKey(entry.getKey()))
                        .map(entry -> new Candidate(entry.getValue(), Winner.player(names.get(entry.getKey()))))
                        // The map has no order of its own, but tied winners should not swap places.
                        .sorted((a, b) -> a.winner().playerNames().getFirst().compareTo(b.winner().playerNames().getFirst())),
                minimum);
    }

    /**
     * Gives the award to all candidates with the highest value, unless that is below the minimum or
     * there are too many of them.
     */
    private static Optional<Award> award(AwardType type, Stream<Candidate> candidates, int minimum) {
        List<Candidate> eligible = candidates
                .filter(candidate -> !candidate.winner().playerNames().isEmpty())
                .toList();
        int best = eligible.stream().mapToInt(Candidate::value).max().orElse(0);
        List<Winner> winners = eligible.stream()
                .filter(candidate -> candidate.value() == best)
                .map(Candidate::winner)
                .toList();
        if (best < minimum || winners.size() > MAX_WINNERS) {
            return Optional.empty();
        }
        return Optional.of(new Award(type, best, winners));
    }

    private static List<String> namesOf(List<String> playerIds, Map<String, String> names) {
        return playerIds.stream().map(names::get).filter(Objects::nonNull).toList();
    }

    private record Candidate(int value, Winner winner) {
    }
}
