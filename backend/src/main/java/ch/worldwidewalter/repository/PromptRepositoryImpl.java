package ch.worldwidewalter.repository;

import ch.worldwidewalter.GameProperties;
import ch.worldwidewalter.model.Prompt;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Repository
class PromptRepositoryImpl implements PromptRepository {
    
    private final List<Prompt> defaultDeck;
    
    PromptRepositoryImpl(ResourceReader resourceReader, GameProperties gameProperties) {
        defaultDeck = resourceReader.readResource(gameProperties.getDefaultDeck());
    }
    
    @Override
    public List<Prompt> getPrompts() {
        List<Prompt> prompts = new ArrayList<>(defaultDeck);
        Collections.shuffle(prompts);
        return prompts;
    }
    
}
