package ch.worldwidewalter;

import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;

import java.time.Duration;

/**
 * Container for environment properties
 */
@Getter
@Configuration
public class GameProperties {
    @Value("${round.proposition-submission-duration}")
    private Duration propositionSubmissionDuration;
    @Value("${round.enter-limit-duration}")
    private Duration roundEnterLimitDuration;
    @Value("${round.selection-submission-duration}")
    private Duration selectionSubmissionDuration;
    /** How long a round still waits for the answer of the sphinx when everybody else's time is up. */
    @Value("${round.sphinx-extra-time}")
    private Duration sphinxExtraTime;
    @Value("${round.continue-wait-duration}")
    private Duration continueWaitDuration;
    /** How long the host has to extend the game once its last round is over, before it ends by itself. */
    @Value("${round.extension-wait-duration}")
    private Duration extensionWaitDuration;
    /** Length of a game whose creator did not choose one. */
    @Value("${game.default-number-of-rounds}")
    private int defaultNumberOfRounds;
    @Value("${game.maximum-players}")
    private int maximumAmountOfActivePlayersPerGame;
    /** Upper bound on games held in memory at once, so a flood of creations cannot exhaust the heap. */
    @Value("${game.maximum-open-games}")
    private int maximumOpenGames;
    @Value("${game.minimum-players}")
    private int minimumAmountOfActivePlayersPerGame;
    /** Upper bounds on what players add in the lobby; only prompts still to be played count. */
    @Value("${game.custom-prompts.maximum-per-player}")
    private int maximumCustomPromptsPerPlayer;
    @Value("${game.custom-prompts.maximum-per-game}")
    private int maximumCustomPromptsPerGame;
    @Value("${game.custom-prompts.maximum-gaps}")
    private int maximumCustomPromptGaps;
    @Value("${prompt.deck-en.location}")
    private Resource englishDeck;
    @Value("${prompt.deck-de.location}")
    private Resource germanDeck;
    @Value("${prompt.dirty-deck-en.location}")
    private Resource englishDirtyDeck;
    @Value("${prompt.dirty-deck-de.location}")
    private Resource germanDirtyDeck;
}