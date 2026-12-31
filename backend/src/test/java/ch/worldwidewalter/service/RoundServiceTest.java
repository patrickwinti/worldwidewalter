package ch.worldwidewalter.service;

import ch.worldwidewalter.model.Deck;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Language;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.model.Prompt;
import ch.worldwidewalter.model.Round;
import ch.worldwidewalter.utils.RoundTransaction;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.util.*;
import java.util.Map.Entry;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static ch.worldwidewalter.TestHelper.*;
import static ch.worldwidewalter.TimeHelper.disableFixedClocked;
import static ch.worldwidewalter.TimeHelper.enableFixedClocked;
import static ch.worldwidewalter.TimeHelper.offsetFixedClockBy;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@SpringBootTest
class RoundServiceTest {
    private static final String GAME_ID = "GAME ID";
    
    @Autowired
    private RoundService roundService;
    @MockitoBean
    private EntityService entityService;
    @MockitoBean
    private EvaluationService evaluationService;
    
    @AfterEach
    void tearDown() {
        disableFixedClocked();
    }
    
    @Test
    void addPropositionThatAlreadyExists() {
        var game = mockRoundInRepository(TWO_WALTER_PROMPT);
        var players = List.of(createPlayer(), createPlayer(), createPlayer());
        when(entityService.isPlayerActiveInRound(any(), any())).thenReturn(true);
        players.forEach(player -> {
            game.registerPlayer(player);
            game.moveToActivePlayers(player);
        });
        var round = Objects.requireNonNull(game.getCurrentRound());
        roundService.submitProposition(round.getId(), players.get(0).getId(), List.of("Wasser", "Gummi"));
        roundService.submitProposition(round.getId(), players.get(1).getId(), List.of("WASSER", "gummi"));
        roundService.submitProposition(round.getId(), players.get(2).getId(), List.of("Wasser ", "  gummi"));
        assertEquals(1, round.getPropositions().size());
        assertEquals(3, round.getPropositions().get(0).getPlayerIds().size());
        
        assertEquals(players.get(0).getId(), round.getPropositions().get(0).getPlayerIds().get(0));
        assertEquals(players.get(1).getId(), round.getPropositions().get(0).getPlayerIds().get(1));
        assertEquals(players.get(2).getId(), round.getPropositions().get(0).getPlayerIds().get(2));
    }
    
    @Test
    void submitProposition_mergesDuplicatesByTheRulesOfTheGamesLanguage() {
        enableFixedClocked();
        var game = mockRoundInRepository(new Game(GAME_ID, 3, MAX_NUMBER_OF_PLAYERS, NUMBER_OF_ROUNDS_PER_TURN,
                Language.DE, Deck.STANDARD, PROMPTS), createRound().getPrompt());
        var round = Objects.requireNonNull(game.getCurrentRound());
        var sphinx = Objects.requireNonNull(round.getSphinx());
        var players = registerActivePlayers(game, 3);
        
        roundService.submitProposition(round.getId(), sphinx.getId(), List.of("Der Käse!"));
        roundService.submitProposition(round.getId(), players.get(0).getId(), List.of("kaese"));
        roundService.submitProposition(round.getId(), players.get(1).getId(), List.of("the Käse"));
        // A retry, although by now the answer is shown in the spelling of the sphinx.
        roundService.submitProposition(round.getId(), players.get(0).getId(), List.of("kaese"));
        
        assertEquals(List.of(List.of(sphinx.getId(), players.get(0).getId()), List.of(players.get(1).getId())),
                round.getPropositions().stream().map(proposition -> List.copyOf(proposition.getPlayerIds())).toList());
        assertEquals(List.of("Der Käse!"), round.getPropositions().getFirst().getGaps());
    }
    
    @Test
    void submitProposition_identicalResubmissionIsIdempotent() {
        enableFixedClocked();
        var game = mockRoundInRepository(TWO_WALTER_PROMPT);
        var round = Objects.requireNonNull(game.getCurrentRound());
        var players = registerActivePlayers(game, 3);
        
        roundService.submitProposition(round.getId(), players.get(0).getId(), List.of("Wasser", "Gummi"));
        roundService.submitProposition(round.getId(), players.get(0).getId(), List.of("wasser ", "Gummi"));
        
        assertEquals(1, round.getPropositions().size());
        assertEquals(List.of(players.get(0).getId()), round.getPropositions().get(0).getPlayerIds());
        assertFalse(game.hasAllPropositions(round));
    }
    
    @Test
    void submitProposition_retryOfLastPropositionSucceedsAfterPhaseClosed() {
        var ctx = startSelectionPhase();
        var last = ctx.players.get(2);
        var gaps = ctx.propositionOf(last).getGaps();
        
        assertDoesNotThrow(() -> roundService.submitProposition(ctx.round.getId(), last.getId(), gaps));
        assertEquals(4, ctx.round.getPropositions().size());
    }
    
    @Test
    void submitProposition_differentSecondPropositionIsRejected() {
        enableFixedClocked();
        var game = mockRoundInRepository();
        var round = Objects.requireNonNull(game.getCurrentRound());
        var players = registerActivePlayers(game, 3);
        
        roundService.submitProposition(round.getId(), players.get(0).getId(), List.of("Wasser"));
        assertThrows(RoundError.ConflictException.class,
                () -> roundService.submitProposition(round.getId(), players.get(0).getId(), List.of("Feuer")));
        
        assertEquals(1, round.getPropositions().size());
        assertEquals(List.of("Wasser"), round.getPropositions().get(0).getGaps());
    }
    
