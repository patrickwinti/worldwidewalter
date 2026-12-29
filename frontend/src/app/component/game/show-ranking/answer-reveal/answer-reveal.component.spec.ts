import { Component } from '@angular/core';
import { ComponentFixture, fakeAsync, TestBed, tick } from '@angular/core/testing';
import { of, Subject, throwError } from 'rxjs';
import { LaughsDto, ResultDto, RoundDto, SelectionDto } from '@api';
import { AnswerRevealComponent } from './answer-reveal.component';
import { RevealedAnswerComponent } from '../revealed-answer/revealed-answer.component';
import { PromptDisplayComponent } from '../../prompt-display/prompt-display.component';
import { TranslatePipe } from '../../../../i18n/translate.pipe';
import { GameService } from '../../../../service/game.service';
import { LanguageService } from '../../../../service/language.service';
import { StateService } from '../../../../service/state.service';
import { WsService } from '../../../../service/ws.service';
import { getGameServiceMock, getWsServiceMock } from '../../../../testing/mock-services';
import { getRevealProgress, saveRevealProgress } from '../../../../shared/reveal-progress';

@Component({
  template: `<www-answer-reveal [round]="round" [result]="result" prompt="I love <<walter>>.">
    <p afterReveal class="ranking">Ranking</p><button class="continue">Continue</button></www-answer-reveal>`,
  standalone: false,
})
class HostComponent {
  round = {id: 'r1', sphinx: {id: '', playerName: 'Sven'}} as RoundDto;
  result: ResultDto;
}

const TOPIC = '/topic/games/ABCD/laughs';
/** Longer than any reveal. */
const WHOLE_REVEAL_MS = 20_000;

function answer(id: string, selectors: string[], more: Partial<SelectionDto> = {}): SelectionDto {
  return {
    propositionId: id, gaps: [id], authors: ['by ' + id], selectors, sphinxResponse: false,
    authorPoints: selectors.length, selectorPoints: 0, own: false, laughedByMe: false, ...more
  };
}

function laughs(revision: number, count: number, roundId = 'r1'): LaughsDto {
  return {roundId, revision, counts: [{propositionId: 'cake', count}]};
}

