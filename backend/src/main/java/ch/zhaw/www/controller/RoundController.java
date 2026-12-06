package ch.zhaw.www.controller;

import ch.zhaw.www.api.RoundControllerApi;
import ch.zhaw.www.dto.PropositionSelectionDto;
import ch.zhaw.www.dto.PropositionSubmissionDto;
import ch.zhaw.www.dto.ResultDto;
import ch.zhaw.www.mapper.ResultMapper;
import ch.zhaw.www.mapper.RoundMapper;
import ch.zhaw.www.service.RoundService;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Controller for "rounds" resource.
 *
 * <p>Implements {@link RoundControllerApi}, which is generated from {@code api/openapi.yaml}:
 * paths, status codes and payload types come from the contract, so a controller that drifts
 * from it no longer compiles.
 **/
@RestController
@Validated
@CrossOrigin({"http://localhost:4200", "http://worldwidewalter.ch", "https://160.85.253.247", "http://160.85.253.247:8080"})
public class RoundController implements RoundControllerApi {

    private final Logger logger = Logger.getLogger(RoundController.class.getSimpleName());
    private final RoundService roundService;

    public RoundController(final RoundService roundService) {
        this.roundService = roundService;
    }

    //region Round endpoints
    @Override
    public ResponseEntity<Void> submitProposition(String roundId, String playerId, PropositionSubmissionDto proposition) {
        List<String> trimmedGaps = proposition.getGaps().stream().map(String::trim).toList();
        roundService.submitProposition(roundId, playerId, trimmedGaps);
        logger.log(Level.INFO, "proposition submitted successfully");
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> selectProposition(String roundId, String propositionId, String playerId) {
        roundService.selectProposition(roundId, playerId, propositionId);
        logger.log(Level.INFO, "proposition selected successfully");
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<PropositionSelectionDto> getAllPropositionForRound(String roundId, String playerId) {
        var round = roundService.getRoundReadyForSelections(roundId, playerId);
        logger.log(Level.INFO, "round selections returned {0}", round);
        return ResponseEntity.ok(RoundMapper.toSelectionDto(roundId, round, playerId));
    }

    @Override
    public ResponseEntity<ResultDto> getRoundResults(String roundId, String playerId) {
        var round = roundService.getRoundClosedForSelections(roundId, playerId);
        var game = roundService.getGameForRound(roundId);
        logger.log(Level.INFO, "game results returned {0}", game.getId());
        return ResponseEntity.ok(ResultMapper.toRoundResults(game, round));
    }
}
