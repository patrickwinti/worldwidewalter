package ch.worldwidewalter.model;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static ch.worldwidewalter.TestHelper.*;
import static ch.worldwidewalter.TimeHelper.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ActiveProfiles("test")
@SpringBootTest
class RoundTest {
    private static final String ID = "ROUND_ID";
    private static final Prompt PROMPT = new Prompt(WALTER_MARKER, List.of("WALTER"));
    private static final Duration PROPOSITION_DURATION = Duration.ofMinutes(40);
    private static final Duration PROPOSITION_ENTER_LIMIT = Duration.ofMinutes(10);
    private static final Duration SUBMISSION_DURATION = Duration.ofMinutes(10);
    private static final Duration CONTINUE_WAIT_DURATION = Duration.ofSeconds(45);
    
    @BeforeEach
    void setUp() {
        enableFixedClocked();
    }
    
    @AfterEach
    void tearDown() {
        disableFixedClocked();
    }
    
    @Test
    void whenStartingRoundForPropositionSubmissionTheConfiguredValueIsAddedToNow() {
        Round round = getRound();
        
        assertNull(round.getPropositionSubmissionEnd());
        
        round.setSphinx(createPlayer());
        
        assertNotNull(round.getPropositionSubmissionEnd());
        assertEquals(getFixedClockInstant().plus(PROPOSITION_DURATION), round.getPropositionSubmissionEnd());
    }
    
    @Test
    void roundCanNotBeEnteredIfAMinuteBeforePropositionSubmissionEnd() {
        Round round = getRound();
        round.setSphinx(createPlayer());
        
        assertTrue(round.acceptsPropositions());
        offsetFixedClockBy(PROPOSITION_DURATION.minus(PROPOSITION_ENTER_LIMIT).minus(1, ChronoUnit.MINUTES));
        assertTrue(round.acceptsPropositions());
        assertTrue(round.canEnterRound());
        offsetFixedClockBy(PROPOSITION_DURATION.minus(PROPOSITION_ENTER_LIMIT));
        assertTrue(round.acceptsPropositions());
        assertFalse(round.canEnterRound());
    }
    
    @Test
    void propositionsCanBeSubmittedIf_PropositionEndTimePassed() {
        Round round = getRound();
        round.setSphinx(createPlayer());
        
        assertTrue(round.acceptsPropositions());
        
        offsetFixedClockBy(PROPOSITION_DURATION.minus(1, ChronoUnit.MINUTES));
        
        assertTrue(round.acceptsPropositions());
        round.addProposition(createProposition("1", "Fish "));
        
        assertTrue(round.acceptsPropositions());
        offsetFixedClockBy(PROPOSITION_DURATION);
        assertTrue(round.acceptsSelections());
    }
    
    @Test
    void selectionsCanBeSubmitted() {
        Round round = getRound();
        
        round.setSphinx(createPlayer());
        assertTrue(round.acceptsPropositions());
        
        round.addProposition(createProposition("1", "Joseph"));
        
        assertTrue(round.acceptsPropositions());
        offsetFixedClockBy(PROPOSITION_DURATION);
        
        round.addProposition(createProposition("2", "Joseph"));
        
        assertTrue(round.acceptsSelections());
    }
    
    @Test
    void addProposition() {
        Round round = getRound();
        Proposition proposition1 = new Proposition(UUID.randomUUID().toString(), List.of("Bruce", "Martha", "Selina"));
        round.addProposition(proposition1);
        Proposition proposition2 = new Proposition(UUID.randomUUID().toString(), List.of("Barry", "Wally"));
        round.setSphinx(createPlayer());
        round.addProposition(proposition2);
        assertEquals(2, round.getPropositions().size());
    }
    
    @Test
    void addSelection() {
        Round round = getRound();
        String playerId = "playerId";
        String propositionId = "propositionId";
        round.addSelection(playerId, propositionId);
        
        assertTrue(round.getSelections().containsKey(playerId));
        assertEquals(propositionId, round.getSelections().get(playerId));
    }
    