    @Test
    void submitProposition_afterDeadlineIsRejected() {
        enableFixedClocked();
        var game = mockRoundInRepository();
        var round = Objects.requireNonNull(game.getCurrentRound());
        var players = registerActivePlayers(game, 3);
        offsetFixedClockBy(DEFAULT_PROPOSITION_DURATION.plus(DEFAULT_SPHINX_EXTRA_TIME));
        
        assertThrows(RoundError.ConflictException.class,
                () -> roundService.submitProposition(round.getId(), players.get(0).getId(), List.of("Wasser")));
        assertTrue(round.getPropositions().isEmpty());
    }
    
    @Test
    void testSubmitProposition_NoSphinx() {
        var game = createGame(GAME_ID);
        var round = createRound();
        game.addRound(round);
        when(entityService.editRound(eq(round.getId()), any())).thenAnswer(invocationOnMock -> {
            var lambda = invocationOnMock.getArgument(1, RoundTransaction.class);
            return lambda.transactionalChange(game, round);
        });
        when(entityService.getRound(round.getId())).thenReturn(round);
        when(entityService.getGameForRound(round.getId())).thenReturn(game);
        var players = List.of(createPlayer(), createPlayer(), createPlayer());
        when(entityService.isPlayerActiveInRound(any(), any())).thenReturn(true);
        
        assertThrows(RoundError.IllegalStateException.class, () -> roundService.submitProposition(round.getId(), players.get(0).getId(), List.of("Wasser")));
    }
    
    @Test
    void testSelectSphinx() {
        int roundsInTurn = 3;
        Game game = createGame(roundsInTurn);
        var alice = createPlayer("Alice");
        var bob = createPlayer("Bob");
        var charlie = createPlayer("Charlie");
        var dave = createPlayer("Dave");
        game.addRound(createRound());
        
        game.setSphinxCandidates(Stream.of(alice, bob, charlie, dave)
                .peek(game::registerPlayer)
                .peek(game::moveToActivePlayers)
                .map(player -> Map.entry(player, player == bob ? roundsInTurn - 1 : roundsInTurn))
                .collect(Collectors.toMap(Entry::getKey, Entry::getValue)));
        
        roundService.selectSphinx(game);
        Player selected = Objects.requireNonNull(game.getCurrentRound()).getSphinx();
        Map<Player, Integer> candidates = game.getSphinxCandidates();
        assertEquals("Bob", Objects.requireNonNull(selected).getName());
        assertEquals(roundsInTurn, candidates.get(alice));
        assertEquals(1, candidates.get(bob));
        assertEquals(roundsInTurn, candidates.get(charlie));
        assertEquals(roundsInTurn, candidates.get(dave));
        
        game.addRound(createRound());
        Stream.of(alice, bob, charlie, dave).forEach(game::moveToActivePlayers);
        roundService.selectSphinx(game);
        selected = Objects.requireNonNull(game.getCurrentRound()).getSphinx();
        candidates = game.getSphinxCandidates();
        assertEquals("Bob", Objects.requireNonNull(selected).getName());
        assertEquals(roundsInTurn, candidates.get(alice));
        assertFalse(candidates.containsKey(bob));
        assertEquals(roundsInTurn, candidates.get(charlie));
        assertEquals(roundsInTurn, candidates.get(dave));
        
        game.addRound(createRound());
        Stream.of(alice, bob, charlie, dave).forEach(game::moveToActivePlayers);
        roundService.selectSphinx(game);
        selected = Objects.requireNonNull(game.getCurrentRound()).getSphinx();
        candidates = game.getSphinxCandidates();
        assertNotEquals("Bob", Objects.requireNonNull(selected).getName());
        assertTrue(candidates.containsValue(roundsInTurn - 1));
        assertFalse(candidates.containsKey(bob));
    }
    
    @Test
    void testSelectSphinx_NotEnoughPlayers() {
        int roundsInTurn = 3;
        Game game = createGame(roundsInTurn);
        var alice = createPlayer("Alice");
        var bob = createPlayer("Bob");
        game.addRound(createRound());
        
        game.setSphinxCandidates(Stream.of(alice, bob)
                .peek(game::registerPlayer)
                .peek(game::moveToActivePlayers)
                .map(player -> Map.entry(player, player == bob ? roundsInTurn - 1 : roundsInTurn))
                .collect(Collectors.toMap(Entry::getKey, Entry::getValue)));
        
        roundService.selectSphinx(game);
        assertNull(Objects.requireNonNull(game.getCurrentRound()).getSphinx());
        var charlie = createPlayer("Charlie");
        var dave = createPlayer("Dave");
        game.registerPlayer(charlie);
        game.moveToActivePlayers(charlie);
        game.registerPlayer(dave);
        game.moveToActivePlayers(dave);
        roundService.selectSphinx(game);
        assertEquals(bob, Objects.requireNonNull(game.getCurrentRound()).getSphinx());
    }
    
