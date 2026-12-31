package ch.worldwidewalter.service;

import ch.worldwidewalter.repository.PromptRepository;
import ch.worldwidewalter.model.Deck;
import ch.worldwidewalter.model.Game;
import ch.worldwidewalter.model.Language;
import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.model.Round;
import ch.worldwidewalter.utils.GameTransaction;
import ch.worldwidewalter.utils.RandomProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.stream.IntStream;

import static ch.worldwidewalter.TestHelper.*;
import static ch.worldwidewalter.TimeHelper.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest
class GameServiceTest {
    
    private static final String GAME_ID = "GAME ID";
    private static final String UNKNOWN_PLAYER_ID = "Unknown Player";
    private static final Duration ROUND_DURATION = DEFAULT_PROPOSITION_DURATION;
    
    @Autowired
    private GameService gameService;
    @Autowired
    private PromptRepository promptRepository;
    @MockitoBean
    private EntityService entityService;
    @MockitoBean
    private RandomProvider randomProvider;
    @MockitoBean
    private GameNotifier gameNotifier;

    @AfterEach
    void tearDown() {
        disableFixedClocked();
    }
    
    @Test
    void testAddGameSavesItToRepository() {
        when(randomProvider.getRoomCode()).thenReturn("WXYZ");
        var game = gameService.createGame("Host", Language.DE, Deck.STANDARD, null);
        verify(entityService).saveNewGame(eq(game), anyInt());
        assertNotNull(game.getId());
        assertEquals(Language.DE, game.getLanguage());
        assertTrue(game.isHost(game.getHostId()));
    }

    @Test
    void testCreateGameDrawsFromTheChosenDeck() {
        when(randomProvider.getRoomCode()).thenReturn("WXYZ");
        var dirtyDeck = promptRepository.getPrompts(Language.EN, Deck.DIRTY);

        assertTrue(gameService.createGame("Host", Language.EN, Deck.DIRTY, null).getDeck() == Deck.DIRTY);
        assertTrue(dirtyDeck.contains(gameService.createGame("Host", Language.EN, Deck.DIRTY, null).consumePrompt()));
        assertFalse(dirtyDeck.contains(gameService.createGame("Host", Language.EN, Deck.STANDARD, null).consumePrompt()));
    }

    @Test
    void testCreateGameRetriesOnRoomCodeCollision() {
        when(randomProvider.getRoomCode()).thenReturn("TAKN", "TAKN", "FREE");
        // First two attempts collide with an existing game, the third succeeds.
        doThrow(new GameError.ExistAlready())
                .doThrow(new GameError.ExistAlready())
                .doNothing()
                .when(entityService).saveNewGame(any(Game.class), anyInt());

        var game = gameService.createGame("Host", Language.DE, Deck.STANDARD, null);

        assertEquals("FREE", game.getId());
        verify(randomProvider, times(3)).getRoomCode();
    }

    @Test
    void testCreateGameRefusedWhenTheServerIsFull() {
        when(randomProvider.getRoomCode()).thenReturn("FULL");
        doThrow(new GameError.TooManyOpenGamesException()).when(entityService).saveNewGame(any(Game.class), anyInt());

        assertThrows(GameError.TooManyOpenGamesException.class, () -> gameService.createGame("Host", Language.DE, Deck.STANDARD, null));
        // A full server is not a room code collision: no pointless retries.
        verify(entityService, times(1)).saveNewGame(any(Game.class), anyInt());
    }

    @Test
    void testCreateGameThrowsWhenNoFreeRoomCodeFound() {
        when(randomProvider.getRoomCode()).thenReturn("TAKN");
        doThrow(new GameError.ExistAlready()).when(entityService).saveNewGame(any(Game.class), anyInt());

        assertThrows(GameError.ExistAlready.class, () -> gameService.createGame("Host", Language.DE, Deck.STANDARD, null));
    }

