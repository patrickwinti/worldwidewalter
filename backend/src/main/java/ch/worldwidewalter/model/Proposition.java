package ch.worldwidewalter.model;

import jakarta.validation.constraints.NotNull;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.ToString;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Model class for the proposition sent by players. Several players may have had the same idea,
 * each in their own spelling.
 */
@ToString
@EqualsAndHashCode
public class Proposition {
    /** The spelling most of the authors used; alphabetical order only settles a tie. */
    private static final Comparator<Map.Entry<List<String>, Long>> BY_FREQUENCY =
            Map.Entry.<List<String>, Long>comparingByValue().reversed()
                    .thenComparing(entry -> String.join("\n", entry.getKey()));

    @Getter
    @NotNull
    private final String id;
    /** The answer as each of its authors typed it. Copy-on-write like the player ids. */
    private final List<List<String>> spellings;
    /** Copy-on-write, because it is read without the lock that guards changes; see Round. */
    @Getter
    private final List<String> playerIds = new CopyOnWriteArrayList<>();
    /** Ids of the players who laughed about this answer once the round was over. */
    @Getter
    private final Set<String> laughs = ConcurrentHashMap.newKeySet();

    /**
     * @param id   identifies the proposition
     * @param gaps the answer as its first author typed it
     */
    public Proposition(String id, List<String> gaps) {
        this.id = id;
        this.spellings = new CopyOnWriteArrayList<>(List.of(gaps));
    }

    /**
     * Adds player that submitted the given proposition.
     * Players that submitted duplicates of the prompt
     * will be added to the player IDs.
     * <p>
     * Submitting the same proposition twice (e.g. a retry, or a submission that races the
     * expiring round timer) does not count the player twice.
     *
     * @param playerId player identifier
     */
    public void submittedBy(final String playerId) {
        if (!playerIds.contains(playerId)) {
            playerIds.add(playerId);
        }
    }

    /**
     * Adds another author who had the same idea, in their own spelling.
     *
     * @param playerId player identifier
     * @param gaps     the answer as this player typed it
     */
    public void submittedBy(final String playerId, final List<String> gaps) {
        if (!playerIds.contains(playerId)) {
            spellings.add(gaps);
        }
        submittedBy(playerId);
    }

    /**
     * The answer to show to everybody. If its authors spelled it differently, one spelling is picked
     * from what they typed alone. It depends neither on who the authors are nor on who was first:
     * otherwise a player who sees that it is not their own could draw conclusions about the sphinx.
     *
     * @return one entry per gap, exactly as one of the authors typed it
     */
    public List<String> getGaps() {
        return spellings.stream()
                .collect(Collectors.groupingBy(Function.identity(), Collectors.counting()))
                .entrySet().stream()
                .min(BY_FREQUENCY)
                .map(Map.Entry::getKey)
                .orElseThrow();
    }

    /**
     * Checks if the given answer is a duplicate of this proposition: gap by gap the same apart from
     * its spelling, see {@link Answer}.
     *
     * @param otherGaps the answer to compare with
     * @param language  language of the game
     * @return true if it is the same as what every author of this proposition typed. All of them,
     * because "Ex" fits "der Ex" as well as "die Ex", which are different.
     */
    public boolean hasSameGaps(List<String> otherGaps, Language language) {
        return spellings.stream().allMatch(gaps -> isSameAnswer(gaps, otherGaps, language));
    }

    private static boolean isSameAnswer(List<String> gaps, List<String> otherGaps, Language language) {
        return otherGaps.size() == gaps.size()
                && IntStream.range(0, gaps.size())
                .allMatch(i -> Answer.of(gaps.get(i), language).isSameAs(Answer.of(otherGaps.get(i), language)));
    }

    /**
     * Checks if a given player submitted the current proposition.
     * @param playerId player identifier
     * @return true if the player submitted the proposition, false otherwise.
     */
    public boolean hasSubmitter(final String playerId) {
        return playerIds.contains(playerId);
    }

    /**
     * Checks if the current proposition has duplicates.
     * @return true if the proposition has duplicates, false otherwise.
     */
    public boolean hasDuplicates() {
        return playerIds.size() > 1;
    }

}