    @Test
    void testSelectSphinx_notActiveAnymore() {
        int roundsInTurn = 3;
        Game game = createGame(roundsInTurn);
        var alice = createPlayer("Alice");
        var bob = createPlayer("Bob");
        var charlie = createPlayer("Charlie");
        var dave = createPlayer("Dave");
        game.addRound(createRound());
        
        game.setSphinxCandidates(Stream.of(alice, bob, charlie, dave)
                .peek(game::registerPlayer)
                .peek(game::moveToActivePlayers)
                .map(player -> Map.entry(player, player == bob ? roundsInTurn - 1 : roundsInTurn))
                .collect(Collectors.toMap(Entry::getKey, Entry::getValue)));
        
        roundService.selectSphinx(game);
        Player selected = Objects.requireNonNull(game.getCurrentRound()).getSphinx();
        Map<Player, Integer> candidates = game.getSphinxCandidates();
        assertEquals("Bob", Objects.requireNonNull(selected).getName());
        assertEquals(roundsInTurn, candidates.get(alice));
        assertEquals(1, candidates.get(bob));
        assertEquals(roundsInTurn, candidates.get(charlie));
        assertEquals(roundsInTurn, candidates.get(dave));
        
        roundService.selectSphinx(game);
        selected = Objects.requireNonNull(game.getCurrentRound()).getSphinx();
        candidates = game.getSphinxCandidates();
        assertEquals("Bob", Objects.requireNonNull(selected).getName());
        assertEquals(roundsInTurn, candidates.get(alice));
        assertEquals(1, candidates.get(bob));
        assertEquals(roundsInTurn, candidates.get(charlie));
        assertEquals(roundsInTurn, candidates.get(dave));
        
    }
    
    @Test
    void testSelectSphinx_sphinxSelected() {
        int roundsInTurn = 8;
        Game game = createGame(roundsInTurn);
        var alice = createPlayer("Alice");
        var bob = createPlayer("Bob");
        var charlie = createPlayer("Charlie");
        var dave = createPlayer("Dave");
        
        game.setSphinxCandidates(Stream.of(alice, bob, charlie, dave)
                .peek(game::registerPlayer)
                .map(player -> Map.entry(player, player == bob ? roundsInTurn - 1 : roundsInTurn))
                .collect(Collectors.toMap(Entry::getKey, Entry::getValue)));
        
        game.addRound(createRound());
        roundService.selectSphinx(game);
        Player selected = Objects.requireNonNull(game.getCurrentRound()).getSphinx();
        assertNull(selected);
        
        Stream.of(alice, bob, charlie, dave).forEach(game::moveToActivePlayers);
        
        roundService.selectSphinx(game);
        selected = Objects.requireNonNull(game.getCurrentRound()).getSphinx();
        assertNotNull(selected);
    }
    
    @Test
    void testPropositionsRequestedTooEarly() {
        var game = mockRoundInRepository();
        var round = Objects.requireNonNull(game.getCurrentRound());
        final Player sphinx = round.getSphinx();
        var allPlayers = List.of(createPlayer("Buffy"), createPlayer("Angel"), createPlayer("Spike"), sphinx);
        var propositions = List.of("Holy Water", "Scowl", "Hydrogen Peroxide", "Beer");
        when(entityService.isPlayerActiveInRound(eq(round.getId()), any())).thenReturn(true);
        
        allPlayers.forEach(player -> {
            game.registerPlayer(player);
            game.moveToActivePlayers(player);
        });
        
        for (int i = 0; i < allPlayers.size(); i++) {
            final var player = allPlayers.get(i);
            assertThrows(RoundError.IllegalStateException.class, () -> roundService.getRoundReadyForSelections(round.getId(), player.getId()));
            round.addProposition(createProposition(player.getId(), propositions.get(i)));
        }
        var result = roundService.getRoundReadyForSelections(round.getId(), sphinx.getId());
        assertEquals(round, result);
    }
    
    @Test
    void testPropositionsRequested_GameNotFound() {
        var roundId = "round-1";
        var playerId = "Chuck Norris does not need an id";
        when(entityService.isPlayerActiveInRound(roundId, playerId)).thenReturn(true);
        doThrow(RoundError.NotFoundException.class).when(entityService).getGameForRound(roundId);
        assertThrows(RoundError.NotFoundException.class, () -> roundService.getRoundReadyForSelections(roundId, playerId));
    }
    
    @Test
    void testPropositionsRequested_NoRound() {
        var roundId = "round-1";
        var playerId = "Watermelon";
        when(entityService.isPlayerActiveInRound(roundId, playerId)).thenReturn(true);
        doThrow(RoundError.NotFoundException.class).when(entityService).getGameForRound(roundId);
        assertThrows(RoundError.NotFoundException.class, () -> roundService.getRoundReadyForSelections(roundId, playerId));
    }
    
    @Test
    void testPropositionsRequested_PlayerNotActive() {
        var roundId = "round-1";
        var playerId = "Lorry";
        when(entityService.isPlayerActiveInRound(roundId, playerId)).thenReturn(false);
        assertThrows(PlayerError.NotFoundException.class, () -> roundService.getRoundReadyForSelections(roundId, playerId));
    }
    
    @Test
    void selectProposition_playerNotActive() {
        var roundId = "round-1";
        var playerId = "Lorry";
        var propositionId = "myProp";
        when(entityService.isPlayerActiveInRound(roundId, playerId)).thenReturn(false);
        assertThrows(PlayerError.NotFoundException.class, () -> roundService.selectProposition(roundId, playerId, propositionId));
    }
    
    @Test
    void selectProposition() {
        var ctx = startSelectionPhase();
        var propId = ctx.propositionOf(ctx.players.get(1)).getId();
        roundService.selectProposition(ctx.round.getId(), ctx.players.get(0).getId(), propId);
        
        assertEquals(1, ctx.round.getSelections().size());
        assertEquals(propId, ctx.round.getSelections().get(ctx.players.get(0).getId()));
    }
    
    @Test
    void selectProposition_repeatedSameSelectionScoresOnce() {
        var ctx = startSelectionPhase();
        var selector = ctx.players.get(0);
        var propId = ctx.propositionOf(ctx.players.get(1)).getId();
        when(evaluationService.evaluateSelection(any(), any(), any()))
                .thenAnswer(invocation -> new HashMap<>(Map.of(ctx.players.get(1).getId(), 1)));
        
        roundService.selectProposition(ctx.round.getId(), selector.getId(), propId);
        roundService.selectProposition(ctx.round.getId(), selector.getId(), propId);
        
        verify(evaluationService, times(1)).evaluateSelection(any(), eq(propId), eq(selector.getId()));
        assertEquals(1, ctx.round.getSelections().size());
        assertEquals(Map.of(ctx.players.get(1).getId(), 1), ctx.round.getPointsAwarded());
    }
    
