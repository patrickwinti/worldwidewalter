import { containsVisibleText, hasVisibleText, isNonEmptyString, joinGaps } from "./util";

describe('hasVisibleText', () => {
  for (const name of [undefined, '', '  ', '\t', '\u00A0', '\u200B', ' \u200B ', '\u200D', '\u3164']) {
    it(`finds nothing to see in ${JSON.stringify(name)} (${name ? encodeURIComponent(name) : ''})`, () => {
      expect(hasVisibleText(name)).toBeFalse();
    });
  }

  for (const name of ['Ann', ' a ', '7', '👩\u200D💻', 'محمد']) {
    it(`accepts ${name}`, () => {
      expect(hasVisibleText(name)).toBeTrue();
    });
  }
});

describe('isNonEmptyString', () => {
  it('should return false for empty string', () => {
    expect(isNonEmptyString('')).toBeFalse();
  });

  it('should return false for undefined', () => {
    expect(isNonEmptyString(undefined)).toBeFalse();
  });

  it('should return false for number', () => {
    expect(isNonEmptyString(3)).toBeFalse();
  });

  it('should return true for "a"', () => {
    expect(isNonEmptyString('a')).toBeTrue();
  });
});

describe('containsVisibleText', () => {
  it('should return false for empty array', () => {
    expect(containsVisibleText([])).toBeFalse();
  });

  it('should return false for array with empty strings', () => {
    expect(containsVisibleText(['', ' ', '\u200B', '\u3164'])).toBeFalse();
  });

  it('should return true if one entry contains non empty string', () => {
    expect(containsVisibleText(['\u200B', 'a'])).toBeTrue();
  });
});

describe('joinGaps', () => {
  it('separates the gaps by commas', () => {
    expect(joinGaps(['dog'])).toBe('dog');
    expect(joinGaps(['dog', 'cat'])).toBe('dog, cat');
  });

  it('shows which gaps were left empty', () => {
    expect(joinGaps(['', 'cat'])).toBe('…, cat');
    expect(joinGaps(['dog', ' \u200B', ''])).toBe('dog, …, …');
  });
});
