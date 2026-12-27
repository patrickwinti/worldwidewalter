package ch.worldwidewalter.service;

import ch.worldwidewalter.model.Player;
import ch.worldwidewalter.model.Round;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;
import java.util.Map;

import static ch.worldwidewalter.TestHelper.createDoubleSubmissionProposition;
import static ch.worldwidewalter.TestHelper.createProposition;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@SpringBootTest
class EvaluationServiceTest {
    
    private final EvaluationService evaluationService = new EvaluationServiceImpl();
    private static final String sphinxId = "Sphinx-ID";
    
    private Round mockRoundInRepository(int tempSphinxPoints, boolean atLeastOneNoneSphinxPropositionHasBeenSelected) {
        Round roundMock = mock(Round.class);
        when(roundMock.getPropositions()).thenReturn(List.of(
                createProposition("Player-ID-1", "orange"),
                createProposition("Player-ID-2", "green"),
                createProposition("Player-ID-3", "red"),
                createProposition(sphinxId, "blue")
        ));
        
        when(roundMock.getSphinx()).thenReturn(new Player(sphinxId, "sphinx-token", "Sphinx-Name"));
        when(roundMock.isHasNonSphinxPropositionBeenSelected()).thenReturn(atLeastOneNoneSphinxPropositionHasBeenSelected);
        when(roundMock.getTempSphinxPoints()).thenReturn(tempSphinxPoints);
        
        return roundMock;
    }
    
    private Round mockRoundWithSphinxDoublePropositionInRepository(int tempSphinxPoints, boolean atLeastOneNoneSphinxPropositionHasBeenSelected) {
        Round roundMock = mock(Round.class);
        when(roundMock.getPropositions()).thenReturn(List.of(
                createProposition("Player-ID-1", "orange"),
                createProposition("Player-ID-2", "green"),
                createProposition("Player-ID-3", "red"),
                createDoubleSubmissionProposition("Player-ID-4", sphinxId, "blue")
        
        ));
        
        when(roundMock.getSphinx()).thenReturn(new Player(sphinxId, "sphinx-token", "Sphinx-Name"));
        when(roundMock.isHasNonSphinxPropositionBeenSelected()).thenReturn(atLeastOneNoneSphinxPropositionHasBeenSelected);
        when(roundMock.getTempSphinxPoints()).thenReturn(tempSphinxPoints);
        
        return roundMock;
    }
    
    private Round mockRoundWithoutSphinxDoublePropositionInRepository(int tempSphinxPoints, boolean atLeastOneNoneSphinxPropositionHasBeenSelected) {
        Round roundMock = mock(Round.class);
        when(roundMock.getPropositions()).thenReturn(List.of(
                createDoubleSubmissionProposition("Player-ID-1", "Player-ID-2", "orange"),
                createProposition("Player-ID-2", "green"),
                createProposition("Player-ID-3", "red"),
                createProposition(sphinxId, "blue")
        
        ));
        
        when(roundMock.getSphinx()).thenReturn(new Player(sphinxId, "sphinx-token", "Sphinx-Name"));
        when(roundMock.isHasNonSphinxPropositionBeenSelected()).thenReturn(atLeastOneNoneSphinxPropositionHasBeenSelected);
        when(roundMock.getTempSphinxPoints()).thenReturn(tempSphinxPoints);
        
        return roundMock;
    }
    
    @Test
    void evaluateSelectionOfNonSphinxPropositionWithTempSpinxPoints() {
        
        Round roundMock = mockRoundInRepository(3, true);
        String idOfSelectedProposition = roundMock.getPropositions().get(0).getId();
        String propositionOriginatorId = roundMock.getPropositions().get(0).getPlayerIds().get(0);
        String selectorId = roundMock.getPropositions().get(2).getPlayerIds().get(0);
        
        Map<String, Integer> evaluation = evaluationService.evaluateSelection(roundMock, idOfSelectedProposition, selectorId);
        verify(roundMock).setHasNonSphinxPropositionBeenSelected(true);
        verify(roundMock).setTempSphinxPoints(0);
        
        assertEquals(2, evaluation.size());
        
        assertTrue(evaluation.containsKey(propositionOriginatorId));
        assertEquals(1, evaluation.get(propositionOriginatorId));
        
        assertTrue(evaluation.containsKey(sphinxId));
        assertEquals(3, evaluation.get(sphinxId));
    }
    
    @Test
    void evaluateSelectionOfOnlySphinxPropositions() {
        
        Round roundMock = mockRoundInRepository(3, false);
        String idOfSelectedProposition = roundMock.getPropositions().get(3).getId();
        String selectorId = roundMock.getPropositions().get(2).getPlayerIds().get(0);
        
        Map<String, Integer> evaluation = evaluationService.evaluateSelection(roundMock, idOfSelectedProposition, selectorId);
        verify(roundMock).setTempSphinxPoints(4);
        
        assertEquals(1, evaluation.size());
        assertTrue(evaluation.containsKey(selectorId));
        assertEquals(1, evaluation.get(selectorId));
    }
    
