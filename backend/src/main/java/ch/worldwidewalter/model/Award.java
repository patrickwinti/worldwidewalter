package ch.worldwidewalter.model;

import jakarta.annotation.Nullable;

import java.util.List;

/**
 * An award for a whole match.
 *
 * @param type    what it is awarded for
 * @param value   what the winners achieved, e.g. the number of votes; see {@link AwardType}
 * @param winners the winner, or several if they are tied
 */
public record Award(AwardType type, int value, List<Winner> winners) {

    /**
     * One winner of an award.
     *
     * @param playerNames the winning player, or all authors of the winning answer
     * @param prompt      the prompt the winning answer belongs to, null if a player won, not an answer
     * @param gaps        the winning answer, null if a player won
     */
    public record Winner(List<String> playerNames, @Nullable String prompt, @Nullable List<String> gaps) {

        /**
         * A player who wins for what they did over the whole match.
         *
         * @param playerName name of the player
         * @return the winner
         */
        public static Winner player(String playerName) {
            return new Winner(List.of(playerName), null, null);
        }
    }
}
