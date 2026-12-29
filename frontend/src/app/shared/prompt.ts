/** The word that stands for a gap, as the decks spell it. */
const WALTER = 'WALTER';

/**
 * Recognises the placeholder the way the backend does (see WalterText there, which has the last
 * word): in any case, with the endings the decks use, but only as a whole word.
 */
const PLACEHOLDER =
  /(?<![\p{L}\p{M}\p{N}_])walter(?:e|t|ten|te|n|st|chen|s|ed|ing)?(?![\p{L}\p{M}\p{N}_])/giu;

/**
 * How many gaps the others will have to fill in.
 */
export function countGaps(text: string): number {
  return text.match(PLACEHOLDER)?.length ?? 0;
}

/**
 * Whether there is anything to read besides the gaps.
 */
export function hasTextAroundGaps(text: string): boolean {
  return /[\p{L}\p{N}]/u.test(text.replace(PLACEHOLDER, ''));
}

/**
 * Puts a placeholder in place of the selected text, set apart from the words next to it.
 *
 * @returns the new text and where the cursor belongs, i.e. behind the placeholder
 */
export function insertGap(text: string, selectionStart: number, selectionEnd: number): { text: string, cursor: number } {
  const before = text.slice(0, selectionStart);
  const after = text.slice(selectionEnd);
  const head = before + (/[\p{L}\p{M}\p{N}_,.;:!?]$/u.test(before) ? ' ' : '') + WALTER;
  return { text: head + (/^[\p{L}\p{M}\p{N}_]/u.test(after) ? ' ' : '') + after, cursor: head.length };
}