    @Test
    void selectProposition_changedSelectionIsRejected() {
        var ctx = startSelectionPhase();
        var selector = ctx.players.get(0);
        var firstChoice = ctx.propositionOf(ctx.players.get(1)).getId();
        var secondChoice = ctx.propositionOf(ctx.players.get(2)).getId();
        
        roundService.selectProposition(ctx.round.getId(), selector.getId(), firstChoice);
        assertThrows(RoundError.ConflictException.class,
                () -> roundService.selectProposition(ctx.round.getId(), selector.getId(), secondChoice));
        
        verify(evaluationService, times(1)).evaluateSelection(any(), any(), any());
        assertEquals(firstChoice, ctx.round.getSelections().get(selector.getId()));
    }
    
    @Test
    void selectProposition_afterDeadlineIsRejected() {
        var ctx = startSelectionPhase();
        var propId = ctx.propositionOf(ctx.players.get(1)).getId();
        offsetFixedClockBy(DEFAULT_SUBMISSION_DURATION.plusSeconds(1));
        
        assertThrows(RoundError.ConflictException.class,
                () -> roundService.selectProposition(ctx.round.getId(), ctx.players.get(0).getId(), propId));
        
        assertTrue(ctx.round.getSelections().isEmpty());
        verifyNoInteractions(evaluationService);
    }
    
    @Test
    void selectProposition_duringPropositionPhaseIsTooEarly() {
        enableFixedClocked();
        var game = mockRoundInRepository();
        var round = Objects.requireNonNull(game.getCurrentRound());
        var players = registerActivePlayers(game, 3);
        roundService.submitProposition(round.getId(), players.get(0).getId(), List.of("Wasser"));
        var propId = round.getPropositions().get(0).getId();
        
        assertThrows(RoundError.IllegalStateException.class,
                () -> roundService.selectProposition(round.getId(), players.get(1).getId(), propId));
        assertTrue(round.getSelections().isEmpty());
    }
    
    @Test
    void selectProposition_ownUniquePropositionIsRejected() {
        var ctx = startSelectionPhase();
        var selector = ctx.players.get(0);
        var ownPropId = ctx.propositionOf(selector).getId();
        
        assertThrows(RoundError.IllegalOperationException.class,
                () -> roundService.selectProposition(ctx.round.getId(), selector.getId(), ownPropId));
        
        assertTrue(ctx.round.getSelections().isEmpty());
        verifyNoInteractions(evaluationService);
    }
    
    @Test
    void selectProposition_ownSharedPropositionIsAllowed() {
        enableFixedClocked();
        var game = mockRoundInRepository();
        var round = Objects.requireNonNull(game.getCurrentRound());
        var sphinx = Objects.requireNonNull(round.getSphinx());
        var players = registerActivePlayers(game, 3);
        roundService.submitProposition(round.getId(), sphinx.getId(), List.of("Wahrheit"));
        roundService.submitProposition(round.getId(), players.get(0).getId(), List.of("Gleich"));
        roundService.submitProposition(round.getId(), players.get(1).getId(), List.of("gleich"));
        roundService.submitProposition(round.getId(), players.get(2).getId(), List.of("Anders"));
        var sharedId = round.findPropositionOf(players.get(0).getId()).orElseThrow().getId();
        
        roundService.selectProposition(round.getId(), players.get(0).getId(), sharedId);
        
        assertEquals(sharedId, round.getSelections().get(players.get(0).getId()));
    }
    
    @Test
    void selectProposition_isSphinx() {
        var game = mockRoundInRepository(TWO_WALTER_PROMPT);
        var players = List.of(createPlayer(), createPlayer(), createPlayer());
        when(entityService.isPlayerActiveInRound(any(), any())).thenReturn(true);
        players.forEach(player -> {
            game.registerPlayer(player);
            game.moveToActivePlayers(player);
        });
        var round = Objects.requireNonNull(game.getCurrentRound());
        var sphinxId = Objects.requireNonNull(round.getSphinx()).getId();
        roundService.submitProposition(round.getId(), players.get(0).getId(), List.of("Wasser", "Gummi"));
        var propId = round.getPropositions().get(0).getId();
        
        assertThrows(RoundError.IllegalOperationException.class, () -> roundService.selectProposition(round.getId(), sphinxId, propId));
    }
    
    @Test
    void selectProposition_notExistingProposition() {
        var game = mockRoundInRepository(TWO_WALTER_PROMPT);
        var players = List.of(createPlayer(), createPlayer(), createPlayer());
        when(entityService.isPlayerActiveInRound(any(), any())).thenReturn(true);
        players.forEach(player -> {
            game.registerPlayer(player);
            game.moveToActivePlayers(player);
        });
        var round = Objects.requireNonNull(game.getCurrentRound());
        roundService.submitProposition(round.getId(), players.get(0).getId(), List.of("Wasser", "Gummi"));
        var propId = "notExistingPropId";
        
        assertThrows(PropositionError.NotFoundException.class, () -> roundService.selectProposition(round.getId(), players.get(0).getId(), propId));
    }
    
