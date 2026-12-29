import { getRevealProgress, saveRevealProgress } from './reveal-progress';

describe('reveal progress', () => {
  beforeEach(() => sessionStorage.clear());
  afterAll(() => sessionStorage.clear());

  it('is remembered for the latest round only', () => {
    expect(getRevealProgress('r1')).toBe(0);
    saveRevealProgress('r1', 3);
    expect(getRevealProgress('r1')).toBe(3);
    expect(getRevealProgress('r2')).toBe(0);
    saveRevealProgress('r2', 1);
    expect(getRevealProgress('r1')).toBe(0);
  });

  it('starts at the beginning if the stored value is unusable', () => {
    for (const value of ['{', '"r1"', '{"roundId":"r1"}', '{"roundId":"r1","step":"x"}']) {
      sessionStorage.setItem('revealProgress', value);
      expect(getRevealProgress('r1')).toBe(0);
    }
  });

  it('does without storage', () => {
    spyOn(Storage.prototype, 'getItem').and.throwError('blocked');
    spyOn(Storage.prototype, 'setItem').and.throwError('blocked');
    expect(() => saveRevealProgress('r1', 1)).not.toThrow();
    expect(getRevealProgress('r1')).toBe(0);
  });
});
