export function isNonEmptyString(input: any): boolean {
  return input !== undefined && typeof(input) === 'string' && input.trim().length > 0;
}

/** Everything drawn as nothing; the backend has the same list in VisibleText. */
const INVISIBLE = /[\s\p{Z}\p{Cc}\p{Cf}\u034F\u115F\u1160\u2800\u3164\uFFA0\uFE00-\uFE0F]/gu;

/**
 * Whether a text has anything to see in it: more than spaces, zero-width characters and the like.
 */
export function hasVisibleText(text: string | undefined): boolean {
  return !!text && text.replace(INVISIBLE, '').length > 0;
}

/** Whether at least one of the texts, e.g. the gaps of an answer, has anything to see in it. */
export function containsVisibleText(texts: string[]): boolean {
  return texts.some(hasVisibleText);
}

/** An answer on one line; "…" stands for a gap left empty, so that one can tell which gap it was. */
export function joinGaps(gaps: string[]): string {
  return gaps.map(gap => hasVisibleText(gap) ? gap : '…').join(', ');
}

/**
 * Brings a game code typed by hand or taken from a link into the form the backend hands out (upper
 * case), so that it can be compared with the code of a remembered game.
 */
export function normalizeGameId(gameId: string): string {
  return gameId.trim().toUpperCase();
}

/**
 * Link that takes another player directly to joining the given game.
 */
export function getJoinUrl(gameId: string): string {
  return window.location.origin + '/?gameId=' + encodeURIComponent(gameId);
}
