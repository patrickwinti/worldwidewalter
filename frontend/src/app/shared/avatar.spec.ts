import { initials } from './avatar';

describe('initials', () => {
  it('takes the first two characters of a single word', () => {
    expect(initials('walter')).toBe('WA');
    expect(initials('W')).toBe('W');
  });

  it('takes the first character of the first and the last word', () => {
    expect(initials('  anna maria  meier ')).toBe('AM');
  });

  it('shows a question mark without a name', () => {
    expect(initials('  ')).toBe('?');
    expect(initials(undefined)).toBe('?');
    expect(initials(null)).toBe('?');
  });

  it('does not cut an emoji in half', () => {
    expect(initials('🦊 Fox 🐻')).toBe('🦊🐻');
    expect(initials('🦊fox')).toBe('🦊F');
    expect(initials('x🦊')).toBe('X🦊');
  });

  it('keeps joined emoji, flags and combined accents in one piece', () => {
    expect(initials('👩‍💻')).toBe('👩‍💻');
    expect(initials('👩‍💻 Ada')).toBe('👩‍💻A');
    expect(initials('🇨🇭👍🏽!')).toBe('🇨🇭👍🏽');
    expect(initials('e\u0301mile')).toBe('E\u0301M');
  });

  it('still keeps a simple emoji whole in a browser without Intl.Segmenter', () => {
    const segmenter = Object.getOwnPropertyDescriptor(Intl, 'Segmenter')!;
    Object.defineProperty(Intl, 'Segmenter', { ...segmenter, value: undefined });
    try {
      expect(initials('🦊 Fox 🐻')).toBe('🦊🐻');
    } finally {
      Object.defineProperty(Intl, 'Segmenter', segmenter);
    }
  });
});
