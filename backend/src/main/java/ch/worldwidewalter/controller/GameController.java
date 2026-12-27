package ch.worldwidewalter.controller;

import ch.worldwidewalter.api.GameControllerApi;
import ch.worldwidewalter.dto.GameCreatedDto;
import ch.worldwidewalter.dto.GameCreationRequestDto;
import ch.worldwidewalter.dto.LobbyDto;
import ch.worldwidewalter.dto.PlayerDto;
import ch.worldwidewalter.dto.PlayerJoinRequestDto;
import ch.worldwidewalter.dto.ResultDto;
import ch.worldwidewalter.dto.RoundDto;
import ch.worldwidewalter.dto.RoundStatusDto;
import ch.worldwidewalter.mapper.LanguageMapper;
import ch.worldwidewalter.mapper.LobbyMapper;
import ch.worldwidewalter.mapper.ResultMapper;
import ch.worldwidewalter.mapper.RoundMapper;
import ch.worldwidewalter.mapper.RoundStatusMapper;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.service.GameService;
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
 **/
@RestController
@Validated
@CrossOrigin({"http://localhost:4200", "http://worldwidewalter.ch", "https://worldwidewalter.ch", "https://www.worldwidewalter.ch"})
public class GameController implements GameControllerApi {
    private final Logger logger = Logger.getLogger(GameController.class.getSimpleName());
    private final GameService gameService;
    private final PlayerSessionRegistry sessionRegistry;

    GameController(GameService gameService, PlayerSessionRegistry sessionRegistry) {
        this.gameService = gameService;
        this.sessionRegistry = sessionRegistry;
    }

    @Override
    public ResponseEntity<GameCreatedDto> createGame(GameCreationRequestDto requestDto) {
        Game newGame = gameService.createGame(requestDto.getPlayerName().trim(),
                LanguageMapper.toModel(requestDto.getLanguage()));
        Player host = newGame.getHost().orElseThrow();
        logger.log(Level.INFO, "created game {0} with host {1}", new Object[]{newGame.getId(), host.getId()});
        return ResponseEntity.ok(new GameCreatedDto(newGame.getId(), new PlayerDto(host.getId(), host.getName())));
    }

    @Override
    public ResponseEntity<Void> startGame(String gameId, String playerId) {
        gameService.startGame(gameId, playerId);
        logger.log(Level.INFO, "game {0} started by {1}", new Object[]{gameId, playerId});
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> endGame(String gameId, String playerId) {
        gameService.endGame(gameId, playerId);
        logger.log(Level.INFO, "game {0} ended by {1}", new Object[]{gameId, playerId});
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> restartGame(String gameId, String playerId) {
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
    public ResponseEntity<PlayerDto> enterGame(String gameId, PlayerJoinRequestDto playerDto) {
        Player player = gameService.enterGame(gameId, playerDto.getPlayerName().trim());
        logger.log(Level.INFO, () -> String.format("%s entered game %s", player, gameId));
        return ResponseEntity.ok(new PlayerDto(player.getId(), player.getName()));
    }

    @Override
    public ResponseEntity<Void> leaveGame(String gameId, String playerId) {
        gameService.leaveGame(gameId, playerId);
        logger.log(Level.INFO, "left game successfully");
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<ResultDto> getGameResults(String gameId) {
        Game game = gameService.getGame(gameId);
        logger.log(Level.INFO, "game results returned {0}", game.getId());
        return ResponseEntity.ok(ResultMapper.toGameResults(game));
    }

    @Override
    public ResponseEntity<RoundDto> getRound(String gameId, String playerId) {
        var round = gameService.getRoundOpenForPropositions(gameId, playerId);
        logger.log(Level.INFO, "get current round {0}", round);
        return ResponseEntity.ok(RoundMapper.toDto(round, playerId));
    }

    @Override
    public ResponseEntity<Void> enterRound(String gameId, String playerId) {
        gameService.enterRound(gameId, playerId);
        logger.log(Level.INFO, "{0} will participate next round", playerId);
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> markPlayerAbsent(String gameId, String playerId) {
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
    public ResponseEntity<PlayerDto> rejoinGame(String gameId, String playerId) {
        Player player = gameService.rejoinGame(gameId, playerId);
        logger.log(Level.INFO, "Player {0} rejoined game {1}", new Object[]{playerId, gameId});
        return ResponseEntity.ok(new PlayerDto(player.getId(), player.getName()));
    }
}