    @Test
    void getNumberOfPropositionsSubmitted() {
        Proposition proposition1 = mock(Proposition.class);
        when(proposition1.getPlayerIds()).thenReturn(List.of("1", "2"));
        Proposition proposition2 = mock(Proposition.class);
        when(proposition2.getPlayerIds()).thenReturn(List.of("34"));
        
        Round round = getRound();
        round.addProposition(proposition1);
        round.addProposition(proposition2);
        
        assertEquals(3, round.getNumberOfPropositionsSubmitted());
    }
    
    @Test
    void hasProposition() {
        Proposition proposition1 = mock(Proposition.class);
        when(proposition1.getId()).thenReturn("propId1");
        Proposition proposition2 = mock(Proposition.class);
        when(proposition2.getId()).thenReturn("propId2");
        
        Round round = getRound();
        round.addProposition(proposition1);
        round.addProposition(proposition2);
        
        assertTrue(round.hasProposition("propId1"));
        assertTrue(round.hasProposition("propId2"));
        assertFalse(round.hasProposition("notExistingId"));
    }
    
    @Test
    void closingThePropositionPhaseStartsTheSelectionWindowFromThatMoment() {
        Round round = getRound();
        round.setSphinx(createPlayer());
        Duration answeredAfter = Duration.ofMinutes(3);
        
        offsetFixedClockBy(answeredAfter);
        round.closePropositionPhase();
        
        Instant answeredAt = getFixedClockInstant().plus(answeredAfter);
        assertEquals(answeredAt, round.getPropositionSubmissionEnd());
        assertEquals(answeredAt.plus(SUBMISSION_DURATION), round.getSelectionSubmissionEnd());
        assertFalse(round.acceptsPropositions());
        assertTrue(round.acceptsSelections());
    }
    
    @Test
    void closingThePropositionPhaseTwiceKeepsTheFirstDeadline() {
        Round round = getRound();
        round.setSphinx(createPlayer());
        offsetFixedClockBy(Duration.ofMinutes(3));
        round.closePropositionPhase();
        Instant selectionEnd = round.getSelectionSubmissionEnd();
        
        offsetFixedClockBy(Duration.ofMinutes(4));
        round.closePropositionPhase();
        
        assertEquals(selectionEnd, round.getSelectionSubmissionEnd());
    }
    
    @Test
    void roundOnlyWaitsForRemainingPlayersForTheConfiguredTime() {
        Round round = getRound();
        
        assertFalse(round.hasWaitedForRemainingPlayers());
        offsetFixedClockBy(CONTINUE_WAIT_DURATION.plusSeconds(1));
        assertTrue(round.hasWaitedForRemainingPlayers());
    }
    
    @Test
    void findPropositionOf() {
        var round = getRound();
        var proposition = createDoubleSubmissionProposition("alice", "bob", "Wasser");
        round.addProposition(proposition);
        
        assertEquals(proposition, round.findPropositionOf("alice").orElseThrow());
        assertEquals(proposition, round.findPropositionOf("bob").orElseThrow());
        assertTrue(round.findPropositionOf("carol").isEmpty());
    }
    
    @Test
    void findSelectionOf() {
        var round = getRound();
        round.addSelection("alice", "prop-1");
        
        assertEquals("prop-1", round.findSelectionOf("alice").orElseThrow());
        assertTrue(round.findSelectionOf("bob").isEmpty());
    }
    
    @Test
    void isOwnUniqueProposition() {
        var round = getRound();
        var unique = createProposition("alice", "Wasser");
        var shared = createDoubleSubmissionProposition("bob", "carol", "Feuer");
        round.addProposition(unique);
        round.addProposition(shared);
        
        assertTrue(round.isOwnUniqueProposition("alice", unique.getId()));
        assertFalse(round.isOwnUniqueProposition("bob", unique.getId()));
        assertFalse(round.isOwnUniqueProposition("bob", shared.getId()));
        assertFalse(round.isOwnUniqueProposition("alice", "unknown"));
    }
    
