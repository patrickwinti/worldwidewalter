/** Layout of the podium in the global styles.css. The markup mirrors RankingDisplayComponent. */
describe('podium', () => {
  let podium: HTMLElement;

  const show = (...spots: { name: string, first?: boolean }[]) => {
    podium.innerHTML = spots.map(({name, first}) => `<div class="www-podium__spot ${first ? 'www-podium__spot--first' : ''}">
      <span class="www-podium__rank">1</span><span class="www-avatar">AB</span>
      <span class="www-podium__name">${name}</span><span class="www-podium__points">3</span></div>`).join('');
    return Array.from(podium.children).map(spot => (spot as HTMLElement).offsetHeight);
  };

  beforeEach(() => {
    podium = document.createElement('div');
    podium.className = 'www-podium';
    podium.style.width = '312px';
    document.body.appendChild(podium);
  });

  afterEach(() => podium.remove());

  it('raises the winner above the others, even if their names take more lines', () => {
    for (const [second, third] of [['Bea', 'Cem'], ['Maximilian Alexander', 'Cem'], ['Bea', 'Maximilian Alexander']]) {
      const heights = show({name: 'Ann', first: true}, {name: second}, {name: third});

      expect(heights[0]).toBeGreaterThan(heights[1]);
      expect(heights[1]).toBe(heights[2]);
    }
  });

  it('puts tied winners at the same height', () => {
    const heights = show({name: 'Ann', first: true}, {name: 'Maximilian Alexander', first: true}, {name: 'Cem'});

    expect(heights[0]).toBe(heights[1]);
    expect(heights[0]).toBeGreaterThan(heights[2]);
  });
});