    @Test
    void testGetGameReadsFromRepository_Found() {
        var expectedGame = mockGameInRepository();
        var actualGame = gameService.getGame(expectedGame.getId());
        assertEquals(expectedGame, actualGame);
    }
    
    @Test
    void testGetGameReadsFromRepository_NotFound() {
        var gameId = "jibberish";
        mockGameNotFoundInRepository(gameId);
        assertThrows(GameError.NotFoundException.class, () -> gameService.getGame(gameId));
    }
    
    @Test
    void testGetRoundOpenForPropositions_IllegalState() {
        var game = mockGameInRepository();
        
        Round round = createRound();
        game.addRound(round);
        List<Player> players = IntStream.range(0, 4).mapToObj(i -> registerPlayer(game))
                .peek(player -> assertThrows(RoundError.IllegalStateException.class,
                        () -> gameService.getRoundForPlayer(GAME_ID, player.getId())))
                .toList();
        
        enableFixedClocked();
        round.setSphinx(getRandomPlayer(game));
        players.forEach(game::moveToActivePlayers);
        
        final String anyPlayerId = players.get(0).getId();
        assertEquals(round, gameService.getRoundForPlayer(GAME_ID, anyPlayerId));
        
        // A player who was not in the round when it closed for new propositions has to wait.
        var outsider = registerPlayer(game);
        offsetFixedClockBy(ROUND_DURATION);
        
        assertThrows(RoundError.IllegalStateException.class, () -> gameService.getRoundForPlayer(GAME_ID, outsider.getId()));
    }
    
    @Test
    void testGetRoundOpenForPropositions_UnknownPlayer() {
        var game = mockGameInRepository();
        Round round = createRound();
        game.addRound(round);
        IntStream.range(0, 4).forEach(i -> registerPlayer(game));
        round.setSphinx(getRandomPlayer(game));
        
        assertThrows(PlayerError.NotFoundException.class, () -> gameService.getRoundForPlayer(GAME_ID, UNKNOWN_PLAYER_ID));
    }
    
    @Test
    void testGetRoundOpenForPropositions_GameNotFound() {
        mockGameNotFoundInRepository(GAME_ID);
        
        assertThrows(GameError.NotFoundException.class, () -> gameService.getRoundForPlayer(GAME_ID, UNKNOWN_PLAYER_ID));
    }
    
    @Test
    void testGetRoundOpenForPropositions_ValidRound() {
        var game = mockGameInRepository();
        Round round = createRound();
        game.addRound(round);
        List<Player> players = IntStream.range(0, 4).mapToObj(i -> registerPlayer(game))
                .peek(game::moveToActivePlayers)
                .toList();
        round.setSphinx(getRandomPlayer(game));
        
        players.forEach(player -> assertEquals(round, gameService.getRoundForPlayer(GAME_ID, player.getId())));
    }
    
    @Test
    void testEnterGame_GameNotFound() {
        mockGameNotFoundInRepository(GAME_ID);
        
        assertThrows(GameError.NotFoundException.class, () -> gameService.enterRound(GAME_ID, UNKNOWN_PLAYER_ID));
    }
    
    @Test
    void testEnterGame_PlayerNotFound() {
        var game = mockGameInRepository();
        game.registerPlayer(createPlayer());
        game.registerPlayer(createPlayer());
        assertThrows(PlayerError.NotFoundException.class, () -> gameService.enterRound(GAME_ID, UNKNOWN_PLAYER_ID));
    }
    
    @Test
    void testEnterGame_NoValidRound() {
        var game = mockGameInRepository();
        game.registerPlayer(createPlayer());
        final Player playerEnteringRound = createPlayer();
        game.registerPlayer(playerEnteringRound);
        
        assertFalse(game.hasActivePlayer(playerEnteringRound.getId()));
        assertNull(game.getCurrentRound());
        gameService.enterRound(GAME_ID, playerEnteringRound.getId());
        assertNotNull(game.getCurrentRound());
        assertTrue(game.hasActivePlayer(playerEnteringRound.getId()));
    }
    