    @Test
    void testGetRoundClosedForSelections_IllegalState() {
        when(entityService.isPlayerActiveInRound(any(), any())).thenReturn(true);
        var game = mockRoundInRepository();
        Round round = Objects.requireNonNull(game.getCurrentRound());
        List<Player> players = IntStream
                .range(0, 4)
                .mapToObj(i -> {
                    var player = registerPlayer(game);
                    when(entityService.isPlayerRegisteredInGameOfRound(round.getId(), player.getId())).thenReturn(true);
                    return player;
                }).peek(player -> assertThrows(RoundError.IllegalStateException.class, () -> roundService.getRoundClosedForSelections(round.getId(), player.getId()))).toList();
        
        enableFixedClocked();
        players.forEach(player -> {
            game.moveToActivePlayers(player);
            assertThrows(RoundError.IllegalStateException.class, () -> roundService.getRoundClosedForSelections(round.getId(), player.getId()));
            round.addProposition(createProposition(player.getId(), "Test"));
            round.addSelection(player.getId(), UUID.randomUUID().toString());
        });
        
        final String anyPlayerId = players.get(0).getId();
        assertEquals(round, roundService.getRoundClosedForSelections(round.getId(), anyPlayerId));
        offsetFixedClockBy(DEFAULT_PROPOSITION_DURATION.plus(DEFAULT_SUBMISSION_DURATION));
    }
    
    @Test
    void testGetRoundClosedForSelections_UnknownPlayer() {
        var game = mockRoundInRepository();
        Round round = Objects.requireNonNull(game.getCurrentRound());
        IntStream.range(0, 4).forEach(i -> registerPlayer(game));
        round.setSphinx(getRandomPlayer(game));
        
        assertThrows(PlayerError.NotFoundException.class, () -> roundService.getRoundClosedForSelections(round.getId(), "player"));
    }
    
    @Test
    void testGetRoundClosedForSelections_GameNotFound() {
        String id = "any";
        doThrow(GameError.NotFoundException.class).when(entityService).getGameForRound(id);
        when(entityService.isPlayerActiveInRound(any(), any())).thenReturn(true);
        
        assertThrows(GameError.NotFoundException.class, () -> roundService.getRoundClosedForSelections(id, "player"));
    }
    
    @Test
    void testGetRoundClosedForSelections_ValidRound() {
        when(entityService.isPlayerActiveInRound(any(), any())).thenReturn(true);
        var game = mockRoundInRepository();
        Round round = Objects.requireNonNull(game.getCurrentRound());
        List<Player> players = IntStream.range(0, 4).mapToObj(i -> registerPlayer(game)).toList();
        players.forEach(player -> {
            game.moveToActivePlayers(player);
            when(entityService.isPlayerRegisteredInGameOfRound(round.getId(), player.getId())).thenReturn(true);
            assertThrows(RoundError.IllegalStateException.class, () -> roundService.getRoundClosedForSelections(round.getId(), player.getId()));
            round.addProposition(createProposition(player.getId(), "Test"));
            round.addSelection(player.getId(), UUID.randomUUID().toString());
        });
        
        players.forEach(player -> assertEquals(round, roundService.getRoundClosedForSelections(round.getId(), player.getId())));
    }
    
    @Test
    void selectProposition_propositionOfInactivePlayer() {
        var game = mock(Game.class);
        var round = mock(Round.class);
        var roundId = "roundId";
        var pId1 = "pid1";
        var pId2 = "pid2";
        
        when(round.getId()).thenReturn(roundId);
        when(entityService.isPlayerActiveInRound(any(), eq(pId1))).thenReturn(true);
        when(round.isSphinx(pId1)).thenReturn(false);
        when(round.hasProposition(any())).thenReturn(true);
        when(entityService.getGameForRound(any())).thenReturn(game);
        when(entityService.getRound(roundId)).thenReturn(round);
        when(evaluationService.evaluateSelection(any(), any(), any())).thenReturn(new HashMap<>(Map.of(pId1, 0, pId2, 1)));
        when(entityService.editRound(eq(round.getId()), any())).thenAnswer(invocationOnMock -> {
            var lambda = invocationOnMock.getArgument(1, RoundTransaction.class);
            return lambda.transactionalChange(game, round);
        });
        
        when(game.canAcceptSelectionForRound(round)).thenReturn(true);
        when(game.hasActivePlayer(pId1)).thenReturn(true);
        when(game.hasActivePlayer(pId2)).thenReturn(true);
        roundService.selectProposition(roundId, pId1, "1");
        verify(game).addPoints(Map.of(pId1, 0, pId2, 1));
        
        reset(game);
        when(game.canAcceptSelectionForRound(round)).thenReturn(true);
        when(game.hasActivePlayer(pId1)).thenReturn(true);
        when(game.hasActivePlayer(pId2)).thenReturn(false);
        roundService.selectProposition(roundId, pId1, "1");
        verify(game).addPoints(Map.of(pId1, 0));
    }
    
    /**
     * Registers the given number of active players on top of the round's sphinx.
     */
    private List<Player> registerActivePlayers(Game game, int count) {
        when(entityService.isPlayerActiveInRound(any(), any())).thenReturn(true);
        return IntStream.range(0, count).mapToObj(i -> {
            var player = registerPlayer(game);
            game.moveToActivePlayers(player);
            return player;
        }).toList();
    }
    
    /**
     * Sets up a round with a sphinx and three players under a fixed clock, all of whom submit a
     * distinct proposition, so the round is in its selection phase.
     */
    private RunningRound startSelectionPhase() {
        enableFixedClocked();
        var game = mockRoundInRepository();
        var round = Objects.requireNonNull(game.getCurrentRound());
        var sphinx = Objects.requireNonNull(round.getSphinx());
        var players = registerActivePlayers(game, 3);
        roundService.submitProposition(round.getId(), sphinx.getId(), List.of("Wahrheit"));
        for (int i = 0; i < players.size(); i++) {
            roundService.submitProposition(round.getId(), players.get(i).getId(), List.of("Luege " + i));
        }
        assertTrue(game.canAcceptSelectionForRound(round));
        return new RunningRound(game, round, players);
    }
    
