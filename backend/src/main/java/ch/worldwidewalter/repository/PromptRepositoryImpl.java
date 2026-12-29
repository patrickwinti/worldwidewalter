package ch.worldwidewalter.repository;

import ch.worldwidewalter.GameProperties;
import ch.worldwidewalter.model.Deck;
import ch.worldwidewalter.model.Language;
import ch.worldwidewalter.model.Prompt;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

@Repository
class PromptRepositoryImpl implements PromptRepository {
    
    private final Map<Language, List<Prompt>> standardDecks;
    private final Map<Language, List<Prompt>> dirtyDecks;
    
    PromptRepositoryImpl(ResourceReader resourceReader, GameProperties gameProperties) {
        standardDecks = Map.of(
                Language.EN, resourceReader.readResource(gameProperties.getEnglishDeck()),
                Language.DE, resourceReader.readResource(gameProperties.getGermanDeck()));
        dirtyDecks = Map.of(
                Language.EN, resourceReader.readResource(gameProperties.getEnglishDirtyDeck()),
                Language.DE, resourceReader.readResource(gameProperties.getGermanDirtyDeck()));
    }
    
    @Override
    public List<Prompt> getPrompts(Language language, Deck deck) {
        List<Prompt> prompts = new ArrayList<>();
        if (deck != Deck.DIRTY) {
            prompts.addAll(standardDecks.get(language));
        }
        if (deck != Deck.STANDARD) {
            prompts.addAll(dirtyDecks.get(language));
        }
        Collections.shuffle(prompts);
        return prompts;
    }
    
}
