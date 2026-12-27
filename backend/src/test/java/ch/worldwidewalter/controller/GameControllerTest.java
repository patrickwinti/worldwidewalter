package ch.worldwidewalter.controller;

import ch.worldwidewalter.TestHelper;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Language;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.service.GameError;
import ch.worldwidewalter.service.GameService;
import ch.worldwidewalter.service.PlayerError;
import ch.worldwidewalter.service.RoundError;
import ch.worldwidewalter.websocket.PlayerSessionRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;

import static ch.worldwidewalter.TestHelper.*;
import static ch.worldwidewalter.TimeHelper.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@WebAppConfiguration
class GameControllerTest {
    private static final String GAME_ID = "123";
    private static final String PLAYER_ID = "456";
    private static final String HEADER_PLAYER = "X-PLAYER-ID";
    
    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private GameService gameService;
    @MockitoBean
    private PlayerSessionRegistry sessionRegistry;
    
    private static String getExpectedDateInTheFuture() {
        enableFixedClocked();
        return DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
                .withZone(ZoneId.of("UTC")).format(getFixedClockInstant().plus(TestHelper.DEFAULT_PROPOSITION_DURATION));
    }
    
    @AfterEach
    void tearDown() {
        disableFixedClocked();
    }
    
    @Test
    void testMarkPlayerAbsent_noLiveSession_disconnectsPlayer() throws Exception {
        when(sessionRegistry.hasSession(GAME_ID, PLAYER_ID)).thenReturn(false);

        mvc.perform(MockMvcRequestBuilders.post("/api/games/{gameId}/players/{playerId}/disconnect", GAME_ID, PLAYER_ID))
                .andExpect(status().isNoContent());

        verify(gameService).disconnectPlayer(GAME_ID, PLAYER_ID);
    }

    @Test
    void testMarkPlayerAbsent_liveSession_keepsPlayerConnected() throws Exception {
        when(sessionRegistry.hasSession(GAME_ID, PLAYER_ID)).thenReturn(true);

        mvc.perform(MockMvcRequestBuilders.post("/api/games/{gameId}/players/{playerId}/disconnect", GAME_ID, PLAYER_ID))
                .andExpect(status().isNoContent());

        verify(gameService, never()).disconnectPlayer(any(), any());
    }