    private record RunningRound(Game game, Round round, List<Player> players) {
        ch.worldwidewalter.model.Proposition propositionOf(Player player) {
            return round.findPropositionOf(player.getId()).orElseThrow();
        }
    }
    
    private Game mockRoundInRepository() {
        return mockRoundInRepository(createRound().getPrompt());
    }
    
    /** The prompt decides how many gaps a submission must have; see RoundServiceImpl#submitProposition. */
    private Game mockRoundInRepository(Prompt prompt) {
        return mockRoundInRepository(createGame(GAME_ID), prompt);
    }
    
    private Game mockRoundInRepository(Game game, Prompt prompt) {
        var round = createRound(prompt);
        var sphinx = registerPlayer(game);
        game.addRound(round);
        game.moveToActivePlayers(sphinx);
        round.setSphinx(sphinx);
        when(entityService.editRound(eq(round.getId()), any())).thenAnswer(invocationOnMock -> {
            var lambda = invocationOnMock.getArgument(1, RoundTransaction.class);
            return lambda.transactionalChange(game, round);
        });
        when(entityService.getRound(round.getId())).thenReturn(round);
        when(entityService.getGameForRound(round.getId())).thenReturn(game);
        return game;
    }

    //region gaps must fit the prompt
    @Test
    void submitProposition_tooManyGaps() {
        var round = roundWithActivePlayers();
        var playerId = round.players().get(0).getId();
        assertThrows(PropositionError.InvalidException.class,
                () -> roundService.submitProposition(round.id(), playerId, List.of("a", "b", "c")));
        assertTrue(round.round().getPropositions().isEmpty());
    }
    
    @Test
    void submitProposition_tooFewGaps() {
        var round = roundWithActivePlayers();
        var playerId = round.players().get(0).getId();
        assertThrows(PropositionError.InvalidException.class,
                () -> roundService.submitProposition(round.id(), playerId, List.of("a")));
        assertTrue(round.round().getPropositions().isEmpty());
    }
    
    @Test
    void submitProposition_allGapsBlank() {
        var round = roundWithActivePlayers();
        var playerId = round.players().get(0).getId();
        assertThrows(PropositionError.InvalidException.class,
                () -> roundService.submitProposition(round.id(), playerId, List.of("", "  ")));
        assertTrue(round.round().getPropositions().isEmpty());
    }
    
    @Test
    void submitProposition_onlyInvisibleCharacters() {
        var round = roundWithActivePlayers();
        var playerId = round.players().get(0).getId();
        assertThrows(PropositionError.InvalidException.class,
                () -> roundService.submitProposition(round.id(), playerId, List.of("\u200B", "\u3164 \u00A0")));
        assertTrue(round.round().getPropositions().isEmpty());
    }
    
    @Test
    void submitProposition_nullGap() {
        var round = roundWithActivePlayers();
        var playerId = round.players().get(0).getId();
        assertThrows(PropositionError.InvalidException.class,
                () -> roundService.submitProposition(round.id(), playerId, Arrays.asList("a", null)));
        assertTrue(round.round().getPropositions().isEmpty());
    }
    
    @Test
    void submitProposition_oneBlankGapIsAccepted() {
        // The frontend lets a player send as soon as one walter is filled.
        var round = roundWithActivePlayers();
        var playerId = round.players().get(0).getId();
        roundService.submitProposition(round.id(), playerId, List.of("Wasser", ""));
        assertEquals(1, round.round().getPropositions().size());
    }
    
    private record ActiveRound(Round round, List<Player> players) {
        String id() {
            return round.getId();
        }
    }
    
    private ActiveRound roundWithActivePlayers() {
        var game = mockRoundInRepository(TWO_WALTER_PROMPT);
        var players = List.of(createPlayer(), createPlayer(), createPlayer());
        when(entityService.isPlayerActiveInRound(any(), any())).thenReturn(true);
        players.forEach(player -> {
            game.registerPlayer(player);
            game.moveToActivePlayers(player);
        });
        return new ActiveRound(Objects.requireNonNull(game.getCurrentRound()), players);
    }
    //endregion

    @Test
    void selectSphinx_startsNewCycleWhenEveryRemainingCandidateIsGone() {
        Game game = createGame();
        var players = Stream.of("Alice", "Bob", "Charlie", "Dave", "Eve").map(name -> createPlayer(name)).toList();
        players.forEach(game::registerPlayer);
        var absent = players.get(4);
        // Everybody else has been the sphinx in this cycle already.
        game.setSphinxCandidates(new HashMap<>(Map.of(absent, 1)));
        enableFixedClocked();
        game.markPlayerDisconnected(absent.getId());
        offsetFixedClockBy(java.time.Duration.ofSeconds(11));
        game.addRound(createRound());
        players.subList(0, 4).forEach(game::moveToActivePlayers);
        
        roundService.selectSphinx(game);
        
        var sphinx = Objects.requireNonNull(game.getCurrentRound()).getSphinx();
        assertNotNull(sphinx, "an absent candidate must not block the round");
        assertNotEquals(absent, sphinx);
        assertTrue(game.getSphinxCandidates().containsKey(absent), "the absent player keeps their turn");
    }
    
