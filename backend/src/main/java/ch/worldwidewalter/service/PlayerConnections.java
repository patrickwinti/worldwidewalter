package ch.worldwidewalter.service;

import jakarta.validation.constraints.NotNull;

/**
 * Tells who holds a live connection. {@code Player.isConnected()} does not: a player counts as
 * connected from the moment they join, also if they never open a connection.
 */
public interface PlayerConnections {

    /**
     * Whether a player currently has at least one live connection to a game.
     *
     * @param gameId   the game
     * @param playerId the player
     * @return true if they are connected to that game
     */
    boolean hasSession(@NotNull String gameId, @NotNull String playerId);
}
