package ch.worldwidewalter.service;

import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * All exceptions related to players
 */
public abstract class PlayerError extends RuntimeException {
    private PlayerError(String message) {
        super(message);
    }

    /**
     * Player ID passed has not been found
     */
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public static class NotFoundException extends PlayerError {
        /**
         * Constructor for exception with message
         *
         * @param playerId playerId for clarification in the exception
         */
        public NotFoundException(@NotNull String playerId) {
            super(String.format("Player with ID = %s could not be found", playerId));
        }
    }

    /**
     * The presented player token does not belong to a player of the game, or not to the player
     * the request names. Deliberately says nothing about the token itself, so it never ends up
     * in a log or a response.
     */
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public static class InvalidTokenException extends PlayerError {
        public InvalidTokenException() {
            super("Player token is not valid for this request");
        }
    }
}
