package ch.worldwidewalter.utils;

import ch.worldwidewalter.model.Game;

/**
 * Interface to denote that the changes done to the object are of transactional nature, meaning the object will be
 * changed and then saved. This is a pessimistic lock behavior
 *
 * @param <R> optional return type if needed
 */
@FunctionalInterface
public interface GameTransaction<R> {
    /**
     * Allows for change to given object before saving
     *
     * @param game object that will be edited
     * @return optional value in case necessary
     */
    R transactionalChange(Game game);
}