    @Test
    void theSphinxAnswerIsFoundAlsoIfSharedOrMissing() {
        var round = getRound();
        round.setSphinx(new Player("sphinx", null, "Sphinx"));
        var other = createProposition("alice", "Wasser");
        round.addProposition(other);
        assertTrue(round.getSphinxAnswer().isEmpty());
        assertEquals(0, round.getAuthorPoints(other));

        var shared = createDoubleSubmissionProposition("bob", "sphinx", "Feuer");
        round.addProposition(shared);
        round.addSelection("alice", shared.getId());

        assertEquals(shared, round.getSphinxAnswer().orElseThrow());
        assertFalse(round.isSphinxAnswer(other));
        assertEquals(List.of("alice"), round.getSelectorsOf(shared));
        assertEquals(List.of(), round.getSelectorsOf(other));
        assertEquals(1, round.getSelectorPoints(shared));
        assertEquals(0, round.getSelectorPoints(other));
    }

    @Test
    void authorPointsLeaveOutThePointForFindingTheSphinx() {
        var round = getRound();
        round.setSphinx(new Player("sphinx", null, "Sphinx"));
        var sphinxAnswer = createProposition("sphinx", "Feuer");
        var bluff = createProposition("alice", "Wasser");
        round.addProposition(sphinxAnswer);
        round.addProposition(bluff);
        round.addSelection("alice", sphinxAnswer.getId());
        round.addSelection("bob", bluff.getId());
        round.addPoints(Map.of("alice", 1));
        round.addPoints(Map.of("alice", 1, "sphinx", 1));

        assertEquals(1, round.getAuthorPoints(bluff));
        assertEquals(1, round.getAuthorPoints(sphinxAnswer));

        var shared = createDoubleSubmissionProposition("bob", "carol", "Luft");
        assertEquals(0, round.getAuthorPoints(shared));
    }

    @Test
    void theLaughRevisionGrowsWithChangesOnly() {
        var round = getRound();
        var proposition = createProposition("alice", "Wasser");
        round.addProposition(proposition);

        assertFalse(round.setLaugh("bob", proposition, false));
        assertTrue(round.setLaugh("bob", proposition, true));
        assertFalse(round.setLaugh("bob", proposition, true));
        assertEquals(1, round.getLaughRevision());
        assertTrue(round.setLaugh("bob", proposition, false));
        assertEquals(2, round.getLaughRevision());
    }

    @Test
    void isFinishedAtLooksAtTheGivenMoment() {
        var round = getRound();
        assertFalse(round.isFinishedAt(getFixedClockInstant()));

        round.setSphinx(createPlayer());
        round.closePropositionPhase();
        round.closeSelectionPhase();

        assertTrue(round.isFinishedAt(getFixedClockInstant()));
        assertFalse(round.isFinishedAt(getFixedClockInstant().minusMillis(1)));
    }

    @Test
    void findPropositionAndParticipants() {
        var round = getRound();
        round.setSphinx(new Player("sphinx", null, "Sphinx"));
        var proposition = createProposition("alice", "Wasser");
        round.addProposition(proposition);
        round.addSelection("bob", proposition.getId());
        round.setAuthorGuesses(Map.of(proposition.getId(), "alice"));

        assertEquals(proposition, round.findProposition(proposition.getId()).orElseThrow());
        assertTrue(round.findProposition("unknown").isEmpty());
        assertEquals(Map.of(proposition.getId(), "alice"), round.getAuthorGuesses());
        assertTrue(List.of("sphinx", "alice", "bob").stream().allMatch(round::hasParticipant));
        assertFalse(round.hasParticipant("carol"));
    }

    private static Round getRound() {
        return new Round(ID, PROMPT, PROPOSITION_DURATION, PROPOSITION_ENTER_LIMIT, SUBMISSION_DURATION,
                CONTINUE_WAIT_DURATION);
    }
}