    @Test
    void testEnterGame_WaitingForPlayers() {
        var game = mockGameInRepository();
        final Player player1 = createPlayer();
        game.registerPlayer(player1);
        
        gameService.enterRound(GAME_ID, player1.getId());
        Objects.requireNonNull(game.getCurrentRound()).setSphinx(player1);
        
        assertTrue(game.canRoundBeEntered());
        final Player player2 = createPlayer();
        game.registerPlayer(player2);
        
        assertFalse(game.hasActivePlayer(player2.getId()));
        gameService.enterRound(GAME_ID, player2.getId());
        assertTrue(game.hasActivePlayer(player2.getId()));
    }
    
    @Test
    void testEnterGame_WaitingForPropositions() {
        var game = mockGameInRepository();
        Player sphinx = createPlayer();
        Player player = createPlayer();
        Player otherPlayer = createPlayer();
        Player anotherPlayer = createPlayer();
        Player playerEnteringLater = createPlayer();
        List.of(sphinx, player, otherPlayer, anotherPlayer).forEach(p -> {
            game.registerPlayer(p);
            gameService.enterRound(GAME_ID, p.getId());
        });
        game.registerPlayer(playerEnteringLater);
        Objects.requireNonNull(game.getCurrentRound()).setSphinx(sphinx);
        
        assertTrue(game.canAcceptPropositionsForCurrentRound());
        
        assertFalse(game.hasActivePlayer(playerEnteringLater.getId()));
        gameService.enterRound(GAME_ID, playerEnteringLater.getId());
        assertTrue(game.hasActivePlayer(playerEnteringLater.getId()));
    }
    
    @Test
    void testEnterGame_WaitingForSelections() {
        var game = mockGameInRepository();
        Player sphinx = createPlayer();
        Player player = createPlayer();
        Player otherPlayer = createPlayer();
        Player anotherPlayer = createPlayer();
        Player cannotEnterCurrentlyPlayer = createPlayer();
        var playersInCurrentRound = List.of(sphinx, player, otherPlayer, anotherPlayer);
        playersInCurrentRound.forEach(p -> {
            game.registerPlayer(p);
            gameService.enterRound(GAME_ID, p.getId());
        });
        
        //make round ready for selections
        Objects.requireNonNull(game.getCurrentRound()).setSphinx(sphinx);
        playersInCurrentRound.forEach(p -> game.getCurrentRound().addProposition(createProposition(p.getId(), "Cereal")));
        
        assertFalse(game.canAcceptPropositionsForCurrentRound());
        
        game.registerPlayer(cannotEnterCurrentlyPlayer);
        assertFalse(game.hasActivePlayer(cannotEnterCurrentlyPlayer.getId()));
        assertThrows(RoundError.IllegalStateException.class, () -> gameService.enterRound(GAME_ID, cannotEnterCurrentlyPlayer.getId()));
        assertFalse(game.hasActivePlayer(cannotEnterCurrentlyPlayer.getId()));
    }

    @Test
    void latecomerGetsIntoTheNextRoundOnceAPlayerOfTheLastOneOpensIt() {
        enableFixedClocked();
        var game = mockGameInRepository();
        var players = IntStream.range(0, 3).mapToObj(i -> registerPlayer(game)).toList();
        var finished = finishedRound(game, players);
        var latecomer = registerPlayer(game);

        // The others are looking at the results.
        assertThrows(RoundError.IllegalStateException.class, () -> gameService.enterRound(GAME_ID, latecomer.getId()));
        assertSame(finished, game.getCurrentRound());

        gameService.enterRound(GAME_ID, players.getFirst().getId());
        gameService.enterRound(GAME_ID, latecomer.getId());

        assertNotSame(finished, game.getCurrentRound());
        assertTrue(game.hasActivePlayer(latecomer.getId()));
    }

