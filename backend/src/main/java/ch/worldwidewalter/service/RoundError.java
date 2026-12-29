package ch.worldwidewalter.service;

import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * All exceptions related to round  and round state
 */
public abstract class RoundError extends RuntimeException {
    private RoundError(String message) {
        super(message);
    }

    /**
     * Round ID passed has not been found
     */
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public static class NotFoundException extends RoundError {
        /**
         * Constructor for exception with message
         *
         * @param roundId roundId for clarification in the exception
         */
        public NotFoundException(@NotNull String roundId) {
            super(String.format("Round with ID = %s could not be found", roundId));
        }
    }

    /**
     * Round has not enough players os is currently running
     */
    @ResponseStatus(HttpStatus.TOO_EARLY)
    public static class IllegalStateException extends RoundError {
        public IllegalStateException() {
            super("Round has not enough players or is currently running");
        }
    }
    
    /**
     * Operation is not allowed. E.g. Sphinx cannot select a proposition.
     */
    @ResponseStatus(HttpStatus.FORBIDDEN)
    public static class IllegalOperationException extends RoundError {
        public IllegalOperationException() {
            super("This operation is forbidden.");
        }
    }

    /**
     * The sphinx's guesses do not fit the round, e.g. they name a player who wrote nothing.
     */
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public static class InvalidGuessException extends RoundError {
        /**
         * Constructor for exception with message
         *
         * @param reason why the guesses were rejected
         */
        public InvalidGuessException(@NotNull String reason) {
            super(String.format("Invalid guess: %s", reason));
        }
    }

    /**
     * The submission contradicts the state of the round and waiting will not change that: the
     * phase it belongs to is over, or the player already submitted something different.
     * <p>
     * Deliberately not {@link HttpStatus#TOO_EARLY}: the frontend keeps retrying a 425 as
     * "waiting for players", which would never end for a submission that can no longer succeed.
     */
    @ResponseStatus(HttpStatus.CONFLICT)
    public static class ConflictException extends RoundError {
        /**
         * Constructor for exception with message
         *
         * @param reason why the submission was rejected
         */
        public ConflictException(@NotNull String reason) {
            super(reason);
        }
    }
}
