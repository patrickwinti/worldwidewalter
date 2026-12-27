package ch.worldwidewalter.service;

import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * All exceptions related to propositions
 */
public abstract class PropositionError extends RuntimeException {
    private PropositionError(String message) {
        super(message);
    }

    /**
     * Proposition ID passed has not been found
     */
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public static class NotFoundException extends PropositionError {
        /**
         * Constructor for exception with message
         *
         * @param proposition proposition for clarification in the exception
         */
        public NotFoundException(@NotNull String proposition) {
            super(String.format("Proposition with ID = %s could not be found", proposition));
        }
    }

    /**
     * The submitted gaps do not fit the round's prompt: their number differs from the prompt's
     * walters, or every one of them is blank. Length and non-null are already enforced by Bean
     * Validation on the request body (from api/); this covers what only the round knows.
     */
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public static class InvalidException extends PropositionError {
        /**
         * Constructor for exception with message
         *
         * @param reason why the proposition was rejected, for clarification in the exception
         */
        public InvalidException(@NotNull String reason) {
            super(String.format("Invalid proposition: %s", reason));
        }
    }
}
