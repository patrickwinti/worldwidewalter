package ch.worldwidewalter.service;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/**
 * All exceptions related to the prompts players write themselves. The messages never contain the
 * text of a prompt.
 */
public abstract class CustomPromptError extends RuntimeException {
    private CustomPromptError(String message) {
        super(message);
    }

    /**
     * The text cannot be played as a prompt. Its length is already enforced by Bean Validation on
     * the request body (from api/).
     */
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public static class InvalidException extends CustomPromptError {
        /**
         * @param reason why the prompt was rejected
         */
        public InvalidException(String reason) {
            super(String.format("Invalid prompt: %s", reason));
        }
    }

    /**
     * The same prompt is already waiting to be played.
     */
    @ResponseStatus(HttpStatus.UNPROCESSABLE_ENTITY)
    public static class DuplicateException extends CustomPromptError {
        public DuplicateException() {
            super("The prompt has already been added");
        }
    }

    /**
     * The player or the game has as many prompts waiting to be played as allowed.
     */
    @ResponseStatus(HttpStatus.CONFLICT)
    public static class LimitReachedException extends CustomPromptError {
        public LimitReachedException() {
            super("No more prompts can be added");
        }
    }

    /**
     * Prompts can only be changed in the lobby.
     */
    @ResponseStatus(HttpStatus.CONFLICT)
    public static class NotInLobbyException extends CustomPromptError {
        public NotInLobbyException() {
            super("The game is not in the lobby");
        }
    }

    /**
     * The player has no such prompt waiting to be played.
     */
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public static class NotFoundException extends CustomPromptError {
        public NotFoundException() {
            super("Prompt could not be found");
        }
    }
}
