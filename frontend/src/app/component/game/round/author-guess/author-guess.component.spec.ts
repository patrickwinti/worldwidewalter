import { ComponentFixture, TestBed } from '@angular/core/testing';
import { AuthorGuessDto, PropositionDto } from '@api';
import { AuthorGuessComponent } from './author-guess.component';
import { TranslatePipe } from '../../../../i18n/translate.pipe';

describe('AuthorGuessComponent', () => {
  let fixture: ComponentFixture<AuthorGuessComponent>;
  let emitted: jasmine.Spy;
  const selects = () => Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('select'));
  const pick = (index: number, playerId: string) => {
    selects()[index].value = playerId;
    selects()[index].dispatchEvent(new Event('change'));
    fixture.detectChanges();
  };
  const proposition = (id: string, own = false): PropositionDto =>
    ({id, gaps: [id], numberOfAuthors: 1, readOnly: true, own});

  const show = (authorGuesses: AuthorGuessDto[] = []) => {
    fixture = TestBed.createComponent(AuthorGuessComponent);
    fixture.componentInstance.propositionSelectionDto = {
      roundId: 'r1',
      propositions: [proposition('p1'), proposition('mine', true), proposition('p2')],
      authorCandidates: [{id: 'ann', playerName: 'Ann'}, {id: 'ben', playerName: 'Ben'}],
      authorGuesses
    };
    emitted = jasmine.createSpy('guesses');
    fixture.componentInstance.guessesChanged.subscribe(emitted);
    fixture.detectChanges();
  };

  beforeEach(() => TestBed.configureTestingModule({
    declarations: [AuthorGuessComponent, TranslatePipe]
  }).compileComponents());

  it('asks for the author of every answer but the own one', () => {
    show();
    expect(selects().map(select => select.value)).toEqual(['', '']);
    expect(Array.from(selects()[0].options, option => option.value)).toEqual(['', 'ann', 'ben']);
  });

  it('shows which gap of an answer was left empty, also to screen readers', () => {
    fixture = TestBed.createComponent(AuthorGuessComponent);
    fixture.componentInstance.propositionSelectionDto = {
      roundId: 'r1', propositions: [{...proposition('p1'), gaps: ['', 'cat']}]
    };
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('.www-choice__text').textContent.trim()).toBe('…, cat');
    expect(selects()[0].getAttribute('aria-label')).toContain('…, cat');
  });

  it('emits all guesses with every change, also when one is taken back', () => {
    show();
    pick(0, 'ann');
    pick(1, 'ben');
    expect(emitted.calls.mostRecent().args[0]).toEqual([
      {propositionId: 'p1', playerId: 'ann'}, {propositionId: 'p2', playerId: 'ben'}]);

    pick(0, '');
    expect(emitted.calls.mostRecent().args[0]).toEqual([{propositionId: 'p2', playerId: 'ben'}]);
  });

  it('moves a player who is picked twice, as everybody wrote one answer', () => {
    show();
    pick(0, 'ann');
    expect(selects()[1].options[1].text).toContain('✓');
    pick(1, 'ann');

    expect(selects().map(select => select.value)).toEqual(['', 'ann']);
    expect(emitted.calls.mostRecent().args[0]).toEqual([{propositionId: 'p2', playerId: 'ann'}]);
  });

  it('starts with the saved guesses after a reload', () => {
    show([{propositionId: 'p2', playerId: 'ben'}]);
    expect(selects().map(select => select.value)).toEqual(['', 'ben']);
  });
});
