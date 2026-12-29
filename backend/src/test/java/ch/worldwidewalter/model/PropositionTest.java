package ch.worldwidewalter.model;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PropositionTest {
    
    @Test
    void testNotNullViolation() {
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        
        Proposition proposition = new Proposition(null, List.of("Car", "Plane", "boat"));
        Set<ConstraintViolation<Proposition>> violations = validator.validate(proposition);
        
        assertEquals(1, violations.size());
    }
    
    @Test
    void submittingTheSamePropositionTwiceCountsThePlayerOnce() {
        Proposition proposition = new Proposition(UUID.randomUUID().toString(), List.of("Car"));
        String playerId = "player-1";
        
        proposition.submittedBy(playerId);
        proposition.submittedBy(playerId);
        
        assertEquals(List.of(playerId), proposition.getPlayerIds());
        assertFalse(proposition.hasDuplicates());
    }
    
    @Test
    void testNoViolation() {
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        
        Proposition proposition = new Proposition(UUID.randomUUID().toString(), List.of("Car", "Plane", "boat"));
        Set<ConstraintViolation<Proposition>> violations = validator.validate(proposition);
        
        assertEquals(0, violations.size());
    }

    @Test
    void everyGapHasToBeTheSame() {
        Proposition proposition = proposition("the dog", "Bed!");
        
        assertTrue(proposition.hasSameGaps(List.of("Dog", "a bed"), Language.EN));
        assertFalse(proposition.hasSameGaps(List.of("Dog", "sofa"), Language.EN));
        assertFalse(proposition.hasSameGaps(List.of("bed", "dog"), Language.EN));
        assertFalse(proposition.hasSameGaps(List.of("Dog"), Language.EN));
    }
    
    @Test
    void aGapLeftEmptyIsNotADuplicateOfPunctuation() {
        assertFalse(proposition("dog", "").hasSameGaps(List.of("dog", "?"), Language.EN));
        assertTrue(proposition("dog", "").hasSameGaps(List.of("dog", " "), Language.EN));
    }
    
    @Test
    void anAnswerHasToFitEveryAuthorsSpelling() {
        // "Ex" fits both, but that must not merge the two of them.
        Proposition proposition = proposition("Ex");
        assertTrue(proposition.hasSameGaps(List.of("der Ex"), Language.DE));
        proposition.submittedBy("player-2", List.of("der Ex"));
        
        assertFalse(proposition.hasSameGaps(List.of("die Ex"), Language.DE));
        assertTrue(proposition.hasSameGaps(List.of("ein Ex"), Language.DE));
    }
    
    @Test
    void showsTheSpellingMostAuthorsUsed() {
        Proposition proposition = proposition("Dog");
        proposition.submittedBy("player-2", List.of("the dog!"));
        proposition.submittedBy("player-3", List.of("the dog!"));
        
        assertEquals(List.of("the dog!"), proposition.getGaps());
        assertEquals(List.of("player-1", "player-2", "player-3"), proposition.getPlayerIds());
    }
    
    @Test
    void theOrderOfTheAuthorsDoesNotShowInTheSpelling() {
        // The sphinx may be either of them; neither being first nor being the sphinx may matter.
        Proposition one = proposition("dog");
        one.submittedBy("player-2", List.of("The Dog"));
        Proposition other = proposition("The Dog");
        other.submittedBy("player-2", List.of("dog"));
        
        assertEquals(one.getGaps(), other.getGaps());
    }
    
    @Test
    void repeatingASubmissionDoesNotCountItsSpellingTwice() {
        Proposition proposition = proposition("dog");
        proposition.submittedBy("player-2", List.of("Dog"));
        List<String> shown = proposition.getGaps();
        proposition.submittedBy("player-1", List.of("dog"));
        proposition.submittedBy("player-1", List.of("dog"));
        
        assertEquals(shown, proposition.getGaps());
        assertEquals(2, proposition.getPlayerIds().size());
    }
    
    private static Proposition proposition(String... gaps) {
        Proposition proposition = new Proposition(UUID.randomUUID().toString(), List.of(gaps));
        proposition.submittedBy("player-1");
        return proposition;
    }
}