    @Test
    void latecomerOpensTheNextRoundIfNobodyElseDoes() {
        enableFixedClocked();
        var game = mockGameInRepository();
        var players = IntStream.range(0, 3).mapToObj(i -> registerPlayer(game)).toList();
        var finished = finishedRound(game, players);
        var latecomer = registerPlayer(game);

        offsetFixedClockBy(DEFAULT_CONTINUE_WAIT_DURATION);
        gameService.enterRound(GAME_ID, latecomer.getId());

        assertNotSame(finished, game.getCurrentRound());
    }

    private static Round finishedRound(Game game, List<Player> players) {
        var round = createRound();
        game.addRound(round);
        players.forEach(game::moveToActivePlayers);
        round.setSphinx(players.getFirst());
        round.addProposition(createProposition(players.getFirst().getId(), "a"));
        round.closePropositionPhase();
        round.closeSelectionPhase();
        return round;
    }
    
    @Test
    void enterGameWithExistingPlayerOfSameNameIsRejected() {
        Game game = mockGameInRepository();
        
        gameService.enterGame(game.getId(), "Nora");
        
        assertThrows(GameError.NameTakenException.class, () -> gameService.enterGame(game.getId(), "Nora"));
        assertThrows(GameError.NameTakenException.class, () -> gameService.enterGame(game.getId(), "nora"));
        assertEquals(1, game.getAllPlayers().count());
        assertEquals("Nora", game.getAllPlayers().findFirst().orElseThrow().getName());
    }
    
    @Test
    void enterFullGameIsRejectedBeforeTheNameIsChecked() {
        Game game = mockGameInRepository();
        gameService.enterGame(GAME_ID, "Nora");
        IntStream.range(1, MAX_NUMBER_OF_PLAYERS).forEach(i -> registerPlayer(game));
        clearInvocations(gameNotifier);
        
        assertThrows(GameError.FullCapacityException.class, () -> gameService.enterGame(GAME_ID, "Maria"));
        assertThrows(GameError.FullCapacityException.class, () -> gameService.enterGame(GAME_ID, "Nora"));
        
        assertEquals(MAX_NUMBER_OF_PLAYERS, game.getAllPlayers().count());
        verifyNoInteractions(gameNotifier);
    }
    
    @Test
    void leaveGame() {
        Game game = mockGameInRepository();
        addActivePlayer(game);
        registerPlayer(game);
        List<String> playerIDs = game.getAllPlayers().map(Player::getId).toList();
        
        gameService.leaveGame(game.getId(), playerIDs.get(0));
        assertEquals(1, game.getAllPlayers().count());
        gameService.leaveGame(game.getId(), playerIDs.get(1));
        assertEquals(0, game.getAllPlayers().count());
        assertThrows(PlayerError.NotFoundException.class, () -> gameService.leaveGame(game.getId(), playerIDs.get(0)));
        assertThrows(PlayerError.NotFoundException.class, () -> gameService.leaveGame(game.getId(), playerIDs.get(1)));
    }
    
    @Test
    void leavingTheLobbyBroadcastsOnlyTheLobby() {
        var game = mockLobbyGameInRepository(MIN_NUMBER_OF_PLAYERS);
        var leaving = game.getAllPlayers().map(Player::getId)
                .filter(id -> !game.isHost(id)).findFirst().orElseThrow();

        gameService.leaveGame(GAME_ID, leaving);

        verify(gameNotifier).notifyLobbyChanged(game);
        verify(gameNotifier, never()).notifyRoundChanged(any());
    }

    @Test
    void leavingMidRoundBroadcastsTheRoundWithoutThePlayerWhoLeft() {
        var game = mockGameInRepository();
        var players = IntStream.range(0, 4).mapToObj(i -> registerPlayer(game)).toList();
        players.forEach(player -> gameService.enterRound(GAME_ID, player.getId()));
        var round = Objects.requireNonNull(game.getCurrentRound());
        var leaving = players.get(1);
        assertTrue(game.getPlayersMissingProposition(round).contains(leaving));
        clearInvocations(gameNotifier);
        // The status is built while broadcasting, so the player has to be gone by then.
        doAnswer(invocation -> {
            assertFalse(game.getPlayersMissingProposition(round).contains(leaving));
            return null;
        }).when(gameNotifier).notifyRoundChanged(game);

        gameService.leaveGame(GAME_ID, leaving.getId());

        verify(gameNotifier).notifyRoundChanged(game);
        // Clients that missed the start are still on the lobby screen and need this one.
        verify(gameNotifier).notifyLobbyChanged(game);
    }