describe('AnswerRevealComponent', () => {
  let fixture: ComponentFixture<HostComponent>;
  let gameService: jasmine.SpyObj<GameService>;
  let wsService: jasmine.SpyObj<WsService>;
  let connected: Subject<void>;
  let reducedMotion: boolean;

  const sphinx = answer('pizza', ['Ben'], {sphinxResponse: true, selectorPoints: 1});
  const page = (): HTMLElement => fixture.nativeElement;
  const texts = (selector: string) => Array.from(page().querySelectorAll(selector), element => element.textContent!.trim());
  const answers = () => texts('.www-answer__text');
  const isSphinxRevealed = () => page().querySelector('.www-gap--filled') !== null;
  const isFinished = () => page().querySelector('.ranking') !== null && page().querySelector('.continue') !== null;
  const after = (ms: number) => {
    tick(ms);
    fixture.detectChanges();
  };
  const start = (selections: SelectionDto[], state: Partial<ResultDto> = {}) => {
    fixture = TestBed.createComponent(HostComponent);
    fixture.componentInstance.result = {ranking: [], selections, laughs: laughs(0, 0), ...state};
    fixture.detectChanges();
  };
  const laughButton = () => page().querySelector<HTMLButtonElement>('.www-answers .www-laugh')!;
  const push = (payload: LaughsDto) => {
    wsService.subscribe.calls.mostRecent().args[1](payload);
    fixture.detectChanges();
  };

  beforeEach(async () => {
    sessionStorage.clear();
    gameService = getGameServiceMock();
    wsService = getWsServiceMock();
    connected = new Subject<void>();
    wsService.getConnectedObservable.and.returnValue(connected);
    reducedMotion = false;
    spyOn(window, 'matchMedia').and.callFake(() => ({matches: reducedMotion}) as MediaQueryList);
    await TestBed.configureTestingModule({
      declarations: [HostComponent, AnswerRevealComponent, RevealedAnswerComponent, PromptDisplayComponent, TranslatePipe],
      providers: [{provide: GameService, useValue: gameService}, {provide: WsService, useValue: wsService}]
    }).compileComponents();
    TestBed.inject(StateService).setGameId('ABCD');
  });

  afterEach(() => sessionStorage.clear());

  describe('sequence', () => {
    it('scrolls up for the first answer and again for the climax, and dims the others only then', fakeAsync(() => {
    const scrollTo = spyOn(window, 'scrollTo') as jasmine.Spy;
    const isDimmed = () => page().querySelector('.www-answers--dimmed') !== null;
    start([sphinx, answer('cake', [])]);
    expect(scrollTo).toHaveBeenCalledTimes(1);
    after(500);
    expect(answers()).toEqual(['cake']);
    expect(scrollTo).toHaveBeenCalledTimes(1);
    expect(isDimmed()).toBeFalse();

    after(2000);
    expect(isSphinxRevealed()).toBeTrue();
    expect(scrollTo).toHaveBeenCalledTimes(2);
    expect(isDimmed()).toBeTrue();

    after(WHOLE_REVEAL_MS);
    expect(isFinished()).toBeTrue();
    expect(scrollTo).toHaveBeenCalledTimes(2);
    expect(isDimmed()).toBeFalse();
  }));

  it('goes from the least picked answer to the Sphinx and then the ranking', fakeAsync(() => {
      start([answer('cake', ['Cleo', 'Dora']), sphinx, answer('soup', [])]);
      expect(answers()).toEqual([]);

      after(500);
      expect(answers()).toEqual(['soup']);
      after(1800);
      expect(answers()).toEqual(['cake', 'soup']);
      expect(isSphinxRevealed()).toBeFalse();
      after(2000);
      expect(isSphinxRevealed()).toBeTrue();
      expect(isFinished()).toBeFalse();
      after(1500);
      expect(isFinished()).toBeTrue();
    }));

    it('stays short with twelve players', fakeAsync(() => {
      start([sphinx, ...Array.from({length: 11}, (_, i) => answer('a' + i, []))]);

      after(15_000);

      expect(answers().length).toBe(11);
      expect(isFinished()).toBeTrue();
    }));

    it('can be skipped, without "Continue" appearing under a double tap', fakeAsync(() => {
      start([answer('cake', []), sphinx, answer('soup', [])]);
      page().querySelector<HTMLButtonElement>('.www-dock button')!.click();
      fixture.detectChanges();

      expect(answers().length).toBe(2);
      expect(isSphinxRevealed()).toBeTrue();
      expect(page().querySelector('button.www-btn, .continue')).toBeNull();
      after(500);
      expect(isFinished()).toBeTrue();
    }));

    it('is not played for players who prefer reduced motion', () => {
      reducedMotion = true;
      start([answer('cake', []), sphinx]);

      expect(isSphinxRevealed()).toBeTrue();
      expect(isFinished()).toBeTrue();
    });

    it('goes on where it was after a reload', fakeAsync(() => {
      start([answer('cake', []), sphinx, answer('soup', [])]);
      after(500);
      fixture.destroy();

      start([answer('cake', []), sphinx, answer('soup', [])]);
      expect(answers()).toEqual(['cake']);
      after(WHOLE_REVEAL_MS);
      fixture.destroy();

      start([answer('cake', []), sphinx, answer('soup', [])]);
      expect(isFinished()).toBeTrue();
    }));

    it('survives a stored progress beyond the end', () => {
      saveRevealProgress('r1', 99);
      start([sphinx]);
      expect(isFinished()).toBeTrue();
      expect(getRevealProgress('r1')).toBe(2);
    });

    it('says so if the Sphinx gave no answer, or nobody did', fakeAsync(() => {
      for (const selections of [[answer('cake', [])], []]) {
        sessionStorage.clear();
        start(selections);
        after(WHOLE_REVEAL_MS);
        expect(texts('.www-kicker')).toEqual([TestBed.inject(LanguageService).t('results.noSphinxAnswer')]);
        expect(isSphinxRevealed()).toBeFalse();
        expect(isFinished()).toBeTrue();
        fixture.destroy();
      }
    }));
  });

  it('sums up the guesses of the Sphinx only with the climax', fakeAsync(() => {
    start([sphinx, answer('cake', [], {sphinxGuess: {playerName: 'Ben', correct: true}}),
      answer('soup', [], {sphinxGuess: {playerName: 'Ann', correct: false}}), answer('tea', [])]);
    expect(page().querySelector('.www-reveal__guesses')).toBeNull();

    after(WHOLE_REVEAL_MS);
    // One right of the two that were guessed; the third was left open.
    expect(texts('.www-reveal__guesses')).toEqual(
      [TestBed.inject(LanguageService).t('results.guessSummary', {name: 'Sven', correct: 1, count: 2})]);
  }));

  describe('laughs', () => {
    beforeEach(() => saveRevealProgress('r1', 99));

    it('are shown to be mine at once and counted once the backend answers', () => {
      const response = new Subject<LaughsDto>();
      gameService.setLaugh.and.returnValue(response);
      start([answer('cake', []), sphinx]);

      laughButton().click();
      fixture.detectChanges();
      expect(gameService.setLaugh).toHaveBeenCalledOnceWith('r1', 'cake', true);
      expect(laughButton().getAttribute('aria-pressed')).toBe('true');

      response.next(laughs(1, 1));
      fixture.detectChanges();
      expect(laughButton().textContent).toContain('1');
    });

    it('send only the final state of quick taps after the running request', () => {
      const first = new Subject<LaughsDto>();
      gameService.setLaugh.and.returnValues(first, of(laughs(2, 0)));
      start([answer('cake', []), sphinx]);

      laughButton().click();
      laughButton().click();
      expect(gameService.setLaugh).toHaveBeenCalledTimes(1);
      first.next(laughs(1, 1));

      expect(gameService.setLaugh.calls.allArgs()).toEqual([['r1', 'cake', true], ['r1', 'cake', false]]);
    });

    it('fall back to what the backend knows if a request fails', () => {
      gameService.setLaugh.and.returnValue(throwError(() => new Error('gone')));
      start([answer('cake', [], {laughedByMe: true}), sphinx], {laughs: laughs(4, 1)});

      laughButton().click();
      fixture.detectChanges();

      expect(laughButton().getAttribute('aria-pressed')).toBe('true');
      expect(laughButton().textContent).toContain('1');
    });

    it('of others arrive live, except outdated ones and those about another round', () => {
      start([answer('cake', []), sphinx], {laughs: laughs(3, 3)});
      expect(wsService.subscribe).toHaveBeenCalledOnceWith(TOPIC, jasmine.any(Function));

      push(laughs(5, 5));
      expect(laughButton().textContent).toContain('5');
      push(laughs(4, 4));
      push(laughs(9, 9, 'r2'));
      expect(laughButton().textContent).toContain('5');
    });

    it('missed while the socket was down are fetched after a reconnect', () => {
      start([answer('cake', []), sphinx]);
      gameService.getResultsForRound.and.returnValue(throwError(() => new Error('offline')));
      connected.next();
      gameService.getResultsForRound.and.returnValue(of({ranking: [], selections: [], laughs: laughs(7, 6)}));
      connected.next();
      fixture.detectChanges();

      expect(gameService.getResultsForRound).toHaveBeenCalledWith('r1', true);
      expect(laughButton().textContent).toContain('6');
    });

    it('are no longer followed once the player continues', () => {
      start([answer('cake', []), sphinx]);
      fixture.destroy();
      connected.next();

      expect(wsService.unsubscribe).toHaveBeenCalledOnceWith(TOPIC);
      expect(gameService.getResultsForRound).not.toHaveBeenCalled();
    });
  });
});
