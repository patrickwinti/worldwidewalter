/**
 * Layout of the global styles.css with the longest name or answer a player can enter, written
 * without a single space. The markup mirrors the templates of the components using the classes.
 */
describe('long words on a phone', () => {
  const WORD = 'W'.repeat(42);
  let screen: HTMLElement;

  const templates: Record<string, string> = {
    'choice': `<button class="www-choice"><span class="www-choice__tick"></span>
      <span class="www-choice__text">${WORD}</span></button>`,
    'own choice': `<button class="www-choice www-choice--own"><span class="www-choice__mark"></span>
      <span class="www-choice__text">${WORD}</span><span class="www-choice__own-tag">Your suggestion</span></button>`,
    'revealed answer': `<div class="www-card"><div class="www-answer"><div class="www-answer__body">
      <p class="www-answer__text">${WORD}</p><p class="www-answer__meta">${WORD}</p></div>
      <button class="www-laugh"><span>😂</span><span class="www-laugh__count">12</span></button></div></div>`,
    'author guess': `<div class="www-choice www-choice--guess"><span class="www-choice__text">${WORD}</span>
      <select class="www-field www-guess__select"><option>${WORD}</option></select></div>`,
    'award': `<article class="www-card www-award"><span class="www-award__icon">😂</span><div class="www-award__body">
      <h3 class="www-award__title">Title</h3><p class="www-award__names">${WORD}</p></div></article>`,
    'podium': `<div class="www-podium">${`<div class="www-podium__spot"><span class="www-avatar">WW</span>
      <span class="www-podium__name">${WORD}</span></div>`.repeat(3)}</div>`,
    'ranking list': `<div class="www-ranklist__row"><span class="www-ranklist__pos">4</span>
      <span class="www-avatar www-avatar--sm">WW</span><span class="www-ranklist__name">${WORD}</span>
      <span class="www-ranklist__points">10</span></div>`,
    'lobby': `<div class="www-players">${`<div class="www-player"><span class="www-avatar">WW</span>
      <span class="www-player__name">${WORD}</span></div>`.repeat(4)}</div>`,
    'own sentence': `<ul class="www-own-prompts__list"><li class="www-own-prompts__item">
      <span class="www-own-prompts__text">${WORD}</span><button class="www-own-prompts__remove">×</button></li></ul>`,
    'sphinx': `<div class="www-sphinx"><span class="www-sphinx__badge"><span class="www-sphinx__eye"></span>Sphinx: ${WORD}</span>
      <p class="www-sphinx__q">What would ${WORD} say?</p></div>`,
    'prompt': `<p class="www-prompt"><span>I love </span><span class="www-gap www-gap--filled">${WORD}</span></p>`,
    'game info': `<p class="www-gameinfo">Playing as <strong>${WORD}</strong></p>`,
    'resume card': `<div class="www-resume-card__info"><p class="www-muted">as ${WORD}</p></div>`,
    'overlay': `<div class="www-overlay" style="position: absolute"><p class="www-overlay__text">Waiting for ${WORD}</p>
      <p class="www-overlay__sub">${WORD}</p></div>`,
  };

  beforeEach(() => {
    screen = document.createElement('div');
    screen.style.position = 'relative';
    document.body.appendChild(screen);
  });

  afterEach(() => screen.remove());

  for (const width of [320, 390]) {
    for (const [name, html] of Object.entries(templates)) {
      it(`stay inside the ${name} at ${width} px`, () => {
        // The padding of .www-screen on both sides.
        screen.style.width = (width - 48) + 'px';
        screen.innerHTML = html;

        expect(screen.scrollWidth).toBeLessThanOrEqual(screen.clientWidth);
        const avatars = Array.from(screen.querySelectorAll<HTMLElement>('.www-avatar'));
        avatars.forEach(avatar => expect(avatar.offsetWidth).toBe(avatar.offsetHeight));
      });
    }
  }
});