    @Test
    void evaluateSelectionOfSphinxPropositionWithNoTempSpinxPoints() {
        int tempSphinxPoints = 0;
        
        Round roundMock = mockRoundInRepository(tempSphinxPoints, true);
        InOrder inOrder = inOrder(roundMock);
        when(roundMock.getTempSphinxPoints()).thenReturn(tempSphinxPoints).thenReturn(tempSphinxPoints + 1);
        
        String idOfSelectedProposition = roundMock.getPropositions().get(3).getId();
        String selectorId = roundMock.getPropositions().get(2).getPlayerIds().get(0);
        
        Map<String, Integer> evaluation = evaluationService.evaluateSelection(roundMock, idOfSelectedProposition, selectorId);
        
        assertEquals(2, evaluation.size());
        
        assertTrue(evaluation.containsKey(selectorId));
        assertEquals(1, evaluation.get(selectorId).intValue());
        
        assertTrue(evaluation.containsKey(sphinxId));
        assertEquals(tempSphinxPoints + 1, evaluation.get(sphinxId).intValue());
        
        inOrder.verify(roundMock, times(1)).setTempSphinxPoints(tempSphinxPoints + 1);
        inOrder.verify(roundMock, times(1)).setTempSphinxPoints(0);
        inOrder.verifyNoMoreInteractions();
    }
    
    @Test
    void evaluateDuplicatePropositionSpinxSelected() {
        Round roundMock = mockRoundWithSphinxDoublePropositionInRepository(0, true);
        
        String idOfSelectedProposition = roundMock.getPropositions().get(3).getId();
        String selectorId = roundMock.getPropositions().get(3).getPlayerIds().get(0);
        
        Map<String, Integer> evaluation = evaluationService.evaluateSelection(roundMock, idOfSelectedProposition, selectorId);
        
        assertEquals(2, evaluation.size());
        assertTrue(evaluation.containsKey(selectorId));
        assertEquals(1, evaluation.get(selectorId).intValue());
        assertTrue(evaluation.containsKey(sphinxId));
        assertEquals(0, evaluation.get(sphinxId).intValue());
    }
    
    @Test
    void evaluateSelectorHasSubmittedDuplicatePropositionAndSelectedUniqueNonSphinxProposition() {
        Round roundMock = mockRoundWithSphinxDoublePropositionInRepository(3, true);
        
        String idOfSelectedProposition = roundMock.getPropositions().get(2).getId();
        String selectorId = roundMock.getPropositions().get(3).getPlayerIds().get(0);
        String proposerId = roundMock.getPropositions().get(2).getPlayerIds().get(0);
        
        Map<String, Integer> evaluation = evaluationService.evaluateSelection(roundMock, idOfSelectedProposition, selectorId);
        verify(roundMock).getTempSphinxPoints();
        verify(roundMock).setTempSphinxPoints(0);
        
        assertEquals(2, evaluation.size());
        
        assertTrue(evaluation.containsKey(proposerId));
        assertEquals(1, evaluation.get(proposerId).intValue());
        
        assertTrue(evaluation.containsKey(sphinxId));
        assertEquals(3, evaluation.get(sphinxId).intValue());
    }
    
    @Test
    void evaluateSelectorHasSubmittedDuplicatePropositionAndSelectedDuplicateNonSphinxProposition() {
        Round roundMock = mockRoundWithoutSphinxDoublePropositionInRepository(3, true);
        
        String selectorId = roundMock.getPropositions().get(0).getPlayerIds().get(0);
        String idOfSelectedProposition = roundMock.getPropositions().get(0).getId();
        
        Map<String, Integer> evaluation = evaluationService.evaluateSelection(roundMock, idOfSelectedProposition, selectorId);
        
        verify(roundMock).getTempSphinxPoints();
        verify(roundMock).setTempSphinxPoints(0);
        
        assertEquals(1, evaluation.size());
        assertTrue(evaluation.containsKey(sphinxId));
        assertEquals(3, evaluation.get(sphinxId));
    }
    
    @Test
    void evaluateIllegalSelection() {
        Round roundMock = mockRoundInRepository(0, false);
        String idOfSelectedProposition = roundMock.getPropositions().get(2).getId();
        String selectorId = roundMock.getPropositions().get(2).getPlayerIds().get(0);
        
        Map<String, Integer> evaluation = evaluationService.evaluateSelection(roundMock, idOfSelectedProposition, selectorId);
        
        assertEquals(0, evaluation.size());
    }
    
    @Test
    void evaluateIllegalSelectionSphinxIsSelector() {
        Round roundMock = mockRoundInRepository(0, false);
        String idOfSelectedProposition = roundMock.getPropositions().get(2).getId();
        String selectorId = roundMock.getPropositions().get(3).getPlayerIds().get(0);
        
        Map<String, Integer> evaluation = evaluationService.evaluateSelection(roundMock, idOfSelectedProposition, selectorId);
        
        assertEquals(0, evaluation.size());
    }
}
