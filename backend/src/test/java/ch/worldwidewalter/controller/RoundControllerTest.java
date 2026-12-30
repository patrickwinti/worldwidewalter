package ch.worldwidewalter.controller;

import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.model.Proposition;
import ch.worldwidewalter.model.Round;
import ch.worldwidewalter.service.GameError;
import ch.worldwidewalter.service.PlayerAuthenticationService;
import ch.worldwidewalter.service.PlayerError;
import ch.worldwidewalter.service.RoundError;
import ch.worldwidewalter.service.RoundService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import ch.worldwidewalter.service.PropositionError;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.web.WebAppConfiguration;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

import java.time.Duration;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static ch.worldwidewalter.TestHelper.*;
import static ch.worldwidewalter.TimeHelper.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
@AutoConfigureMockMvc
@WebAppConfiguration
class RoundControllerTest {
    private static final String PROPOSITION_ID = "-0-";
    private static final String LAUGH_PATH = "/api/rounds/{roundId}/propositions/{propositionId}/laugh";
    private static final String GAME_ID = "123";
    private static final String PLAYER_ID = "456";
    private static final String ROUND_ID = "789";
    private static final String PLAYER_TOKEN = "secret-456";
    private static final String OTHER_TOKEN = "secret-of-nobody";
    private static final String HEADER_PLAYER = "X-PLAYER-TOKEN";
    
    @Autowired
    private MockMvc mvc;
    @MockitoBean
    private RoundService roundService;
    @MockitoBean
    private PlayerAuthenticationService authenticationService;

    /**
     * Only PLAYER_TOKEN authenticates, as player PLAYER_ID, in any round; any other token is
     * refused. The token rules themselves are covered by PlayerAuthenticationServiceTest.
     */
    @BeforeEach
    void setUpAuthentication() {
        doThrow(new PlayerError.InvalidTokenException()).when(authenticationService).authenticateForRound(any(), any());
        doReturn(new Player(PLAYER_ID, PLAYER_TOKEN, "Caller")).when(authenticationService).authenticateForRound(any(), eq(PLAYER_TOKEN));
    }
    
    @AfterEach
    void tearDown() {
        disableFixedClocked();
    }
    
