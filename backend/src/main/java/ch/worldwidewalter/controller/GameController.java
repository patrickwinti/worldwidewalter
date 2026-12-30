package ch.worldwidewalter.controller;

import ch.worldwidewalter.api.GameControllerApi;
import ch.worldwidewalter.dto.GameCreatedDto;
import ch.worldwidewalter.dto.GameCreationRequestDto;
import ch.worldwidewalter.dto.LobbyDto;
import ch.worldwidewalter.dto.PlayerCredentialsDto;
import ch.worldwidewalter.dto.PlayerJoinRequestDto;
import ch.worldwidewalter.dto.ResultDto;
import ch.worldwidewalter.dto.RoundDto;
import ch.worldwidewalter.dto.RoundStatusDto;
import ch.worldwidewalter.mapper.DeckMapper;
import ch.worldwidewalter.mapper.LanguageMapper;
import ch.worldwidewalter.mapper.LobbyMapper;
import ch.worldwidewalter.mapper.ResultMapper;
import ch.worldwidewalter.mapper.RoundMapper;
import ch.worldwidewalter.mapper.RoundStatusMapper;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.service.AwardService;
import ch.worldwidewalter.service.GameService;
import ch.worldwidewalter.service.PlayerAuthenticationService;
import ch.worldwidewalter.websocket.PlayerSessionRegistry;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.RestController;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Controller for "games" resource.
 *
 * <p>Implements {@link GameControllerApi}, which is generated from {@code api/openapi.yaml}:
 * paths, status codes and payload types come from the contract, so a controller that drifts
 * from it no longer compiles.
 *
 * <p>The caller is identified by the secret {@code X-PLAYER-TOKEN} header, which is turned into
 * the player's public id by {@link PlayerAuthenticationService} before anything else happens. The
 * services, the logs and every payload only ever see the public id; the token is handed out
 * solely in the creator's, joiner's or rejoiner's own response.
 **/
@RestController
@Validated
@CrossOrigin({"http://localhost:4200", "http://worldwidewalter.ch", "https://worldwidewalter.ch", "https://www.worldwidewalter.ch"})
public class GameController implements GameControllerApi {
    private final Logger logger = Logger.getLogger(GameController.class.getSimpleName());
    private final GameService gameService;
    private final PlayerSessionRegistry sessionRegistry;
    private final PlayerAuthenticationService authenticationService;
    private final AwardService awardService;

    GameController(GameService gameService, PlayerSessionRegistry sessionRegistry,
                   PlayerAuthenticationService authenticationService, AwardService awardService) {
        this.gameService = gameService;
        this.sessionRegistry = sessionRegistry;
        this.authenticationService = authenticationService;
        this.awardService = awardService;
    }

    @Override
    public ResponseEntity<GameCreatedDto> createGame(GameCreationRequestDto requestDto) {
        Game newGame = gameService.createGame(requestDto.getPlayerName().trim(),
                LanguageMapper.toModel(requestDto.getLanguage()),
                DeckMapper.toModel(requestDto),
                requestDto.getNumberOfRounds());
        Player host = newGame.getHost().orElseThrow();
        logger.log(Level.INFO, "created game {0} with host {1}", new Object[]{newGame.getId(), host.getId()});
        return ResponseEntity.ok(new GameCreatedDto(newGame.getId(), credentials(host)));
    }

