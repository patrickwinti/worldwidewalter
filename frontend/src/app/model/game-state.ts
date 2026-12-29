export enum GameState {
  INITIALIZATION,
  REQUEST_NEW_ROUND,
  ENTER_PROPOSITION,
  SELECT_PROPOSITION,
  SHOW_RESULTS_AND_RANKING,
  /** The game is over; everybody sees the final ranking. */
  GAME_ENDED
}
