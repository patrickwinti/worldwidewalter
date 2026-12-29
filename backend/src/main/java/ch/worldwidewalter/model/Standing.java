package ch.worldwidewalter.model;

/**
 * A player's place in the final ranking. Holds the name rather than the id, so that the ranking
 * outlives the player leaving the game.
 *
 * @param playerName name of the player
 * @param points     points over the whole game
 */
public record Standing(String playerName, int points) {
}
