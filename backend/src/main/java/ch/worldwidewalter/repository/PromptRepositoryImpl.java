package ch.worldwidewalter.repository;

import ch.worldwidewalter.GameProperties;
import ch.worldwidewalter.model.Language;
import ch.worldwidewalter.model.Prompt;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

@Repository
class PromptRepositoryImpl implements PromptRepository {
    
    private final Map<Language, List<Prompt>> decks;
    
    PromptRepositoryImpl(ResourceReader resourceReader, GameProperties gameProperties) {
        decks = Map.of(
                Language.EN, resourceReader.readResource(gameProperties.getEnglishDeck()),
                Language.DE, resourceReader.readResource(gameProperties.getGermanDeck()));
    }
    
    @Override
    public List<Prompt> getPrompts(Language language) {
        List<Prompt> prompts = new ArrayList<>(decks.get(language));
        Collections.shuffle(prompts);
        return prompts;
    }
    
}
