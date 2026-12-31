/**
 * Deterministic avatar helpers: the same player name always yields the same
 * initials and the same hue, so avatars stay stable across rounds and clients
 * without the backend having to send any avatar data.
 */

/** Splits a text into what a reader sees as characters, so that an emoji made of several code points stays whole. */
function visibleCharacters(text: string): string[] {
  if (!Intl.Segmenter) {
    // older browsers: at least no broken halves, though a joined emoji comes apart
    return Array.from(text);
  }
  return Array.from(new Intl.Segmenter(undefined, { granularity: 'grapheme' }).segment(text), part => part.segment);
}

/** One or two characters that stand for a player: of the first and the last word, or the first two of a single word. */
export function initials(name: string | undefined | null): string {
  const cleaned = (name ?? '').trim();
  if (cleaned.length === 0) {
    return '?';
  }
  const parts = cleaned.split(/\s+/).filter(Boolean);
  if (parts.length === 1) {
    return visibleCharacters(parts[0]).slice(0, 2).join('').toUpperCase();
  }
  return (visibleCharacters(parts[0])[0] + visibleCharacters(parts[parts.length - 1])[0]).toUpperCase();
}

export function avatarHue(name: string | undefined | null): number {
  const cleaned = (name ?? '').trim();
  let hash = 0;
  for (let i = 0; i < cleaned.length; i++) {
    hash = (hash << 5) - hash + cleaned.charCodeAt(i);
    hash |= 0;
  }
  return Math.abs(hash) % 360;
}