    @Test
    void selectSphinx_passesOverAPlayerWhoEnteredAndThenDroppedOut() {
        enableFixedClocked();
        var ctx = gameWaitingForItsSphinx();
        // Next in turn, as the others would be the sphinx only after them.
        ctx.game.setSphinxCandidates(ctx.game.getAllPlayers()
                .collect(Collectors.toMap(player -> player, player -> player == ctx.dropout ? 1 : 2)));
        ctx.game.markPlayerDisconnected(ctx.dropout.getId());
        offsetFixedClockBy(java.time.Duration.ofSeconds(11));

        roundService.selectSphinx(ctx.game);

        var sphinx = Objects.requireNonNull(ctx.game.getCurrentRound()).getSphinx();
        assertNotNull(sphinx);
        assertNotEquals(ctx.dropout.getId(), sphinx.getId(), "there would be no answer to find");
        assertTrue(ctx.game.getSphinxCandidates().keySet().stream()
                .anyMatch(player -> player.getId().equals(ctx.dropout.getId())), "they keep their turn");
    }

    @Test
    void selectSphinx_startsNewCycleWhenTheOnlyRemainingCandidateDroppedOut() {
        enableFixedClocked();
        var ctx = gameWaitingForItsSphinx();
        ctx.game.markPlayerDisconnected(ctx.dropout.getId());
        ctx.game.setSphinxCandidates(new HashMap<>(Map.of(ctx.dropout, 1)));
        offsetFixedClockBy(java.time.Duration.ofSeconds(11));

        roundService.selectSphinx(ctx.game);

        var sphinx = Objects.requireNonNull(ctx.game.getCurrentRound()).getSphinx();
        assertNotNull(sphinx, "the dropout must not block the round");
        assertNotEquals(ctx.dropout.getId(), sphinx.getId());
    }

    @Test
    void selectSphinx_stillPicksAPlayerWithinTheGracePeriod() {
        enableFixedClocked();
        var ctx = gameWaitingForItsSphinx();
        ctx.game.markPlayerDisconnected(ctx.dropout.getId());
        ctx.game.setSphinxCandidates(new HashMap<>(Map.of(ctx.dropout, 1)));
        offsetFixedClockBy(java.time.Duration.ofSeconds(9));

        roundService.selectSphinx(ctx.game);

        assertEquals(ctx.dropout, Objects.requireNonNull(ctx.game.getCurrentRound()).getSphinx());
    }

    @Test
    void selectSphinx_picksAtRandomAmongThoseWhoAreDue() {
        var picked = new HashSet<String>();
        IntStream.range(0, 200).forEach(i -> {
            var game = gameWaitingForItsSphinx().game;
            roundService.selectSphinx(game);
            picked.add(Objects.requireNonNull(game.getCurrentRound()).getSphinx().getName());
        });

        assertEquals(Set.of("Alice", "Bob", "Charlie", "Dave"), picked);
    }

    @Test
    void selectSphinx_givesEverybodyATurnAndNobodyTwoInARow() {
        IntStream.range(0, 50).forEach(i -> {
            var game = gameWaitingForItsSphinx().game;
            var sphinxes = new ArrayList<Player>();
            for (int number = 0; number < 12; number++) {
                if (number > 0) {
                    var players = game.getAllPlayers().toList();
                    game.addRound(createRound());
                    players.forEach(game::moveToActivePlayers);
                }
                roundService.selectSphinx(game);
                sphinxes.add(Objects.requireNonNull(game.getCurrentRound()).getSphinx());
            }
            for (int number = 1; number < sphinxes.size(); number++) {
                assertNotEquals(sphinxes.get(number - 1), sphinxes.get(number));
            }
            for (int cycle = 0; cycle < 3; cycle++) {
                assertEquals(4, Set.copyOf(sphinxes.subList(cycle * 4, cycle * 4 + 4)).size());
            }
        });
    }

    @Test
    void selectSphinx_repeatsThePreviousOneOnlyIfNobodyElseIsDue() {
        var ctx = gameWaitingForItsSphinx();
        ctx.game.setSphinxCandidates(new HashMap<>(Map.of(ctx.dropout, 2)));
        roundService.selectSphinx(ctx.game);
        var players = ctx.game.getAllPlayers().toList();
        ctx.game.addRound(createRound());
        players.forEach(ctx.game::moveToActivePlayers);

        roundService.selectSphinx(ctx.game);

        assertEquals(ctx.dropout, Objects.requireNonNull(ctx.game.getCurrentRound()).getSphinx());
    }

    private record WaitingGame(Game game, Player dropout) {
    }

    /** Four players have entered the round, which has no sphinx yet. */
    private static WaitingGame gameWaitingForItsSphinx() {
        Game game = createGame();
        var players = Stream.of("Alice", "Bob", "Charlie", "Dave").map(name -> createPlayer(name)).toList();
        players.forEach(game::registerPlayer);
        game.addRound(createRound());
        players.forEach(game::moveToActivePlayers);
        return new WaitingGame(game, players.get(1));
    }

    @Test
    void presentPlayerCanStillAnswerAfterAnAuthorDisappeared() {
        enableFixedClocked();
        var game = mockRoundInRepository();
        var round = Objects.requireNonNull(game.getCurrentRound());
        var sphinx = Objects.requireNonNull(round.getSphinx());
        var players = registerActivePlayers(game, 3);
        roundService.submitProposition(round.getId(), players.get(0).getId(), List.of("Weg"));
        game.markPlayerDisconnected(players.get(0).getId());
        offsetFixedClockBy(java.time.Duration.ofSeconds(11));
        roundService.submitProposition(round.getId(), sphinx.getId(), List.of("Wahrheit"));
        roundService.submitProposition(round.getId(), players.get(1).getId(), List.of("Luege"));
        
        assertTrue(round.acceptsPropositions(), "the third present player still owes an answer");
        assertDoesNotThrow(() -> roundService.submitProposition(round.getId(), players.get(2).getId(), List.of("Spaet")));
        assertFalse(round.acceptsPropositions());
        assertEquals(4, round.getPropositions().size());
    }
    