    @Test
    void testEnterGame_200() throws Exception {
        Game game = mock(Game.class);
        Player player = new Player(PLAYER_ID, "Ulisses");
        
        when(gameService.enterGame(any(), any())).thenReturn(player);
        when(gameService.getGame(any())).thenReturn(game);
        
        mvc.perform(MockMvcRequestBuilders.post("/api/games/{gameId}/players", GAME_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"playerName\":\"Ulisses\"}"))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"id\":\"" + PLAYER_ID + "\", \"playerName\":\"Ulisses\"}"));
        verify(gameService).enterGame(GAME_ID, "Ulisses");
    }
    
    @Test
    void testEnterGame_404() throws Exception {
        when(gameService.enterGame(any(), any())).thenThrow(new GameError.NotFoundException(GAME_ID));
        
        mvc.perform(MockMvcRequestBuilders.post("/api/games/{gameId}/players", GAME_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"playerName\":\"Ulisses\"}"))
                .andExpect(status().isNotFound());
        
        verify(gameService).enterGame(GAME_ID, "Ulisses");
    }
    
    @Test
    void testEnterGame_409() throws Exception {
        when(gameService.enterGame(any(), any())).thenThrow(new GameError.FullCapacityException());
        
        mvc.perform(MockMvcRequestBuilders.post("/api/games/{gameId}/players", GAME_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"playerName\":\"Ulisses\"}"))
                .andExpect(status().isConflict());
        
        verify(gameService).enterGame(GAME_ID, "Ulisses");
    }
    
    @Test
    void testLeaveGame_204() throws Exception {
        doNothing().when(gameService).leaveGame(any(), any());
        
        mvc.perform(MockMvcRequestBuilders.delete("/api/games/{gameId}/players/{playerId}", GAME_ID, PLAYER_ID))
                .andExpect(status().isNoContent());
        verify(gameService).leaveGame(GAME_ID, PLAYER_ID);
    }
    
    @Test
    void testLeaveGame_404() throws Exception {
        doThrow(new GameError.NotFoundException(GAME_ID)).when(gameService).leaveGame(any(), any());
        
        mvc.perform(MockMvcRequestBuilders.delete("/api/games/{gameId}/players/{playerId}", GAME_ID, PLAYER_ID))
                .andExpect(status().isNotFound());
    }
    
    @Test
    void testCreateGame_200() throws Exception {
        var game = createGame(GAME_ID);
        var host = createPlayer("Host");
        game.registerPlayer(host);
        game.setHostId(host.getId());
        when(gameService.createGame("Host", Language.EN)).thenReturn(game);
        mvc.perform(MockMvcRequestBuilders.post("/api/games")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"playerName\":\"Host\",\"language\":\"en\"}"))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"gameId\":\"" + GAME_ID + "\",\"host\":{\"id\":\"" + host.getId() + "\",\"playerName\":\"Host\"}}"));
        verify(gameService).createGame("Host", Language.EN);
    }

    @Test
    void testCreateGame_409() throws Exception {
        doThrow(new GameError.ExistAlready()).when(gameService).createGame(anyString(), any());
        mvc.perform(MockMvcRequestBuilders.post("/api/games")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"playerName\":\"Host\",\"language\":\"en\"}"))
                .andExpect(status().isConflict());
        verify(gameService).createGame(anyString(), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{\"playerName\":\"Host\"}", "{\"playerName\":\"Host\",\"language\":\"fr\"}"})
    void testCreateGame_400_withoutSupportedLanguage(String body) throws Exception {
        mvc.perform(MockMvcRequestBuilders.post("/api/games")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest());
        verify(gameService, never()).createGame(any(), any());
    }

    @Test
    void testStartGame_204() throws Exception {
        mvc.perform(MockMvcRequestBuilders.post("/api/games/{gameId}/start", GAME_ID)
                        .header(HEADER_PLAYER, PLAYER_ID))
                .andExpect(status().isNoContent());
        verify(gameService).startGame(GAME_ID, PLAYER_ID);
    }

    @Test
    void testStartGame_403_notHost() throws Exception {
        doThrow(new GameError.NotHostException()).when(gameService).startGame(GAME_ID, PLAYER_ID);
        mvc.perform(MockMvcRequestBuilders.post("/api/games/{gameId}/start", GAME_ID)
                        .header(HEADER_PLAYER, PLAYER_ID))
                .andExpect(status().isForbidden());
    }

    @Test
    void testStartGame_409_notEnoughPlayers() throws Exception {
        doThrow(new GameError.NotEnoughPlayersException()).when(gameService).startGame(GAME_ID, PLAYER_ID);
        mvc.perform(MockMvcRequestBuilders.post("/api/games/{gameId}/start", GAME_ID)
                        .header(HEADER_PLAYER, PLAYER_ID))
                .andExpect(status().isConflict());
    }

    @Test
    void testGetLobby_200() throws Exception {
        var game = createGame(GAME_ID);
        var host = createPlayer("Host");
        game.registerPlayer(host);
        game.setHostId(host.getId());
        when(gameService.getGame(GAME_ID)).thenReturn(game);
        mvc.perform(MockMvcRequestBuilders.get("/api/games/{gameId}/lobby", GAME_ID))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"hostId\":\"" + host.getId() + "\",\"started\":false}"));
    }
    
    @Test
    void testGetRound_200_noSphinx() throws Exception {
        var round = createRound();
        when(gameService.getRoundOpenForPropositions(any(), any())).thenReturn(round);
        mvc.perform(MockMvcRequestBuilders.get("/api/games/{gameId}/rounds", GAME_ID)
                        .header(HEADER_PLAYER, PLAYER_ID))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"id\":\"" + round.getId() + "\",\"prompt\":\"I am " + WALTER_MARKER + "\"}"));
        verify(gameService).getRoundOpenForPropositions(GAME_ID, PLAYER_ID);
    }
    
    @Test
    void testGetRound_200_withSphinx_sphinxPlayer() throws Exception {
        var round = createRound();
        var sphinx = createPlayer("Sphinx");
        round.setSphinx(sphinx);
        when(gameService.getRoundOpenForPropositions(any(), any())).thenReturn(round);
        mvc.perform(MockMvcRequestBuilders.get("/api/games/{gameId}/rounds", GAME_ID)
                        .header(HEADER_PLAYER, sphinx.getId()))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"id\":\"" + round.getId() + "\",\"prompt\":\"I am " + WALTER_MARKER + "\",\"sphinx\":{\"id\":\"" + sphinx.getId() + "\",\"playerName\":\"Sphinx\"}}"));
        verify(gameService).getRoundOpenForPropositions(GAME_ID, sphinx.getId());
    }
    
    @Test
    void testGetRound_200_withSphinx_otherPlayer() throws Exception {
        var round = createRound();
        var sphinx = createPlayer("Sphinx");
        round.setSphinx(sphinx);
        when(gameService.getRoundOpenForPropositions(any(), any())).thenReturn(round);
        mvc.perform(MockMvcRequestBuilders.get("/api/games/{gameId}/rounds", GAME_ID)
                        .header(HEADER_PLAYER, PLAYER_ID))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"id\":\"" + round.getId() + "\",\"prompt\":\"I am " + WALTER_MARKER + "\",\"sphinx\":{\"playerName\":\"Sphinx\"}}"));
        verify(gameService).getRoundOpenForPropositions(GAME_ID, PLAYER_ID);
    }
    
    @Test
    void testGetRound_200_withDate() throws Exception {
        String expectedDate = getExpectedDateInTheFuture();
        var round = createRound();
        round.setSphinx(createPlayer("Sphinx"));
        when(gameService.getRoundOpenForPropositions(any(), any())).thenReturn(round);
        mvc.perform(MockMvcRequestBuilders.get("/api/games/{gameId}/rounds", GAME_ID)
                        .header(HEADER_PLAYER, PLAYER_ID))
                .andExpect(status().isOk())
                .andExpect(content().json("{\"id\":\"" + round.getId() + "\",\"prompt\":\"I am " + WALTER_MARKER + "\",\"endOfSubmissionsInUtc\":\"" + expectedDate + "\"}"));
        verify(gameService).getRoundOpenForPropositions(GAME_ID, PLAYER_ID);
    }
    
    @Test
    void testGetRound_425() throws Exception {
        when(gameService.getRoundOpenForPropositions(any(), any())).thenThrow(new RoundError.IllegalStateException());
        mvc.perform(MockMvcRequestBuilders.get("/api/games/{gameId}/rounds", GAME_ID)
                        .header(HEADER_PLAYER, PLAYER_ID))
                .andExpect(status().isTooEarly());
        verify(gameService).getRoundOpenForPropositions(GAME_ID, PLAYER_ID);
    }
    
    @Test
    void enterRound_204() throws Exception {
        doNothing().when(gameService).enterRound(any(), any());
        mvc.perform(MockMvcRequestBuilders.put("/api/games/{gameId}/rounds", GAME_ID)
                        .header(HEADER_PLAYER, PLAYER_ID))
                .andExpect(status().isNoContent());
        verify(gameService).enterRound(GAME_ID, PLAYER_ID);
        
    }
    
    @Test
    void enterRound_404_game() throws Exception {
        doThrow(new GameError.NotFoundException(GAME_ID)).when(gameService).enterRound(any(), any());
        mvc.perform(MockMvcRequestBuilders.put("/api/games/{gameId}/rounds", GAME_ID)
                        .header(HEADER_PLAYER, PLAYER_ID))
                .andExpect(status().isNotFound());
        verify(gameService).enterRound(GAME_ID, PLAYER_ID);
        
    }
    
    @Test
    void enterRound_403_game() throws Exception {
        doThrow(new RoundError.IllegalOperationException()).when(gameService).enterRound(any(), any());
        mvc.perform(MockMvcRequestBuilders.put("/api/games/{gameId}/rounds", GAME_ID)
                        .header(HEADER_PLAYER, PLAYER_ID))
                .andExpect(status().isForbidden());
        verify(gameService).enterRound(GAME_ID, PLAYER_ID);
    }
    
    @Test
    void enterRound_404_player() throws Exception {
        doThrow(new PlayerError.NotFoundException(GAME_ID)).when(gameService).enterRound(any(), any());
        mvc.perform(MockMvcRequestBuilders.put("/api/games/{gameId}/rounds", GAME_ID)
                        .header(HEADER_PLAYER, PLAYER_ID))
                .andExpect(status().isNotFound());
        verify(gameService).enterRound(GAME_ID, PLAYER_ID);
        
    }
    
    @Test
    void enterRound_409() throws Exception {
        doThrow(new GameError.FullCapacityException()).when(gameService).enterRound(any(), any());
        mvc.perform(MockMvcRequestBuilders.put("/api/games/{gameId}/rounds", GAME_ID)
                        .header(HEADER_PLAYER, PLAYER_ID))
                .andExpect(status().isConflict());
        verify(gameService).enterRound(GAME_ID, PLAYER_ID);
        
    }
    
    @Test
    void testFetchResults_200() throws Exception {
        var game = mock(Game.class);
        var p1Id = "p1Id";
        var p2Id = "p2Id";
        var p1Name = "player1";
        var p2Name = "player2";
        
        var points = Map.of(p1Id, 3, p2Id, 1);
        
        when(gameService.getGame(any())).thenReturn(game);
        when(game.getPoints()).thenReturn(points);
        when(game.getPlayerNameFromId(p1Id)).thenReturn(p1Name);
        when(game.getPlayerNameFromId(p2Id)).thenReturn(p2Name);
        
        mvc.perform(MockMvcRequestBuilders.get("/api/games/{gameId}/results", GAME_ID)
                        .header(HEADER_PLAYER, PLAYER_ID))
                .andExpect(status().isOk())
                .andExpect(content().json(
                        "{\"ranking\":[{\"playerName\":\"player1\",\"points\":3},{\"playerName\":\"player2\",\"points\":1}]}"));
        
        verify(gameService).getGame(GAME_ID);
    }
    
    @Test
    void testFetchResults_404_game() throws Exception {
        doThrow(new GameError.NotFoundException(GAME_ID)).when(gameService).getGame(any());
        mvc.perform(MockMvcRequestBuilders.get("/api/games/{gameId}/results", GAME_ID)
                        .header(HEADER_PLAYER, PLAYER_ID))
                .andExpect(status().isNotFound());
    }

    //region input limits (maxLength / non-blank from api/components/schemas/PlayerJoinRequestDto.yaml)
    private static final String NAME_AT_LIMIT = "a".repeat(42);
    
    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "\\t"})
    void testCreateGame_400_blankName(String name) throws Exception {
        mvc.perform(MockMvcRequestBuilders.post("/api/games")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"playerName\":\"" + name + "\",\"language\":\"de\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(gameService);
    }
    
    @Test
    void testCreateGame_400_nameTooLong() throws Exception {
        mvc.perform(MockMvcRequestBuilders.post("/api/games")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"playerName\":\"" + NAME_AT_LIMIT + "b\",\"language\":\"de\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(gameService);
    }
    
    @Test
    void testCreateGame_200_nameAtLimit() throws Exception {
        var game = createGame(GAME_ID);
        var host = createPlayer(NAME_AT_LIMIT);
        game.registerPlayer(host);
        game.setHostId(host.getId());
        when(gameService.createGame(NAME_AT_LIMIT, Language.DE)).thenReturn(game);
        mvc.perform(MockMvcRequestBuilders.post("/api/games")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"playerName\":\"" + NAME_AT_LIMIT + "\",\"language\":\"de\"}"))
                .andExpect(status().isOk());
        verify(gameService).createGame(NAME_AT_LIMIT, Language.DE);
    }
    
    @ParameterizedTest
    @ValueSource(strings = {"", "   "})
    void testEnterGame_400_blankName(String name) throws Exception {
        mvc.perform(MockMvcRequestBuilders.post("/api/games/{gameId}/players", GAME_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"playerName\":\"" + name + "\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(gameService);
    }
    
    @Test
    void testEnterGame_400_nameTooLong() throws Exception {
        mvc.perform(MockMvcRequestBuilders.post("/api/games/{gameId}/players", GAME_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"playerName\":\"" + "x".repeat(10_000) + "\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(gameService);
    }
    
    @Test
    void testEnterGame_400_missingName() throws Exception {
        mvc.perform(MockMvcRequestBuilders.post("/api/games/{gameId}/players", GAME_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(gameService);
    }
    //endregion
}