    @Test
    void createNewRound_AtCapacity() {
        var game = mockGameInRepository();
        int nrOfPlayer = MAX_NUMBER_OF_PLAYERS + MAX_NUMBER_OF_PLAYERS / 2;
        IntStream.range(0, nrOfPlayer).forEach(value -> registerPlayer(game));
        
        String firstPlayer = getRandomPlayer(game).getId();
        gameService.enterRound(game.getId(), firstPlayer);
        var activePlayers = game.getAllPlayers().filter(player -> game.hasActivePlayer(player.getId())).count();
        assertEquals(1, activePlayers);
        assertEquals(nrOfPlayer - 1, game.getAllPlayers().count() - activePlayers);
        assertNull(Objects.requireNonNull(game.getCurrentRound()).getSphinx());
        
        game.getAllPlayers()
                .filter(player -> !player.getId().equals(firstPlayer))
                .forEach(player -> {
                    try {
                        gameService.enterRound(game.getId(), player.getId());
                    } catch (Exception ignored) {
                    }
                });
        
        activePlayers = game.getAllPlayers().filter(player -> game.hasActivePlayer(player.getId())).count();
        assertEquals(MAX_NUMBER_OF_PLAYERS, activePlayers);
        assertEquals(MAX_NUMBER_OF_PLAYERS / 2, game.getAllPlayers().count() - activePlayers);
        assertNotNull(Objects.requireNonNull(game.getCurrentRound()).getSphinx());
    }
    
    @Test
    void createNewRound_NotAtCapacity() {
        var game = mockGameInRepository();
        IntStream.range(0, MAX_NUMBER_OF_PLAYERS - 1)
                .mapToObj(i -> registerPlayer(game))
                .forEach(player -> gameService.enterRound(game.getId(), player.getId()));
        var activePlayers = game.getAllPlayers().filter(player -> game.hasActivePlayer(player.getId())).count();
        var registeredPlayers = game.getAllPlayers().count() - activePlayers;
        assertEquals(MAX_NUMBER_OF_PLAYERS - 1, activePlayers);
        assertEquals(0, registeredPlayers);
        
        assertNotNull(Objects.requireNonNull(game.getCurrentRound()).getSphinx());
    }
    
    @Test
    void testStartGameSetsStartedWhenHostAndEnoughPlayers() {
        var game = mockLobbyGameInRepository(MIN_NUMBER_OF_PLAYERS);
        gameService.startGame(GAME_ID, game.getHostId());
        assertTrue(game.isStarted());
        verify(gameNotifier).notifyLobbyChanged(game);
    }

    @Test
    void testStartGameThrowsWhenNotHost() {
        var game = mockLobbyGameInRepository(MIN_NUMBER_OF_PLAYERS);
        assertThrows(GameError.NotHostException.class, () -> gameService.startGame(GAME_ID, "not-the-host"));
        assertFalse(game.isStarted());
    }

    @Test
    void testStartGameThrowsWhenNotEnoughPlayers() {
        var game = mockLobbyGameInRepository(MIN_NUMBER_OF_PLAYERS - 1);
        assertThrows(GameError.NotEnoughPlayersException.class, () -> gameService.startGame(GAME_ID, game.getHostId()));
        assertFalse(game.isStarted());
    }

