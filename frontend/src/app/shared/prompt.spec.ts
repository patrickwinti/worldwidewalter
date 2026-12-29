import { countGaps, hasTextAroundGaps, insertGap } from "./prompt";

describe('prompt', () => {
  const gaps: [string, number][] = [
    ['I love walter.', 1],
    ['Walter loves "WALTER"', 2],
    ['Er will Walter waltern, Walterchen!', 3],
    ['Das Walter-Gerät', 1],
    ['No gap', 0],
    ['Skywalter and Waltraud', 0],
    ['Öwalter, walterö', 0],
    ['', 0],
  ];
  for (const [text, count] of gaps) {
    it(`finds ${count} gaps in "${text}"`, () => expect(countGaps(text)).toBe(count));
  }

  it('tells a sentence from mere gaps', () => {
    expect(hasTextAroundGaps('Walter and')).toBeTrue();
    expect(hasTextAroundGaps('Walter, "WALTER"?!')).toBeFalse();
  });

  it('inserts a gap at the cursor, set apart from the words around it', () => {
    expect(insertGap('', 0, 0)).toEqual({text: 'WALTER', cursor: 6});
    expect(insertGap('I love', 6, 6)).toEqual({text: 'I love WALTER', cursor: 13});
    expect(insertGap('I love .', 7, 7)).toEqual({text: 'I love WALTER.', cursor: 13});
    expect(insertGap('I love "".', 8, 8)).toEqual({text: 'I love "WALTER".', cursor: 14});
    expect(insertGap('I lovedogs', 6, 6)).toEqual({text: 'I love WALTER dogs', cursor: 13});
  });

  it('replaces the selected word', () => {
    expect(insertGap('I love my dog.', 7, 13)).toEqual({text: 'I love WALTER.', cursor: 13});
  });
});
