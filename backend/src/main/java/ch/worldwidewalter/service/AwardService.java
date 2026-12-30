package ch.worldwidewalter.service;

import ch.worldwidewalter.model.Award;
import ch.worldwidewalter.model.Game;

import java.util.List;

/**
 * Works out the awards of a match from its rounds.
 */
public interface AwardService {

    /**
     * Computes the awards the match has earned so far, in the order of
     * {@link ch.worldwidewalter.model.AwardType}:
     * <ul>
     *     <li><b>Best bluffer:</b> most votes for suggestions of their own while not being the
     *     Sphinx. Only suggestions nobody else wrote as well count, like for the points.</li>
     *     <li><b>Best Sphinx reader:</b> picked the Sphinx's answer most often.</li>
     *     <li><b>Most predictable Sphinx:</b> largest share of the votes that found their answer, over
     *     all their rounds as the Sphinx with an answer. A share, because not everybody is the Sphinx
     *     equally often or before equally many voters.</li>
     *     <li><b>Funniest answer:</b> the answer with the most laughs, by whoever wrote it.</li>
     * </ul>
     * Only finished rounds count, so nothing about a running one can be read off the awards. Players
     * who left before the game ended cannot win, but their votes and laughs still count. Tied
     * winners share an award. It is left out if too many are tied, or if there is too little to base it on; see the
     * constants of the implementation.
     *
     * @param game the game to look at
     * @return the awards with a meaningful winner, possibly none
     */
    List<Award> getAwards(Game game);
}
