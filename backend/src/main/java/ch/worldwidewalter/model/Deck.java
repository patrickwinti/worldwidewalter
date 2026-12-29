package ch.worldwidewalter.model;

/**
 * Which built-in prompts a game draws from. Each language has its own standard and dirty ones.
 */
public enum Deck {
    STANDARD,
    /** The standard and the dirty prompts shuffled together. */
    MIXED,
    DIRTY;

    /**
     * Whether players may come across prompts for adults, so that the lobby can warn them.
     *
     * @return true for every deck that contains dirty prompts
     */
    public boolean hasAdultContent() {
        return this != STANDARD;
    }
}