    @Test
    void testSubmitProposition_204() throws Exception {
        doNothing().when(roundService).submitProposition(any(), any(), any());
        mvc.perform(MockMvcRequestBuilders.post("/api/rounds/{roundId}/propositions", ROUND_ID)
                        .content("{\"gaps\":[\"one\"]}")
                        .header(HEADER_PLAYER, PLAYER_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isNoContent());
        verify(roundService).submitProposition(ROUND_ID, PLAYER_ID, List.of("one"));
    }
    
    @Test
    void testSubmitProposition_404_round() throws Exception {
        doThrow(new RoundError.NotFoundException(ROUND_ID)).when(roundService).submitProposition(any(), any(), any());
        mvc.perform(MockMvcRequestBuilders.post("/api/rounds/{roundId}/propositions", ROUND_ID)
                        .content("{\"gaps\":[\"one\"]}")
                        .header(HEADER_PLAYER, PLAYER_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound());
        verify(roundService).submitProposition(ROUND_ID, PLAYER_ID, List.of("one"));
    }
    
    @Test
    void testSelectProposition_204() throws Exception {
        doNothing().when(roundService).selectProposition(any(), any(), any());
        mvc.perform(MockMvcRequestBuilders.post("/api/rounds/{roundId}/propositions/{propositionId}", ROUND_ID, PROPOSITION_ID)
                        .header(HEADER_PLAYER, PLAYER_TOKEN))
                .andExpect(status().isNoContent());
        
        verify(roundService).selectProposition(ROUND_ID, PLAYER_ID, PROPOSITION_ID);
    }
    
    @Test
    void testSelectProposition_404_round() throws Exception {
        doThrow(new RoundError.NotFoundException(ROUND_ID)).when(roundService).selectProposition(any(), any(), any());
        mvc.perform(MockMvcRequestBuilders.post("/api/rounds/{roundId}/propositions/{propositionId}", ROUND_ID, PROPOSITION_ID)
                        .header(HEADER_PLAYER, PLAYER_TOKEN))
                .andExpect(status().isNotFound());
        verify(roundService).selectProposition(ROUND_ID, PLAYER_ID, PROPOSITION_ID);
    }
    
    @Test
    void testSelectProposition_404_player() throws Exception {
        doThrow(new GameError.NotFoundException(GAME_ID)).when(roundService).selectProposition(any(), any(), any());
        mvc.perform(MockMvcRequestBuilders.post("/api/rounds/{roundId}/propositions/{propositionId}", ROUND_ID, PROPOSITION_ID)
                        .header(HEADER_PLAYER, PLAYER_TOKEN))
                .andExpect(status().isNotFound());
    }
    
    @Test
    void testSubmitProposition_404() throws Exception {
        doThrow(new PlayerError.NotFoundException(PLAYER_ID)).when(roundService).submitProposition(any(), any(), any());
        mvc.perform(MockMvcRequestBuilders.post("/api/rounds/{roundId}/propositions", ROUND_ID)
                        .content("{\"gaps\":[\"one\"]}")
                        .header(HEADER_PLAYER, PLAYER_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound());
        verify(roundService).submitProposition(ROUND_ID, PLAYER_ID, List.of("one"));
    }
    
    @Test
    void testGetAllPropositionForRound_200() throws Exception {
        String expectedDate = getExpectedDateInTheFuture(DEFAULT_PROPOSITION_DURATION.plus(DEFAULT_SUBMISSION_DURATION));
        var round = createRound();
        round.setSphinx(createPlayer());
        
        round.addProposition(createProposition("1", "prop 1"));
        round.addProposition(createProposition(PLAYER_ID, "prop 2", "prop 3"));
        List<Proposition> propositions = round.getPropositions();
        when(roundService.getRoundReadyForSelections(any(), any())).thenReturn(round);
        mvc.perform(MockMvcRequestBuilders.get("/api/rounds/{roundId}/propositions", ROUND_ID)
                        .header(HEADER_PLAYER, PLAYER_TOKEN))
                .andExpect(status().isOk())
                .andExpect(content().json(String.format("{\"roundId\":\"%s\",\"propositions\":" +
                                "[{\"id\":\"%s\",\"gaps\":[\"prop 1\"],\"readOnly\":false},{\"id\":\"%s\"," +
                                "\"gaps\":[\"prop 2\",\"prop 3\"],\"readOnly\":true}]," +
                                "\"selectionSubmissionEndInUtc\":\"%s\"}",
                        ROUND_ID, propositions.get(0).getId(), propositions.get(1).getId(), expectedDate)));
        verify(roundService).getRoundReadyForSelections(ROUND_ID, PLAYER_ID);
    }
    
    @Test
    void testGetAllPropositionForRound_200_sphinx() throws Exception {
        String expectedDate = getExpectedDateInTheFuture(DEFAULT_PROPOSITION_DURATION.plus(DEFAULT_SUBMISSION_DURATION));
        var round = createRound();
        Player sphinx = createPlayer();
        round.setSphinx(sphinx);
        
        round.addProposition(createProposition("1", "prop 1"));
        round.addProposition(createProposition(PLAYER_ID, "prop 2", "prop 3"));
        List<Proposition> propositions = round.getPropositions();
        when(roundService.getRoundReadyForSelections(any(), any())).thenReturn(round);
        when(roundService.getGameForRound(any())).thenReturn(createGame());
        doReturn(sphinx).when(authenticationService).authenticateForRound(ROUND_ID, sphinx.getToken());
        mvc.perform(MockMvcRequestBuilders.get("/api/rounds/{roundId}/propositions", ROUND_ID)
                        .header(HEADER_PLAYER, sphinx.getToken()))
                .andExpect(status().isOk())
                .andExpect(content().json(String.format("{\"roundId\":\"%s\",\"propositions\":" +
                                "[{\"id\":\"%s\",\"gaps\":[\"prop 1\"],\"readOnly\":true},{\"id\":\"%s\"," +
                                "\"gaps\":[\"prop 2\",\"prop 3\"],\"readOnly\":true}]," +
                                "\"selectionSubmissionEndInUtc\":\"%s\"}",
                        ROUND_ID, propositions.get(0).getId(), propositions.get(1).getId(), expectedDate)));
        verify(roundService).getRoundReadyForSelections(ROUND_ID, sphinx.getId());
    }
    
    @Test
    void testGetAllPropositionForRound_404_round() throws Exception {
        doThrow(new RoundError.NotFoundException(ROUND_ID)).when(roundService).getRoundReadyForSelections(any(), any());
        mvc.perform(MockMvcRequestBuilders.get("/api/rounds/{roundId}/propositions", ROUND_ID)
                        .header(HEADER_PLAYER, PLAYER_TOKEN))
                .andExpect(status().isNotFound());
        verify(roundService).getRoundReadyForSelections(ROUND_ID, PLAYER_ID);
    }
    
    @Test
    void testGetAllPropositionForRound_404_player() throws Exception {
        doThrow(new PlayerError.NotFoundException(ROUND_ID)).when(roundService).getRoundReadyForSelections(any(), any());
        mvc.perform(MockMvcRequestBuilders.get("/api/rounds/{roundId}/propositions", ROUND_ID)
                        .header(HEADER_PLAYER, PLAYER_TOKEN))
                .andExpect(status().isNotFound());
        verify(roundService).getRoundReadyForSelections(ROUND_ID, PLAYER_ID);
    }
    
    @Test
    void testGetAllPropositionForRound_425() throws Exception {
        doThrow(new RoundError.IllegalStateException()).when(roundService).getRoundReadyForSelections(any(), any());
        mvc.perform(MockMvcRequestBuilders.get("/api/rounds/{roundId}/propositions", ROUND_ID)
                        .header(HEADER_PLAYER, PLAYER_TOKEN))
                .andExpect(status().isTooEarly());
        verify(roundService).getRoundReadyForSelections(ROUND_ID, PLAYER_ID);
    }
    
    @Test
    void testFetchResults_200() throws Exception {
        var round = createRound();
        var game = mock(Game.class);
        var p1Id = "p1Id";
        var p2Id = "p2Id";
        var p1Name = "player1";
        var p2Name = "player2";
        
        var p1prop = "prop1";
        var p2prop = "prop2";
        var p1propId = "p1propId";
        var p2propId = "p2propId";
        var prop1 = new Proposition(p1propId, Collections.singletonList(p1prop));
        prop1.submittedBy(p1Id);
        var prop2 = new Proposition(p2propId, Collections.singletonList(p2prop));
        prop2.submittedBy(p2Id);
        round.addProposition(prop1);
        round.addProposition(prop2);
        
        var points = Map.of(p1Id, 3, p2Id, 1);
        round.addSelection(p2Id, p1propId);
        
        when(roundService.getRoundClosedForSelections(any(), any())).thenReturn(round);
        when(roundService.getGameForRound(any())).thenReturn(game);
        when(game.getSettledPoints()).thenReturn(points);
        when(game.getPlayerNameFromId(p1Id)).thenReturn(p1Name);
        when(game.getPlayerNameFromId(p2Id)).thenReturn(p2Name);
        
        mvc.perform(MockMvcRequestBuilders.get("/api/rounds/{roundId}/results", GAME_ID)
                        .header(HEADER_PLAYER, PLAYER_TOKEN))
                .andExpect(status().isOk())
                .andExpect(content().json(
                        "{\"ranking\":[{\"playerName\":\"player1\",\"points\":3},{\"playerName\":\"player2\",\"points\":1}]," +
                                "\"selections\":[{\"authors\":[\"player1\"],\"gaps\":[\"prop1\"],\"selectors\":[\"player2\"]},{\"authors\":[\"player2\"],\"gaps\":[\"prop2\"],\"selectors\":[]}]}"));
        
        verify(roundService).getRoundClosedForSelections(GAME_ID, PLAYER_ID);
    }
    
    @Test
    void testFetchResults_404_game() throws Exception {
        doThrow(new GameError.NotFoundException(ROUND_ID)).when(roundService).getRoundClosedForSelections(any(), any());
        mvc.perform(MockMvcRequestBuilders.get("/api/rounds/{roundId}/results", GAME_ID)
                        .header(HEADER_PLAYER, PLAYER_TOKEN))
                .andExpect(status().isNotFound());
        verify(roundService).getRoundClosedForSelections(GAME_ID, PLAYER_ID);
    }
    
    @Test
    void testFetchResults_425() throws Exception {
        doThrow(new RoundError.IllegalStateException()).when(roundService).getRoundClosedForSelections(any(), any());
        mvc.perform(MockMvcRequestBuilders.get("/api/rounds/{roundId}/results", GAME_ID)
                        .header(HEADER_PLAYER, PLAYER_TOKEN))
                .andExpect(status().isTooEarly());
        verify(roundService).getRoundClosedForSelections(GAME_ID, PLAYER_ID);
    }
    
    @Test
    void testSubmitProposition_403_invalidToken() throws Exception {
        mvc.perform(MockMvcRequestBuilders.post("/api/rounds/{roundId}/propositions", ROUND_ID)
                        .content("{\"gaps\":[\"one\"]}")
                        .header(HEADER_PLAYER, OTHER_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());
        verify(roundService, never()).submitProposition(any(), any(), any());
    }

    @Test
    void testSelectProposition_403_publicIdIsNoToken() throws Exception {
        mvc.perform(MockMvcRequestBuilders.post("/api/rounds/{roundId}/propositions/{propositionId}", ROUND_ID, PROPOSITION_ID)
                        .header(HEADER_PLAYER, PLAYER_ID))
                .andExpect(status().isForbidden());
        verify(roundService, never()).selectProposition(any(), any(), any());
    }

    @Test
    void testSelectProposition_400_oldPlayerIdHeader() throws Exception {
        mvc.perform(MockMvcRequestBuilders.post("/api/rounds/{roundId}/propositions/{propositionId}", ROUND_ID, PROPOSITION_ID)
                        .header("X-PLAYER-ID", PLAYER_ID))
                .andExpect(status().isBadRequest());
        verify(roundService, never()).selectProposition(any(), any(), any());
    }

    private static String getExpectedDateInTheFuture(Duration duration) {
        enableFixedClocked();
        return DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
                .withZone(ZoneId.of("UTC")).format(getFixedClockInstant().plus(duration));
    }

    //region input limits (maxLength / minItems from api/components/schemas/PropositionSubmissionDto.yaml)
    @Test
    void testSubmitProposition_204_gapAtLimit() throws Exception {
        String gap = "a".repeat(42);
        mvc.perform(MockMvcRequestBuilders.post("/api/rounds/{roundId}/propositions", ROUND_ID)
                        .content("{\"gaps\":[\"" + gap + "\"]}")
                        .header(HEADER_PLAYER, PLAYER_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isNoContent());
        verify(roundService).submitProposition(ROUND_ID, PLAYER_ID, List.of(gap));
    }
    
    @Test
    void testSubmitProposition_400_gapTooLong() throws Exception {
        mvc.perform(MockMvcRequestBuilders.post("/api/rounds/{roundId}/propositions", ROUND_ID)
                        .content("{\"gaps\":[\"ok\", \"" + "a".repeat(43) + "\"]}")
                        .header(HEADER_PLAYER, PLAYER_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(roundService);
    }
    
    @Test
    void testSubmitProposition_400_noGaps() throws Exception {
        mvc.perform(MockMvcRequestBuilders.post("/api/rounds/{roundId}/propositions", ROUND_ID)
                        .content("{\"gaps\":[]}")
                        .header(HEADER_PLAYER, PLAYER_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(roundService);
    }
    
    @Test
    void testSubmitProposition_400_nullGapReachesServiceUntrimmed() throws Exception {
        doThrow(new PropositionError.InvalidException("a gap is null")).when(roundService).submitProposition(any(), any(), any());
        mvc.perform(MockMvcRequestBuilders.post("/api/rounds/{roundId}/propositions", ROUND_ID)
                        .content("{\"gaps\":[\" one \", null]}")
                        .header(HEADER_PLAYER, PLAYER_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
        verify(roundService).submitProposition(ROUND_ID, PLAYER_ID, Arrays.asList("one", null));
    }
    
    @Test
    void testSubmitProposition_400_invalidForPrompt() throws Exception {
        doThrow(new PropositionError.InvalidException("expected 1 gaps but got 2")).when(roundService).submitProposition(any(), any(), any());
        mvc.perform(MockMvcRequestBuilders.post("/api/rounds/{roundId}/propositions", ROUND_ID)
                        .content("{\"gaps\":[\"one\", \"two\"]}")
                        .header(HEADER_PLAYER, PLAYER_TOKEN)
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
    }
    //endregion

    //region laughs and guesses
    @Test
    void testLaugh_200() throws Exception {
        var round = createRound();
        var proposition = createProposition("1", "prop 1");
        round.addProposition(proposition);
        round.setLaugh(PLAYER_ID, proposition, true);
        when(roundService.setLaugh(any(), any(), any(), anyBoolean())).thenReturn(round);
        String expected = String.format("{\"roundId\":\"%s\",\"revision\":1,\"counts\":[{\"propositionId\":\"%s\",\"count\":1}]}",
                round.getId(), proposition.getId());

        mvc.perform(MockMvcRequestBuilders.put(LAUGH_PATH, ROUND_ID, PROPOSITION_ID).header(HEADER_PLAYER, PLAYER_TOKEN))
                .andExpect(status().isOk())
                .andExpect(content().json(expected, JsonCompareMode.STRICT));
        verify(roundService).setLaugh(ROUND_ID, PLAYER_ID, PROPOSITION_ID, true);

        mvc.perform(MockMvcRequestBuilders.delete(LAUGH_PATH, ROUND_ID, PROPOSITION_ID).header(HEADER_PLAYER, PLAYER_TOKEN))
                .andExpect(status().isOk());
        verify(roundService).setLaugh(ROUND_ID, PLAYER_ID, PROPOSITION_ID, false);
    }

    @Test
    void testLaugh_errors() throws Exception {
        mvc.perform(MockMvcRequestBuilders.put(LAUGH_PATH, ROUND_ID, PROPOSITION_ID).header(HEADER_PLAYER, OTHER_TOKEN))
                .andExpect(status().isForbidden());
        verifyNoInteractions(roundService);

        when(roundService.setLaugh(any(), any(), any(), anyBoolean()))
                .thenThrow(new RoundError.IllegalOperationException())
                .thenThrow(new RoundError.IllegalStateException())
                .thenThrow(new PropositionError.NotFoundException(PROPOSITION_ID));
        for (int expected : new int[]{403, 425, 404}) {
            mvc.perform(MockMvcRequestBuilders.put(LAUGH_PATH, ROUND_ID, PROPOSITION_ID).header(HEADER_PLAYER, PLAYER_TOKEN))
                    .andExpect(status().is(expected));
        }
    }

    @Test
    void testGuessAuthors_204() throws Exception {
        guessAuthors(PLAYER_TOKEN, "[{\"propositionId\":\"a\",\"playerId\":\"1\"}]").andExpect(status().isNoContent());
        guessAuthors(PLAYER_TOKEN, "[]").andExpect(status().isNoContent());

        verify(roundService).guessAuthors(ROUND_ID, PLAYER_ID, Map.of("a", "1"));
        verify(roundService).guessAuthors(ROUND_ID, PLAYER_ID, Map.of());
    }

    @Test
    void testGuessAuthors_400_malformed() throws Exception {
        for (String guesses : List.of("null", "[null]", "[{\"propositionId\":\"a\"}]", "[{\"playerId\":\"1\"}]",
                "[{\"propositionId\":\"a\",\"playerId\":\"1\"},{\"propositionId\":\"a\",\"playerId\":\"2\"}]")) {
            guessAuthors(PLAYER_TOKEN, guesses).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(roundService);
    }

    @Test
    void testGuessAuthors_errors() throws Exception {
        guessAuthors(OTHER_TOKEN, "[]").andExpect(status().isForbidden());

        doThrow(new RoundError.InvalidGuessException("x")).doThrow(new RoundError.IllegalOperationException())
                .doThrow(new RoundError.ConflictException("over")).when(roundService).guessAuthors(any(), any(), any());
        for (int expected : new int[]{400, 403, 409}) {
            guessAuthors(PLAYER_TOKEN, "[]").andExpect(status().is(expected));
        }
    }

    private ResultActions guessAuthors(String token, String guesses) throws Exception {
        return mvc.perform(MockMvcRequestBuilders.put("/api/rounds/{roundId}/author-guesses", ROUND_ID)
                .content("{\"guesses\":" + guesses + "}")
                .header(HEADER_PLAYER, token)
                .contentType(MediaType.APPLICATION_JSON));
    }
    //endregion
}