    @Test
    void testStartGameThrowsWhenEnded() {
        var game = mockLobbyGameInRepository(MIN_NUMBER_OF_PLAYERS);
        gameService.startGame(GAME_ID, game.getHostId());
        gameService.endGame(GAME_ID, game.getHostId());
        clearInvocations(gameNotifier);

        assertThrows(GameError.EndedException.class, () -> gameService.startGame(GAME_ID, game.getHostId()));
        verify(gameNotifier, never()).notifyLobbyChanged(any());

        gameService.restartGame(GAME_ID, game.getHostId());
        assertDoesNotThrow(() -> gameService.startGame(GAME_ID, game.getHostId()));
    }

    @Test
    void testStartGameAgainWhileRunningIsAccepted() {
        // The host's app repeats the request if the answer to the first one got lost.
        var game = mockLobbyGameInRepository(MIN_NUMBER_OF_PLAYERS);
        gameService.startGame(GAME_ID, game.getHostId());

        assertDoesNotThrow(() -> gameService.startGame(GAME_ID, game.getHostId()));
        assertTrue(game.isStarted());
    }

    @Test
    void testEndGameMarksGameEndedAndNotifies() {
        var game = mockGameInRepository();
        game.setHostId(registerPlayer(game).getId());
        
        gameService.endGame(GAME_ID, game.getHostId());
        
        assertTrue(game.isEnded());
        verify(gameNotifier).notifyRoundChanged(game);
    }

    @Test
    void testEndGameThrowsWhenNotHost() {
        var game = mockGameInRepository();
        game.setHostId(registerPlayer(game).getId());
        
        assertThrows(GameError.NotHostException.class, () -> gameService.endGame(GAME_ID, "not-the-host"));
        assertFalse(game.isEnded());
    }

    @Test
    void testEndedGameCannotBeEntered() {
        var game = mockGameInRepository();
        var player = registerPlayer(game);
        game.setHostId(player.getId());
        gameService.endGame(GAME_ID, player.getId());
        
        assertThrows(GameError.EndedException.class, () -> gameService.enterRound(GAME_ID, player.getId()));
    }

    @Test
    void testRestartGameReturnsToLobbyWithResetScores() {
        var game = mockGameInRepository();
        var player = registerPlayer(game);
        game.setHostId(player.getId());
        game.addPoints(java.util.Map.of(player.getId(), 3));
        gameService.endGame(GAME_ID, player.getId());
        
        gameService.restartGame(GAME_ID, player.getId());
        
        assertFalse(game.isEnded());
        assertFalse(game.isStarted());
        assertEquals(0, game.getPoints().get(player.getId()));
        verify(gameNotifier).notifyLobbyChanged(game);
    }

    @Test
    void testRestartGameThrowsWhenNotHost() {
        var game = mockGameInRepository();
        game.setHostId(registerPlayer(game).getId());
        
        assertThrows(GameError.NotHostException.class, () -> gameService.restartGame(GAME_ID, "not-the-host"));
        assertTrue(game.isStarted());
    }

    @Test
    void testReassignHostIfAbsentReassignsWhenHostGoneBeyondGrace() {
        enableFixedClocked();
        var game = mockLobbyGameInRepository(MIN_NUMBER_OF_PLAYERS);
        String originalHost = game.getHostId();
        game.markPlayerDisconnected(originalHost);
        offsetFixedClockBy(Duration.ofSeconds(11));
        when(randomProvider.getRandomIndex(anyInt())).thenReturn(0);

        gameService.reassignHostIfAbsent(GAME_ID);

        assertNotEquals(originalHost, game.getHostId());
        verify(gameNotifier).notifyLobbyChanged(game);
    }

    @Test
    void testReassignHostIfAbsentKeepsHostWithinGrace() {
        enableFixedClocked();
        var game = mockLobbyGameInRepository(MIN_NUMBER_OF_PLAYERS);
        String originalHost = game.getHostId();
        game.markPlayerDisconnected(originalHost);
        offsetFixedClockBy(Duration.ofSeconds(5)); // still within the grace period

        gameService.reassignHostIfAbsent(GAME_ID);

        assertEquals(originalHost, game.getHostId());
        verify(gameNotifier, never()).notifyLobbyChanged(any());
    }

