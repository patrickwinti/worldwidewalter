package ch.worldwidewalter.controller;

import ch.worldwidewalter.service.GameError;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.Duration;
import java.util.logging.Logger;

/**
 * Turns a full server into {@code 503 Service Unavailable} with a {@code Retry-After} header.
 * {@code @ResponseStatus} on the exception alone cannot set a header, and the header tells
 * clients (and the frontend's message) that this is a temporary condition, not an error.
 */
@RestControllerAdvice
public class CapacityExceptionHandler {
    /** Games are freed by idle cleanup, so asking again within a minute rarely helps. */
    static final Duration RETRY_AFTER = Duration.ofMinutes(1);
    private static final Logger LOGGER = Logger.getLogger(CapacityExceptionHandler.class.getSimpleName());

    /**
     * @param exception the refusal from the service layer
     * @return 503 with {@code Retry-After} and no body
     */
    @ExceptionHandler(GameError.TooManyOpenGamesException.class)
    public ResponseEntity<Void> handleTooManyOpenGames(GameError.TooManyOpenGamesException exception) {
        LOGGER.warning(exception.getMessage());
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .header(HttpHeaders.RETRY_AFTER, Long.toString(RETRY_AFTER.toSeconds()))
                .build();
    }
}
