package ch.worldwidewalter.model;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import static ch.worldwidewalter.TestHelper.*;
import static ch.worldwidewalter.TimeHelper.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GameTest {
    @Test
    void findPlayerByTokenFindsOnlyTheOwner() {
        var game = createGame();
        var anna = registerPlayer(game);
        var bert = registerPlayer(game);

        assertEquals(anna, game.findPlayerByToken(anna.getToken()).orElseThrow());
        assertEquals(bert, game.findPlayerByToken(bert.getToken()).orElseThrow());
        // the public id is no token
        assertTrue(game.findPlayerByToken(anna.getId()).isEmpty());
        assertTrue(game.findPlayerByToken(null).isEmpty());
        assertTrue(game.findPlayerByToken("").isEmpty());
    }

    @Test
    void playerHasTokenComparesExactly() {
        var player = new Player("id", "secret", "Anna");

        assertTrue(player.hasToken("secret"));
        assertFalse(player.hasToken("secre"));
        assertFalse(player.hasToken("secret "));
        assertFalse(player.hasToken("id"));
        assertFalse(player.hasToken(null));
        assertFalse(new Player("id", null, "Anna").hasToken(null));
        assertFalse(player.toString().contains("secret"));
    }

    @Test
    void playerIsStillFoundInAMapAfterDroppingOut() {
        var player = new Player("id", "secret", "Anna");
        var map = new HashMap<>(Map.of(player, 1));

        player.markDisconnected(Instant.EPOCH);

        assertEquals(1, map.remove(player));
        assertEquals(new Player("id", "other", "Bert"), player, "only the id counts");
        assertNotEquals(new Player("other", "secret", "Anna"), player);
    }

    @Test
    void removePlayer_takesADroppedOutPlayerOffTheSphinxCandidates() {
        var game = createGame();
        var leaving = registerPlayer(game);
        var staying = registerPlayer(game);
        assertEquals(2, game.getSphinxCandidates().size());

        game.markPlayerDisconnected(leaving.getId());
        game.removePlayer(leaving.getId());

        assertEquals(Set.of(staying), game.getSphinxCandidates().keySet());
    }

    @AfterEach
    void tearDown() {
        disableFixedClocked();
    }
    
    @Test
    void testGameState_WaitingForPlayers() {
        var game = createGame();
        assertTrue(game.needsNewRound());
        
        game.addRound(createRound());
        
        var player1 = registerPlayer(game);
        assertTrue(game.canRoundBeEntered());
        var player2 = registerPlayer(game);
        assertTrue(game.canRoundBeEntered());
        var player3 = registerPlayer(game);
        assertTrue(game.canRoundBeEntered());
        var player4 = registerPlayer(game);
        assertTrue(game.canRoundBeEntered());
        game.moveToActivePlayers(player1);
        game.moveToActivePlayers(player2);
        game.moveToActivePlayers(player3);
        game.moveToActivePlayers(player4);
        assertTrue(game.canRoundBeEntered());
        
        Round round = createRound();
        game.addRound(round);
        assertTrue(game.canRoundBeEntered());
        
        assertFalse(game.canAcceptPropositionsForCurrentRound());
    }
    
    @Test
    void testGameState_WaitingForPropositions() {
        var game = createGame();
        game.addRound(createRound());
        
        int numberOfPlayersToAdd = 10;
        IntStream.range(0, numberOfPlayersToAdd).forEach(value -> registerPlayer(game));
        assertTrue(game.canRoundBeEntered());
        
        addRoundOpenForPropositionSubmission(game, numberOfPlayersToAdd); //Round with Sphinx but not enough active players
        assertTrue(game.canRoundBeEntered());
        
        game.getAllPlayers().forEach(game::moveToActivePlayers);
        assertTrue(game.canAcceptPropositionsForCurrentRound());
    }
    
    @Test
    void testGameState_WaitingForSelections() {
        var game = createGame();
        int numberOfPlayersToAdd = 10;
        addRoundOpenForPropositionSubmission(game, numberOfPlayersToAdd);
        var round = game.getCurrentRound();
        assertNotNull(round);
        
        game.getAllPlayers().forEach(player -> round.addProposition(createProposition(player.getId(), player.getId())));
        assertFalse(game.canAcceptPropositionsForCurrentRound());
        assertTrue(game.canAcceptSelectionForRound(round));
        
        enableFixedClocked();
        addRoundOpenForPropositionSubmission(game, numberOfPlayersToAdd);
        var player = getRandomPlayer(game);
        game.getCurrentRound().addProposition(createProposition(player.getId(), "Walter " + player.getId()));
        offsetFixedClockBy(DEFAULT_PROPOSITION_DURATION);
        assertFalse(game.canAcceptPropositionsForCurrentRound());
        assertTrue(game.canAcceptSelectionForRound(game.getCurrentRound()
        ));
    }
    
    @Test
    void testRoundWaitsForAllPresentPlayersBeforeSelection() {
        var game = createGame();
        addRoundOpenForPropositionSubmission(game, 4); // four active players + sphinx
        var round = game.getCurrentRound();
        var players = game.getAllPlayers().toList();

        // Only three of the four present players have submitted a proposition.
        players.stream().limit(3).forEach(p -> round.addProposition(createProposition(p.getId(), p.getId())));
        assertFalse(game.canAcceptSelectionForRound(round),
                "selection must not open until every present player has submitted");

        // A brief disconnect of the missing player must NOT let the round advance without them.
        game.markPlayerDisconnected(players.get(3).getId());
        assertFalse(game.canAcceptSelectionForRound(round),
                "a briefly disconnected player must still be waited for");

        // Once the fourth player submits too, selection opens.
        round.addProposition(createProposition(players.get(3).getId(), players.get(3).getId()));
        assertTrue(game.canAcceptSelectionForRound(round));
    }

    @Test
    void testLeavingPlayerNoLongerBlocksSelection() {
        var game = createGame();
        addRoundOpenForPropositionSubmission(game, 4);
        var round = game.getCurrentRound();
        var players = game.getAllPlayers().toList();

        players.stream().limit(3).forEach(p -> round.addProposition(createProposition(p.getId(), p.getId())));
        assertFalse(game.canAcceptSelectionForRound(round));

        // The fourth player leaves the game entirely and must no longer block the round.
        game.removePlayer(players.get(3).getId());
        assertTrue(game.canAcceptSelectionForRound(round),
                "a player who left must not block the round");
    }

    @Test
    void testRoundAdvancesAfterDisconnectGraceExpires() {
        enableFixedClocked();
        var game = createGame();
        addRoundOpenForPropositionSubmission(game, 4);
        var round = game.getCurrentRound();
        var players = game.getAllPlayers().toList();

        // Three of four present players submitted; the fourth then loses connection.
        players.stream().limit(3).forEach(p -> round.addProposition(createProposition(p.getId(), p.getId())));
        game.markPlayerDisconnected(players.get(3).getId());

        // Within the grace period the round still waits for the disconnected player.
        assertFalse(game.canAcceptSelectionForRound(round),
                "a briefly disconnected player must still be waited for");

        // Once the disconnect exceeds the grace period, they are ignored and selection opens.
        offsetFixedClockBy(Duration.ofSeconds(11));
        assertTrue(game.canAcceptSelectionForRound(round),
                "a player gone longer than the grace period must not block the round");
    }

    @Test
    void testRunningRoundStaysOpenForPresentPlayersWhileAnotherIsAbsent() {
        enableFixedClocked();
        var game = new Game("12345", 3, 10, 1, Language.EN, Deck.STANDARD, PROMPTS);
        game.addRound(createRound());
        var players = IntStream.range(0, 3).mapToObj(i -> registerPlayer(game)).toList();
        players.forEach(game::moveToActivePlayers);
        assertFalse(game.canAcceptPropositionsForCurrentRound(), "the round has not started without a sphinx");
        game.getCurrentRound().setSphinx(players.get(0));

        game.markPlayerDisconnected(players.get(2).getId());
        offsetFixedClockBy(Duration.ofSeconds(11));

        assertFalse(game.hasEnoughPlayers(), "two present players are too few to start a round");
        assertTrue(game.canAcceptPropositionsForCurrentRound(), "a running round must still take answers");
        assertTrue(game.canContinueCurrentRound(players.get(1).getId()), "a reload must lead back into the round");
    }

    @Test
    void testReconnectClearsDisconnectGrace() {
        enableFixedClocked();
        var game = createGame();
        addRoundOpenForPropositionSubmission(game, 4);
        var round = game.getCurrentRound();
        var players = game.getAllPlayers().toList();
        players.stream().limit(3).forEach(p -> round.addProposition(createProposition(p.getId(), p.getId())));

        game.markPlayerDisconnected(players.get(3).getId());
        game.markPlayerConnected(players.get(3).getId()); // socket recovered before the grace expired
        offsetFixedClockBy(Duration.ofSeconds(11));        // well past the original drop

        // Because they reconnected, the grace timer was cleared, so they are still waited for.
        assertFalse(game.canAcceptSelectionForRound(round),
                "a reconnected player must still be waited for");
    }

    @Test
    void testRunningRound() {
        var game = createGame();
        assertNull(game.getCurrentRound());
        
        Round round = mock(Round.class);
        game.addRound(round);
        assertSame(round, game.getCurrentRound());
        
        when(round.acceptsPropositions()).thenReturn(true);
        Player sphinx = createPlayer();
        round.setSphinx(sphinx);
        assertSame(round, game.getCurrentRound());
    }
    
    @Test
    void testNewRound() {
        var game = createGame();
        assertNull(game.getCurrentRound());
        
        IntStream.range(0, MAX_NUMBER_OF_PLAYERS).forEach(i -> game.registerPlayer(createPlayer()));
        final Round round1 = createRound();
        game.addRound(round1);
        assertNotNull(game.getCurrentRound());
        
        var doesNotFitPlayer = createPlayer();
        game.registerPlayer(doesNotFitPlayer);
        
        final Round round2 = createRound();
        game.addRound(round2);
        assertNotEquals(round1, game.getCurrentRound());
        assertEquals(round2, game.getCurrentRound());
        assertFalse(game.hasActivePlayer(doesNotFitPlayer.getId()));
    }
    
    @Test
    void testMarkPlayerAsActive_NotFound() {
        var game = createGame();
        
        var unknonwPlayer = createPlayer();
        assertFalse(game.hasActivePlayer(unknonwPlayer.getId()));
    }
    
    @Test
    void testMarkPlayerAsActive_AlreadyInActive() {
        var game = createGame();
        var player1 = createPlayer();
        game.registerPlayer(player1);
        game.moveToActivePlayers(player1);
        
        assertTrue(game.hasActivePlayer(player1.getId()));
        var player2 = createPlayer();
        game.registerPlayer(player2);
        game.moveToActivePlayers(player2);
        
        var candidates = game.getSphinxCandidates();
        assertEquals(2, candidates.size());
        
        candidates.remove(game.getSphinxCandidates().keySet().stream().findFirst().get());
        game.setSphinxCandidates(candidates);
        
        game.moveToActivePlayers(player1);
        game.moveToActivePlayers(player2);
        assertTrue(game.hasActivePlayer(player1.getId()));
        assertTrue(game.hasActivePlayer(player2.getId()));
        assertEquals(1, game.getSphinxCandidates().size());
    }
    
    @Test
    void testMarkPlayerAsActive_TooMayActivePlayers() {
        var game = createGame();
        for (int i = 0; i < MAX_NUMBER_OF_PLAYERS; i++) {
            final Player player = createPlayer();
            game.registerPlayer(player);
            game.moveToActivePlayers(player);
        }
        var onPlayerTooMuch = createPlayer();
        game.registerPlayer(onPlayerTooMuch);
        
        assertFalse(game.hasActivePlayer(onPlayerTooMuch.getId()));
    }
    
    @Test
    void testMarkPlayerAsActive_InWaitingRoom() {
        var game = createGame();
        game.registerPlayer(createPlayer());
        var player = createPlayer();
        game.registerPlayer(player);
        
        assertFalse(game.hasActivePlayer(player.getId()));
        game.moveToActivePlayers(player);
        assertTrue(game.hasActivePlayer(player.getId()));
    }
    
    @Test
    void consumePrompts() {
        List<Prompt> originalList = List.of(new Prompt(WALTER_MARKER + " " + WALTER_MARKER + " WALTEROO", List.of("WALTER", "WALTER")),
                new Prompt(WALTER_MARKER + " " + WALTER_MARKER + " hello", List.of("WALTER", "WALTER")),
                new Prompt(WALTER_MARKER + " says hi", List.of("WALTER")));
        
        Game game = new Game("12345", 4, 10, 1, Language.EN, Deck.STANDARD, originalList);
        
        var prompt1 = game.consumePrompt();
        assertEquals(prompt1, originalList.get(0));
        var prompt2 = game.consumePrompt();
        assertEquals(prompt2, originalList.get(0));
        
        game.addRound(createRound());
        var prompt3 = game.consumePrompt();
        assertEquals(prompt3, originalList.get(1));
        var prompt4 = game.consumePrompt();
        assertNotEquals(prompt4, originalList.get(2));
        
        game.addRound(createRound());
        var prompt5 = game.consumePrompt();
        assertEquals(prompt5, originalList.get(2));
        game.addRound(createRound());
        
        var prompt6 = game.consumePrompt();
        assertEquals(prompt6, originalList.get(0));
    }
    
    @Test
    void addPoints() {
        var player1 = "player1";
        var player2 = "player2";
        var player3 = "player3";
        Map<String, Integer> evaluation = new HashMap<>();
        evaluation.put(player1, 2);
        evaluation.put(player2, 1);
        Game game = new Game("12345", 4, 10, 1, Language.EN, Deck.STANDARD, List.of());
        
        game.addPoints(evaluation);
        assertTrue(game.getPoints().containsKey(player1));
        assertEquals(2, game.getPoints().get(player1));
        assertTrue(game.getPoints().containsKey(player2));
        assertEquals(1, game.getPoints().get(player2));
        
        Map<String, Integer> evaluation2 = new HashMap<>();
        evaluation2.put(player2, 1);
        evaluation2.put(player3, 1);
        game.addPoints(evaluation2);
        
        assertTrue(game.getPoints().containsKey(player1));
        assertEquals(2, game.getPoints().get(player1));
        assertTrue(game.getPoints().containsKey(player2));
        assertEquals(2, game.getPoints().get(player2));
        assertTrue(game.getPoints().containsKey(player3));
        assertEquals(1, game.getPoints().get(player3));
    }
    
    @Test
    void testGetPlayerNameFromId() {
        Game game = createGame();
        Player manta = createPlayer("Manta");
        Player hai = createPlayer("Hai");
        game.registerPlayer(manta);
        game.registerPlayer(hai);
        assertEquals("Manta", game.getPlayerNameFromId(manta.getId()));
        assertEquals("Hai", game.getPlayerNameFromId(hai.getId()));
        assertNull(game.getPlayerNameFromId("does not exist"));
    }
    
    @Test
    void testSphinxCandidates() {
        Game game = createGame();
        Player flower = createPlayer("Flower");
        Player power = createPlayer("Power");
        game.registerPlayer(flower);
        game.registerPlayer(power);
        game.setSphinxCandidates(Map.of());
        assertEquals(2, game.getSphinxCandidates().size());
        assertEquals(game.getSphinxCandidates().get(flower), game.getSphinxCandidates().get(power));
        assertEquals(NUMBER_OF_ROUNDS_PER_TURN, game.getSphinxCandidates().get(power));
    }
    
    @Test
    void roundStartsWithoutThePlayersThatNeverContinued() {
        enableFixedClocked();
        Game game = createGame();
        game.addRound(createRound());
        IntStream.range(0, 4).forEach(value -> addActivePlayer(game));
        
        game.addRound(createRound());
        game.getAllPlayers().limit(3).forEach(game::moveToActivePlayers);
        
        assertFalse(game.allExpectedPlayersEntered());
        
        offsetFixedClockBy(DEFAULT_CONTINUE_WAIT_DURATION.plusSeconds(1));
        
        assertTrue(game.allExpectedPlayersEntered());
    }
    
    @Test
    void theFirstRoundWaitsForEverybodyWhoIsInTheLobbySoThatAnyOfThemCanBeTheSphinx() {
        enableFixedClocked();
        Game game = createGame();
        var players = IntStream.range(0, 5).mapToObj(value -> registerPlayer(game)).toList();
        game.markPlayerDisconnected(players.getLast().getId());
        offsetFixedClockBy(Duration.ofSeconds(11));

        game.addRound(createRound());
        players.subList(0, 3).forEach(game::moveToActivePlayers);
        assertFalse(game.allExpectedPlayersEntered());

        game.moveToActivePlayers(players.get(3));
        assertTrue(game.allExpectedPlayersEntered(), "the absent player is not waited for");
    }

    @Test
    void latecomerDoesNotTakeThePlaceOfAPlayerStillLookingAtTheResults() {
        Game game = createGame();
        game.addRound(createRound());
        IntStream.range(0, 3).forEach(value -> addActivePlayer(game));
        var players = game.getAllPlayers().toList();
        var latecomer = registerPlayer(game);

        game.addRound(createRound());
        List.of(players.get(0), players.get(1), latecomer).forEach(game::moveToActivePlayers);
        assertFalse(game.allExpectedPlayersEntered());

        game.moveToActivePlayers(players.get(2));
        assertTrue(game.allExpectedPlayersEntered());
    }

    @Test
    void aNewcomerOnlyTakesOverAsHostIfNobodyOfTheCurrentRoundIsPresent() {
        enableFixedClocked();
        Game game = createGame();
        var players = IntStream.range(0, 3).mapToObj(value -> registerPlayer(game)).toList();
        assertEquals(players, game.getHostCandidates(), "everybody in the lobby");

        startRoundWith(game, players);
        var newcomer = registerPlayer(game);
        assertEquals(players, game.getHostCandidates());

        game.markPlayerDisconnected(players.getFirst().getId());
        offsetFixedClockBy(Duration.ofSeconds(11));
        assertEquals(players.subList(1, 3), game.getHostCandidates());

        players.forEach(player -> game.markPlayerDisconnected(player.getId()));
        offsetFixedClockBy(Duration.ofSeconds(22));
        assertEquals(List.of(newcomer), game.getHostCandidates());

        game.markPlayerDisconnected(newcomer.getId());
        offsetFixedClockBy(Duration.ofSeconds(33));
        assertTrue(game.getHostCandidates().isEmpty());
    }

    @Test
    void aNewcomerWhoIsFirstInTheNextRoundDoesNotTakeOverFromThoseStillLookingAtTheResults() {
        Game game = createGame();
        var players = IntStream.range(0, 3).mapToObj(value -> registerPlayer(game)).toList();
        startRoundWith(game, players);
        var newcomer = registerPlayer(game);

        game.addRound(createRound());
        game.moveToActivePlayers(newcomer);
        assertEquals(players, game.getHostCandidates());

        players.forEach(game::moveToActivePlayers);
        game.getCurrentRound().setSphinx(players.getFirst());
        assertEquals(4, game.getHostCandidates().size(), "the newcomer plays now as well");

        game.restart();
        assertEquals(4, game.getHostCandidates().size(), "back in the lobby");
    }

    private static void startRoundWith(Game game, List<Player> players) {
        game.addRound(createRound());
        players.forEach(game::moveToActivePlayers);
        game.getCurrentRound().setSphinx(players.getFirst());
    }

    @Test
    void endedGameKeepsTheScoresAndRestartResetsThem() {
        Game game = createGame();
        Player player = registerPlayer(game);
        game.markStarted();
        game.addPoints(Map.of(player.getId(), 5));
        
        game.markEnded();
        assertTrue(game.isEnded());
        assertEquals(5, game.getPoints().get(player.getId()));
        
        game.restart();
        assertFalse(game.isEnded());
        assertFalse(game.isStarted());
        assertEquals(0, game.getPoints().get(player.getId()));
        assertFalse(game.hasActivePlayer(player.getId()));
    }
    
    @Test
    void absentPlayersKeepTheirSeatUntilTheyLeave() {
        enableFixedClocked();
        Game game = createGame();
        IntStream.range(1, MAX_NUMBER_OF_PLAYERS).forEach(value -> registerPlayer(game));
        assertTrue(game.hasFreeSeat());
        
        Player lastPlayer = registerPlayer(game);
        assertFalse(game.hasFreeSeat());
        
        game.markPlayerDisconnected(lastPlayer.getId());
        offsetFixedClockBy(Duration.ofMinutes(1));
        assertFalse(game.getPresentPlayers().contains(lastPlayer));
        assertFalse(game.hasFreeSeat());
        
        game.removePlayer(lastPlayer.getId());
        assertTrue(game.hasFreeSeat());
    }
    
    private void addRoundOpenForPropositionSubmission(Game game, int numberOfPlayersToAdd) {
        Round round = createRound();
        game.addRound(round);
        for (int i = 0; i < numberOfPlayersToAdd; i++) {
            addActivePlayer(game);
        }
        round.setSphinx(getRandomPlayer(game));
    }

    /**
     * Requests map a game onto a response without holding the lock that guards changes, so
     * iterating must survive a change (it used to throw a ConcurrentModificationException).
     */
    @Test
    void stateCanBeReadWhileItChanges() {
        var game = createGame();
        addRoundOpenForPropositionSubmission(game, 3);
        var round = game.getCurrentRound();
        var proposition = createProposition("p1", "a");
        round.addProposition(proposition);
        game.addPoints(Map.of("p1", 1, "p2", 1));
        
        assertDoesNotThrow(() -> {
            round.getPropositions().forEach(ignored -> round.addProposition(createProposition("p2", "b")));
            proposition.getPlayerIds().forEach(ignored -> proposition.submittedBy("p3"));
            game.getAllPlayers().forEach(ignored -> addActivePlayer(game));
            game.getPoints().forEach((id, value) -> game.addPoints(Map.of(id + "x", 1)));
        });
    }

    @Test
    void onlyFormerPlayersOfARoundAreRemembered() {
        var game = createGame();
        var played = registerPlayer(game);
        var idle = registerPlayer(game);
        var round = createRound();
        round.addProposition(createProposition(played.getId(), "a"));
        game.addRound(round);

        game.removePlayer(played.getId());
        game.removePlayer(idle.getId());

        assertEquals(played.getName(), game.getPlayerNameFromId(played.getId()));
        assertNull(game.getPlayerNameFromId(idle.getId()));
        assertEquals(0, game.getAllPlayers().count());
        game.restart();
        assertNull(game.getPlayerNameFromId(played.getId()));
    }

    @Test
    void finishedRoundsLeaveOutARunningOneEvenAfterTheGameEnded() {
        enableFixedClocked();
        var game = createGame();
        var finished = createRound();
        var sphinx = registerPlayer(game);
        finished.setSphinx(sphinx);
        finished.addProposition(createProposition(sphinx.getId(), "a"));
        finished.closePropositionPhase();
        finished.closeSelectionPhase();
        var running = createRound();
        running.setSphinx(registerPlayer(game));
        game.addRound(finished);
        game.addRound(running);
        assertEquals(List.of(finished), game.getFinishedRounds());

        game.markEnded();
        offsetFixedClockBy(Duration.ofHours(1));

        assertEquals(List.of(finished), game.getFinishedRounds());
    }

    @Test
    void ownPromptsAlternateWithTheDeckAndArePlayedOnce() {
        Game game = gameWithDeck("one", "two");
        game.addCustomPrompt(customPrompt("a1", "A"));
        game.addCustomPrompt(customPrompt("b1", "B"));
        
        assertEquals(List.of("a1", "one", "b1", "two", "one"), play(game, 5));
        assertTrue(game.getCustomPrompts().isEmpty());
    }
    
    @Test
    void neitherOwnPromptsNorTheDeckRepeatAfterARestart() {
        Game game = gameWithDeck("one", "two", "three");
        game.addCustomPrompt(customPrompt("a1", "A"));
        assertEquals(List.of("a1", "one"), play(game, 2));
        
        game.restart();
        game.addCustomPrompt(customPrompt("b1", "B"));
        
        assertEquals(List.of("b1", "two", "three", "one"), play(game, 4));
    }
    
    @Test
    void ownPromptsAMatchDidNotGetToAreKeptForTheNext() {
        Game game = gameWithDeck("one");
        game.addCustomPrompt(customPrompt("a1", "A"));
        game.addCustomPrompt(customPrompt("a2", "A"));
        play(game, 1);
        
        game.restart();
        
        assertEquals(List.of("a2", "one"), play(game, 2));
    }
    
    @Test
    void everyAuthorGetsATurnBeforeAnybodyGetsASecondOne() {
        Game game = gameWithDeck("one");
        List.of("a1", "a2", "a3").forEach(id -> game.addCustomPrompt(customPrompt(id, "A")));
        List.of("b1", "b2").forEach(id -> game.addCustomPrompt(customPrompt(id, "B")));
        game.addCustomPrompt(customPrompt("c1", "C"));
        
        game.shuffleCustomPrompts(bound -> bound - 1);
        
        assertEquals(List.of("c1", "b2", "a3", "b1", "a2", "a1"),
                game.getCustomPrompts().stream().map(CustomPrompt::id).toList());
    }
    
    @Test
    void onlyTheAuthorCanRemoveAPrompt() {
        Game game = gameWithDeck("one");
        game.addCustomPrompt(customPrompt("a1", "A"));
        
        assertFalse(game.removeCustomPrompt("a1", "B"));
        assertTrue(game.removeCustomPrompt("a1", "A"));
        assertFalse(game.removeCustomPrompt("a1", "A"));
        assertEquals(List.of("one"), play(game, 1));
    }
    
    @Test
    void promptsOfAPlayerWhoLeavesGoWithThem() {
        Game game = gameWithDeck("one");
        Player leaving = registerPlayer(game);
        game.addCustomPrompt(customPrompt("a1", leaving.getId()));
        game.addCustomPrompt(customPrompt("b1", "B"));
        
        game.removePlayer(leaving.getId());
        
        assertEquals(List.of("b1", "one"), play(game, 2));
    }
    
    private static Game gameWithDeck(String... statements) {
        return new Game("12345", 3, 10, 1, Language.EN, Deck.STANDARD,
                Arrays.stream(statements).map(statement -> new Prompt(statement, List.of("WALTER"))).toList());
    }
    
    private static CustomPrompt customPrompt(String id, String authorId) {
        return new CustomPrompt(id, authorId, id, new Prompt(id, List.of("WALTER")));
    }
    
    /** Plays the given number of rounds and returns the statements of their prompts. */
    private static List<String> play(Game game, int rounds) {
        List<String> played = new ArrayList<>();
        for (int i = 0; i < rounds; i++) {
            Prompt prompt = game.consumePrompt();
            game.addRound(createRound(prompt));
            played.add(prompt.getStatement());
        }
        return played;
    }
}