    @Test
    void testReassignHostIfAbsentReassignsInStartedGameAndNotifiesBothScreens() {
        enableFixedClocked();
        var game = mockLobbyGameInRepository(MIN_NUMBER_OF_PLAYERS);
        game.markStarted();
        String originalHost = game.getHostId();
        game.markPlayerDisconnected(originalHost);
        offsetFixedClockBy(Duration.ofSeconds(11));

        gameService.reassignHostIfAbsent(GAME_ID);

        assertNotEquals(originalHost, game.getHostId());
        verify(gameNotifier).notifyRoundChanged(game);
    }

    @Test
    void testANewcomerWaitingForTheNextRoundDoesNotBecomeTheHost() {
        enableFixedClocked();
        var game = mockLobbyGameInRepository(MIN_NUMBER_OF_PLAYERS);
        var players = game.getAllPlayers().toList();
        game.markStarted();
        game.addRound(createRound());
        players.forEach(game::moveToActivePlayers);
        game.getCurrentRound().setSphinx(players.get(1));
        registerPlayer(game);
        // Draws the last candidate, which would be the newcomer.
        when(randomProvider.getRandomIndex(anyInt())).thenAnswer(draw -> draw.getArgument(0, Integer.class) - 1);

        gameService.leaveGame(GAME_ID, players.getFirst().getId());
        assertTrue(game.isHost(players.getLast().getId()));

        game.markPlayerDisconnected(players.getLast().getId());
        offsetFixedClockBy(Duration.ofSeconds(11));
        gameService.reassignHostIfAbsent(GAME_ID);
        assertTrue(game.isHost(players.get(2).getId()));
    }

    private Game mockLobbyGameInRepository(int playerCount) {
        var game = createGame(GAME_ID);
        var players = IntStream.range(0, playerCount).mapToObj(i -> registerPlayer(game)).toList();
        game.setHostId(players.get(0).getId());
        when(entityService.editGame(eq(GAME_ID), any())).thenAnswer(invocationOnMock -> {
            var lambda = invocationOnMock.getArgument(1, GameTransaction.class);
            //noinspection unchecked
            return lambda.transactionalChange(game);
        });
        when(entityService.getGame(GAME_ID)).thenReturn(game);
        return game;
    }

    private Game mockGameInRepository() {
        var game = createGame(GAME_ID);
        game.markStarted(); // these tests exercise the running-game/round flow, past the lobby

        when(entityService.editGame(eq(game.getId()), any())).thenAnswer(invocationOnMock -> {
            var lambda = invocationOnMock.getArgument(1, GameTransaction.class);
            //noinspection unchecked
            return lambda.transactionalChange(game);
        });
        when(entityService.getGame(game.getId())).thenReturn(game);
        
        return game;
    }
    
    private void mockGameNotFoundInRepository(String gameId) {
        doThrow(GameError.NotFoundException.class)
                .when(entityService).editGame(eq(gameId), any());
        
        doThrow(GameError.NotFoundException.class)
                .when(entityService).getGame(gameId);
    }

    @Test
    void playerOfTheRoundCanComeBackDuringTheSelectionPhase() {
        var game = mockGameInRepository();
        var players = IntStream.range(0, 4).mapToObj(i -> registerPlayer(game)).toList();
        players.forEach(player -> gameService.enterRound(GAME_ID, player.getId()));
        var round = Objects.requireNonNull(game.getCurrentRound());
        players.forEach(player -> round.addProposition(createProposition(player.getId(), player.getId())));
        round.closePropositionPhase();
        assertFalse(game.canRoundBeEntered());
        
        var returning = players.get(1).getId();
        assertDoesNotThrow(() -> gameService.enterRound(GAME_ID, returning));
        assertSame(round, gameService.getRoundForPlayer(GAME_ID, returning));
        assertSame(round, game.getCurrentRound());
    }

