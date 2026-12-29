package ch.worldwidewalter.controller;

import ch.worldwidewalter.GameProperties;
import ch.worldwidewalter.api.CustomPromptControllerApi;
import ch.worldwidewalter.dto.CustomPromptDto;
import ch.worldwidewalter.dto.CustomPromptSubmissionDto;
import ch.worldwidewalter.dto.CustomPromptsDto;
import ch.worldwidewalter.mapper.CustomPromptMapper;
import ch.worldwidewalter.service.CustomPromptService;
import ch.worldwidewalter.service.PlayerAuthenticationService;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.RestController;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Controller for the prompts players write themselves.
 *
 * <p>Implements {@link CustomPromptControllerApi}, which is generated from {@code api/openapi.yaml}.
 * The caller is identified by the secret {@code X-PLAYER-TOKEN} header, see {@link GameController}.
 * The texts are neither logged nor returned to anybody but their author.
 **/
@RestController
@Validated
@CrossOrigin({"http://localhost:4200", "http://worldwidewalter.ch", "https://worldwidewalter.ch", "https://www.worldwidewalter.ch"})
public class CustomPromptController implements CustomPromptControllerApi {
    private final Logger logger = Logger.getLogger(CustomPromptController.class.getSimpleName());
    private final CustomPromptService customPromptService;
    private final PlayerAuthenticationService authenticationService;
    private final GameProperties gameProperties;

    CustomPromptController(CustomPromptService customPromptService, PlayerAuthenticationService authenticationService,
                           GameProperties gameProperties) {
        this.customPromptService = customPromptService;
        this.authenticationService = authenticationService;
        this.gameProperties = gameProperties;
    }

    @Override
    public ResponseEntity<CustomPromptsDto> getCustomPrompts(String gameId, String playerToken) {
        String playerId = authenticationService.authenticate(gameId, playerToken).getId();
        return ResponseEntity.ok(new CustomPromptsDto(
                customPromptService.getPrompts(gameId, playerId).stream().map(CustomPromptMapper::toDto).toList(),
                gameProperties.getMaximumCustomPromptsPerPlayer(),
                gameProperties.getMaximumCustomPromptsPerGame(),
                gameProperties.getMaximumCustomPromptGaps()));
    }

    @Override
    public ResponseEntity<CustomPromptDto> addCustomPrompt(String gameId, String playerToken,
                                                           CustomPromptSubmissionDto submission) {
        String playerId = authenticationService.authenticate(gameId, playerToken).getId();
        var customPrompt = customPromptService.addPrompt(gameId, playerId, submission.getText());
        logger.log(Level.INFO, "player {0} added a prompt to game {1}", new Object[]{playerId, gameId});
        return ResponseEntity.ok(CustomPromptMapper.toDto(customPrompt));
    }

    @Override
    public ResponseEntity<Void> removeCustomPrompt(String gameId, String promptId, String playerToken) {
        String playerId = authenticationService.authenticate(gameId, playerToken).getId();
        customPromptService.removePrompt(gameId, playerId, promptId);
        logger.log(Level.INFO, "player {0} removed a prompt from game {1}", new Object[]{playerId, gameId});
        return ResponseEntity.noContent().build();
    }
}