    @Override
    public ResponseEntity<Void> startGame(String gameId, String playerToken) {
        String playerId = authenticationService.authenticate(gameId, playerToken).getId();
        gameService.startGame(gameId, playerId);
        logger.log(Level.INFO, "game {0} started by {1}", new Object[]{gameId, playerId});
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> endGame(String gameId, String playerToken) {
        String playerId = authenticationService.authenticate(gameId, playerToken).getId();
        gameService.endGame(gameId, playerId);
        logger.log(Level.INFO, "game {0} ended by {1}", new Object[]{gameId, playerId});
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> extendGame(String gameId, String playerToken) {
        String playerId = authenticationService.authenticate(gameId, playerToken).getId();
        gameService.extendGame(gameId, playerId);
        logger.log(Level.INFO, "game {0} extended by {1}", new Object[]{gameId, playerId});
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> restartGame(String gameId, String playerToken) {
        String playerId = authenticationService.authenticate(gameId, playerToken).getId();
        gameService.restartGame(gameId, playerId);
        logger.log(Level.INFO, "game {0} restarted by {1}", new Object[]{gameId, playerId});
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<RoundStatusDto> getRoundStatus(String gameId) {
        return ResponseEntity.ok(RoundStatusMapper.toDto(gameService.getGame(gameId)));
    }

    @Override
    public ResponseEntity<LobbyDto> getLobby(String gameId) {
        return ResponseEntity.ok(LobbyMapper.toDto(gameService.getGame(gameId)));
    }

    //region Game-Player endpoints
    @Override
    public ResponseEntity<PlayerCredentialsDto> enterGame(String gameId, PlayerJoinRequestDto playerDto) {
        Player player = gameService.enterGame(gameId, playerDto.getPlayerName().trim());
        logger.log(Level.INFO, () -> String.format("%s entered game %s", player, gameId));
        return ResponseEntity.ok(credentials(player));
    }

    @Override
    public ResponseEntity<Void> leaveGame(String gameId, String playerId, String playerToken) {
        authenticationService.authenticateAs(gameId, playerId, playerToken);
        gameService.leaveGame(gameId, playerId);
        logger.log(Level.INFO, "player {0} left game {1}", new Object[]{playerId, gameId});
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<ResultDto> getGameResults(String gameId) {
        Game game = gameService.getGame(gameId);
        logger.log(Level.INFO, "game results returned {0}", game.getId());
        return ResponseEntity.ok(ResultMapper.toGameResults(game, awardService.getAwards(game)));
    }

    @Override
    public ResponseEntity<RoundDto> getRound(String gameId, String playerToken) {
        String playerId = authenticationService.authenticate(gameId, playerToken).getId();
        var round = gameService.getRoundForPlayer(gameId, playerId);
        logger.log(Level.INFO, "get current round {0}", round.getId());
        return ResponseEntity.ok(RoundMapper.toDto(round, playerId));
    }

    @Override
    public ResponseEntity<Void> enterRound(String gameId, String playerToken, Boolean resume) {
        String playerId = authenticationService.authenticate(gameId, playerToken).getId();
        if (Boolean.TRUE.equals(resume)) {
            gameService.resumeRound(gameId, playerId);
        } else {
            gameService.enterRound(gameId, playerId);
        }
        logger.log(Level.INFO, "{0} will participate next round", playerId);
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> markPlayerAbsent(String gameId, String playerId, String playerToken) {
        // The Beacon API cannot set headers, so the token arrives as the plain-text body.
        authenticationService.authenticateAs(gameId, playerId, playerToken == null ? null : playerToken.trim());
        // Deliberately not a leave: the player keeps their seat and their points so they can
        // come back after a reload. The disconnect grace period stops them blocking the round.
        // A player who still has a live WebSocket session (another tab, or the unloading tab's
        // own socket that has not closed yet) is left to the session tracking: the socket's
        // close event marks them disconnected once their last session is gone.
        if (sessionRegistry.hasSession(gameId, playerId)) {
            logger.log(Level.INFO, "ignored absence of player {0} in game {1}: live session remains",
                    new Object[]{playerId, gameId});
            return ResponseEntity.noContent().build();
        }
        gameService.disconnectPlayer(gameId, playerId);
        logger.log(Level.INFO, "player {0} went absent in game {1}", new Object[]{playerId, gameId});
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<PlayerCredentialsDto> rejoinGame(String gameId, String playerId, String playerToken) {
        authenticationService.authenticateAs(gameId, playerId, playerToken);
        Player player = gameService.rejoinGame(gameId, playerId);
        logger.log(Level.INFO, "Player {0} rejoined game {1}", new Object[]{playerId, gameId});
        return ResponseEntity.ok(credentials(player));
    }

    /**
     * The player's own view of themselves, token included. Only ever returned to that player.
     */
    private static PlayerCredentialsDto credentials(Player player) {
        return new PlayerCredentialsDto(player.getId(), player.getName(), player.getToken());
    }
}
