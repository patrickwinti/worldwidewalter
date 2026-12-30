/** Longest answer for a gap; same as PropositionSubmissionDto.gaps in api/. */
export const MAX_INPUT_LENGTH = 42;
/** Longest name of a player; same as PlayerJoinRequestDto.playerName in api/. */
export const MAX_NAME_LENGTH = 20;
export const GAME_ID_LENGTH = 4;
/** Longest sentence a player can add; same as CustomPromptSubmissionDto.text in api/. */
export const MAX_PROMPT_LENGTH = 200;
/** Length of a game; the bounds are those of GameCreationRequestDto.numberOfRounds. */
export const MIN_ROUNDS = 1;
export const MAX_ROUNDS = 50;
export const DEFAULT_ROUNDS = 10;
