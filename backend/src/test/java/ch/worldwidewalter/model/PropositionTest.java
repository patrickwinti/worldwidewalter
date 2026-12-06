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
}