    @Test
    void everyVoteCountsAfterTheSphinxLeft() {
        var ctx = startSelectionPhase();
        var sphinxId = Objects.requireNonNull(ctx.round.getSphinx()).getId();
        var sphinxAnswer = ctx.round.findPropositionOf(sphinxId).orElseThrow().getId();
        ctx.game.removePlayer(sphinxId);
        
        ctx.players.forEach(player -> assertDoesNotThrow(
                () -> roundService.selectProposition(ctx.round.getId(), player.getId(), sphinxAnswer)));
        
        assertEquals(3, ctx.round.getSelections().size());
        assertTrue(ctx.game.isRoundFinished(ctx.round));
    }
    
    @Test
    void finishedRoundStaysFinishedWhenAnAbsentPlayerReturns() {
        var ctx = startSelectionPhase();
        var absent = ctx.players.get(2).getId();
        var choice = ctx.round.findPropositionOf(Objects.requireNonNull(ctx.round.getSphinx()).getId()).orElseThrow().getId();
        ctx.game.markPlayerDisconnected(absent);
        offsetFixedClockBy(java.time.Duration.ofSeconds(11));
        roundService.selectProposition(ctx.round.getId(), ctx.players.get(0).getId(), choice);
        roundService.selectProposition(ctx.round.getId(), ctx.players.get(1).getId(), choice);
        assertTrue(ctx.game.isRoundFinished(ctx.round));
        
        ctx.game.markPlayerConnected(absent);
        
        assertTrue(ctx.game.isRoundFinished(ctx.round));
        // Not "too early": the client would keep waiting for a selection that is over.
        assertThrows(RoundError.ConflictException.class,
                () -> roundService.getRoundReadyForSelections(ctx.round.getId(), absent));
    }
    
    @Test
    void submitProposition_openVotingOnceBothPresentPlayersAnswered() {
        var ctx = startThreePlayerRoundWithOneAbsent();
        
        roundService.submitProposition(ctx.round.getId(), ctx.players.get(0).getId(), List.of("Weg"));
        roundService.submitProposition(ctx.round.getId(), ctx.players.get(1).getId(), List.of("Luege"));
        
        assertFalse(ctx.round.acceptsPropositions());
        assertTrue(ctx.game.canAcceptSelectionForRound(ctx.round));
        
        // The first player is the sphinx, so the vote of the other one is the only one to wait for.
        roundService.selectProposition(ctx.round.getId(), ctx.players.get(1).getId(),
                ctx.propositionOf(ctx.players.get(0)).getId());
        assertTrue(ctx.round.isFinished());
        assertEquals(1, ctx.game.getMissingPlayersCount());
    }
    
    @Test
    void submitProposition_oneAnswerDoesNotOpenVoting() {
        var ctx = startThreePlayerRoundWithOneAbsent();
        ctx.game.markPlayerDisconnected(ctx.players.get(1).getId());
        offsetFixedClockBy(java.time.Duration.ofSeconds(22));
        
        roundService.submitProposition(ctx.round.getId(), ctx.players.get(0).getId(), List.of("Weg"));
        
        assertTrue(ctx.round.acceptsPropositions(), "there would be nothing to pick from");
    }
    
    @Test
    void submitProposition_timerClosesPhaseWhileThirdPlayerStaysAbsent() {
        var ctx = startThreePlayerRoundWithOneAbsent();
        roundService.submitProposition(ctx.round.getId(), ctx.players.get(0).getId(), List.of("Weg"));
        
        offsetFixedClockBy(DEFAULT_PROPOSITION_DURATION.plusSeconds(1));
        
        assertThrows(RoundError.ConflictException.class,
                () -> roundService.submitProposition(ctx.round.getId(), ctx.players.get(1).getId(), List.of("Luege")));
        assertTrue(ctx.game.canAcceptSelectionForRound(ctx.round));
    }
    
    @Test
    void selectProposition_isTooEarlyWhileThirdPlayerIsAbsent() {
        var ctx = startThreePlayerRoundWithOneAbsent();
        roundService.submitProposition(ctx.round.getId(), ctx.players.get(0).getId(), List.of("Weg"));
        var propositionId = ctx.propositionOf(ctx.players.get(0)).getId();
        
        // Too early, not a conflict: the selection phase is yet to come.
        assertThrows(RoundError.IllegalStateException.class,
                () -> roundService.selectProposition(ctx.round.getId(), ctx.players.get(1).getId(), propositionId));
    }
    
    /**
     * Sets up a running round of a three-player game (sphinx included) under a fixed clock, whose
     * last player has been gone for longer than the disconnect grace.
     */
    private RunningRound startThreePlayerRoundWithOneAbsent() {
        enableFixedClocked();
        var game = mockRoundInRepository(new Game(GAME_ID, 3, MAX_NUMBER_OF_PLAYERS, NUMBER_OF_ROUNDS_PER_TURN,
                Language.EN, Deck.STANDARD, PROMPTS), createRound().getPrompt());
        var round = Objects.requireNonNull(game.getCurrentRound());
        var sphinx = Objects.requireNonNull(round.getSphinx());
        var others = registerActivePlayers(game, 2);
        game.markPlayerDisconnected(others.get(1).getId());
        offsetFixedClockBy(java.time.Duration.ofSeconds(11));
        return new RunningRound(game, round, List.of(sphinx, others.get(0), others.get(1)));
    }
}
