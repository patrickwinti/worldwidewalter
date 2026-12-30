package ch.worldwidewalter.controller;

import ch.worldwidewalter.api.RoundControllerApi;
import ch.worldwidewalter.dto.AuthorGuessDto;
import ch.worldwidewalter.dto.AuthorGuessesDto;
import ch.worldwidewalter.dto.LaughsDto;
import ch.worldwidewalter.dto.PropositionSelectionDto;
import ch.worldwidewalter.dto.PropositionSubmissionDto;
import ch.worldwidewalter.dto.ResultDto;
import ch.worldwidewalter.mapper.LaughsMapper;
import ch.worldwidewalter.mapper.ResultMapper;
import ch.worldwidewalter.mapper.RoundMapper;
import ch.worldwidewalter.service.PlayerAuthenticationService;
import ch.worldwidewalter.service.RoundError;
import ch.worldwidewalter.service.RoundService;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.RestController;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Controller for "rounds" resource.
 *
 * <p>Implements {@link RoundControllerApi}, which is generated from {@code api/openapi.yaml}:
 * paths, status codes and payload types come from the contract, so a controller that drifts
 * from it no longer compiles.
 *
 * <p>The caller is identified by the secret {@code X-PLAYER-TOKEN} header; it is resolved to the
 * player's public id first, and only that id is passed on (see {@link PlayerAuthenticationService}).
 **/
@RestController
@Validated
@CrossOrigin({"http://localhost:4200", "http://worldwidewalter.ch", "https://worldwidewalter.ch", "https://www.worldwidewalter.ch"})
public class RoundController implements RoundControllerApi {

    private final Logger logger = Logger.getLogger(RoundController.class.getSimpleName());
    private final RoundService roundService;
    private final PlayerAuthenticationService authenticationService;

    public RoundController(final RoundService roundService, final PlayerAuthenticationService authenticationService) {
        this.roundService = roundService;
        this.authenticationService = authenticationService;
    }

    //region Round endpoints
    @Override
    public ResponseEntity<Void> submitProposition(String roundId, String playerToken, PropositionSubmissionDto proposition) {
        String playerId = authenticationService.authenticateForRound(roundId, playerToken).getId();
        // A JSON null entry passes Bean Validation; keep it so the service rejects it as a 400
        // rather than failing here with a NullPointerException.
        List<String> trimmedGaps = proposition.getGaps().stream()
                .map(gap -> gap == null ? null : gap.trim())
                .toList();
        roundService.submitProposition(roundId, playerId, trimmedGaps);
        logger.log(Level.INFO, "proposition submitted successfully");
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> selectProposition(String roundId, String propositionId, String playerToken) {
        String playerId = authenticationService.authenticateForRound(roundId, playerToken).getId();
        roundService.selectProposition(roundId, playerId, propositionId);
        logger.log(Level.INFO, "proposition selected successfully");
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<PropositionSelectionDto> getAllPropositionForRound(String roundId, String playerToken) {
        String playerId = authenticationService.authenticateForRound(roundId, playerToken).getId();
        var round = roundService.getRoundReadyForSelections(roundId, playerId);
        logger.log(Level.INFO, "round selections returned {0}", roundId);
        return ResponseEntity.ok(RoundMapper.toSelectionDto(roundId, roundService.getGameForRound(roundId), round, playerId));
    }

    @Override
    public ResponseEntity<ResultDto> getRoundResults(String roundId, String playerToken) {
        String playerId = authenticationService.authenticateForRound(roundId, playerToken).getId();
        var round = roundService.getRoundClosedForSelections(roundId, playerId);
        var game = roundService.getGameForRound(roundId);
        logger.log(Level.INFO, "game results returned {0}", game.getId());
        return ResponseEntity.ok(ResultMapper.toRoundResults(game, round, playerId));
    }

    @Override
    public ResponseEntity<Void> guessAuthors(String roundId, String playerToken, AuthorGuessesDto guesses) {
        String playerId = authenticationService.authenticateForRound(roundId, playerToken).getId();
        roundService.guessAuthors(roundId, playerId, toMap(guesses));
        logger.log(Level.INFO, "sphinx guessed {0} authors", guesses.getGuesses().size());
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<LaughsDto> addLaugh(String roundId, String propositionId, String playerToken) {
        return setLaugh(roundId, propositionId, playerToken, true);
    }

    @Override
    public ResponseEntity<LaughsDto> removeLaugh(String roundId, String propositionId, String playerToken) {
        return setLaugh(roundId, propositionId, playerToken, false);
    }

    private ResponseEntity<LaughsDto> setLaugh(String roundId, String propositionId, String playerToken, boolean laughing) {
        String playerId = authenticationService.authenticateForRound(roundId, playerToken).getId();
        var round = roundService.setLaugh(roundId, playerId, propositionId, laughing);
        return ResponseEntity.ok(LaughsMapper.toDto(round));
    }

    private static Map<String, String> toMap(AuthorGuessesDto guesses) {
        Map<String, String> authorPerProposition = new HashMap<>();
        for (AuthorGuessDto guess : guesses.getGuesses()) {
            // A JSON null entry passes Bean Validation.
            if (guess == null || authorPerProposition.put(guess.getPropositionId(), guess.getPlayerId()) != null) {
                throw new RoundError.InvalidGuessException("an entry is null, or a proposition is named twice");
            }
        }
        return authorPerProposition;
    }
}
