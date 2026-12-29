const STORAGE_KEY = 'revealProgress';

/**
 * How many steps of the reveal this tab has already shown for the given round, so that a reload
 * goes on from there instead of playing it again. Kept per tab and for the latest round only.
 */
export function getRevealProgress(roundId: string): number {
  try {
    const saved = JSON.parse(sessionStorage.getItem(STORAGE_KEY) ?? 'null');
    return saved?.roundId === roundId && Number.isInteger(saved.step) ? saved.step : 0;
  } catch {
    // Storage blocked or unreadable: the reveal just starts at the beginning.
    return 0;
  }
}

/** Remembers how far the reveal of the given round has got; see {@link getRevealProgress}. */
export function saveRevealProgress(roundId: string, step: number): void {
  try {
    sessionStorage.setItem(STORAGE_KEY, JSON.stringify({ roundId, step }));
  } catch {
    // See above.
  }
}