    @Test
    void pollsLeaveTheGameUntouchedWhileTooFewPlayersArePresent() {
        enableFixedClocked();
        var game = mockGameInRepository();
        var players = IntStream.range(0, MIN_NUMBER_OF_PLAYERS).mapToObj(i -> registerPlayer(game)).toList();
        mockNextRoundEnteredByAllButLast(game, players);
        players.subList(1, players.size()).forEach(player -> game.markPlayerDisconnected(player.getId()));
        offsetFixedClockBy(Duration.ofMinutes(20));

        pollFiveTimes(players.getFirst());

        // An edit is what moves lastEdit, so without one the idle cleanup can remove the game.
        verify(entityService, never()).editGame(any(), any());
        verifyNoInteractions(gameNotifier);
    }

    @Test
    void pollsLeaveTheGameUntouchedWhileTheFirstRoundLacksPlayers() {
        var game = mockGameInRepository();
        var player = registerPlayer(game);
        game.addRound(createRound());
        game.moveToActivePlayers(player);

        pollFiveTimes(player);

        verify(entityService, never()).editGame(any(), any());
        verifyNoInteractions(gameNotifier);
    }

    @Test
    void roundStartsOnceAtTheNextPollWhenEnoughPlayersAreBack() {
        enableFixedClocked();
        var game = mockGameInRepository();
        var players = IntStream.range(0, MIN_NUMBER_OF_PLAYERS + 1).mapToObj(i -> registerPlayer(game)).toList();
        mockNextRoundEnteredByAllButLast(game, players);
        var returning = players.subList(1, MIN_NUMBER_OF_PLAYERS);
        returning.forEach(player -> game.markPlayerDisconnected(player.getId()));
        offsetFixedClockBy(DEFAULT_CONTINUE_WAIT_DURATION);
        var polling = players.getFirst().getId();
        assertThrows(RoundError.IllegalStateException.class, () -> gameService.getRoundForPlayer(GAME_ID, polling));

        returning.forEach(player -> game.markPlayerConnected(player.getId()));
        var round = gameService.getRoundForPlayer(GAME_ID, polling);
        var sphinx = round.getSphinx();
        gameService.getRoundForPlayer(GAME_ID, polling);

        assertNotNull(sphinx);
        assertSame(sphinx, round.getSphinx());
        verify(entityService, times(1)).editGame(any(), any());
        verify(gameNotifier, times(1)).notifyRoundChanged(game);
    }

    @Test
    void pollThatLosesTheRaceToStartTheRoundDoesNotBroadcast() {
        enableFixedClocked();
        var game = mockGameInRepository();
        var players = IntStream.range(0, MIN_NUMBER_OF_PLAYERS + 1).mapToObj(i -> registerPlayer(game)).toList();
        var round = mockNextRoundEnteredByAllButLast(game, players);
        offsetFixedClockBy(DEFAULT_CONTINUE_WAIT_DURATION);
        var winner = players.get(1);
        // The other poll starts the round after this one has read the game, but before it gets the lock.
        when(entityService.editGame(eq(GAME_ID), any())).thenAnswer(invocation -> {
            round.setSphinx(winner);
            var lambda = invocation.getArgument(1, GameTransaction.class);
            //noinspection unchecked
            return lambda.transactionalChange(game);
        });

        assertSame(round, gameService.getRoundForPlayer(GAME_ID, players.getFirst().getId()));

        assertSame(winner, round.getSphinx());
        verifyNoInteractions(gameNotifier);
    }

    /**
     * Puts the game into its second round, which everybody but the last player has continued into.
     */
    private Round mockNextRoundEnteredByAllButLast(Game game, List<Player> players) {
        game.addRound(createRound());
        players.forEach(game::moveToActivePlayers);
        Round next = createRound();
        game.addRound(next);
        players.subList(0, players.size() - 1).forEach(game::moveToActivePlayers);
        return next;
    }

    private void pollFiveTimes(Player player) {
        IntStream.range(0, 5).forEach(i -> assertThrows(RoundError.IllegalStateException.class,
                () -> gameService.getRoundForPlayer(GAME_ID, player.getId())));
    }
}
