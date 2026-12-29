import { ComponentFixture, fakeAsync, TestBed, tick } from '@angular/core/testing';

import { ResultContainerComponent } from './result-container.component';
import { NO_ERRORS_SCHEMA } from "@angular/core";
import { getGameServiceMock } from "../../../testing/mock-services";
import { GameService } from "../../../service/game.service";
import { RankingDto, ResultDto, RoundDto, SelectionDto } from "@api";
import { of, throwError } from 'rxjs';
import { StateService } from '../../../service/state.service';
import { LanguageService } from '../../../service/language.service';
import { PromptDisplayComponent } from '../prompt-display/prompt-display.component';
import { TranslatePipe } from '../../../i18n/translate.pipe';

describe('ShowRankingComponent', () => {
  let component: ResultContainerComponent;
  let fixture: ComponentFixture<ResultContainerComponent>;
  let gameService = getGameServiceMock();
  gameService.getRoundStatus.and.returnValue(of({missingPlayers: 0}));

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      declarations: [ResultContainerComponent, PromptDisplayComponent, TranslatePipe],
      providers: [{provide: GameService, useValue: gameService}],
      schemas: [NO_ERRORS_SCHEMA]
    })
      .compileComponents();

    fixture = TestBed.createComponent(ResultContainerComponent);
    component = fixture.componentInstance;
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });


  it('should sort ranking', () => {
    // arrange
    var unsorted = [
      {playerName: 'Hanna', points: 12} as RankingDto,
      {playerName: 'Mudi', points: 3} as RankingDto,
      {playerName: 'Herzog', points: 9} as RankingDto,
      {playerName: 'Herzog', points: 1} as RankingDto
    ];

    // act
    var sorted = component.sortRanking(unsorted);

    // assert
    expect(sorted).toEqual([
      {playerName: 'Hanna', points: 12} as RankingDto,
      {playerName: 'Herzog', points: 9} as RankingDto,
      {playerName: 'Mudi', points: 3} as RankingDto,
      {playerName: 'Herzog', points: 1} as RankingDto
    ])
  })

  describe('continuing', () => {
    const button = (): HTMLButtonElement => fixture.nativeElement.querySelector('.www-dock button');

    beforeEach(() => {
      TestBed.inject(StateService).setGameId('ABCD');
      gameService.getResultsForRound.and.returnValue(of({ranking: [], selections: []} as ResultDto));
      component.round = {id: 'round'} as RoundDto;
    });

    it('is blocked until enough players are there', fakeAsync(() => {
      gameService.getRoundStatus.and.returnValue(of({missingPlayers: 1}));
      fixture.detectChanges();
      tick();
      fixture.detectChanges();
      expect(button().disabled).toBeTrue();
      expect(fixture.nativeElement.querySelector('.www-dock p').textContent).toContain('ABCD');

      gameService.getRoundStatus.and.returnValue(of({missingPlayers: 0}));
      tick(2000);
      fixture.detectChanges();
      expect(button().disabled).toBeFalse();
      expect(fixture.nativeElement.querySelector('.www-dock p')).toBeNull();
      fixture.destroy();
    }));

    it('stays possible when the status cannot be loaded', fakeAsync(() => {
      gameService.getRoundStatus.and.returnValue(throwError(() => new Error('offline')));
      fixture.detectChanges();
      tick(2000);
      fixture.detectChanges();
      expect(button().disabled).toBeFalse();
      fixture.destroy();
    }));
  });

  describe('answer of the Sphinx', () => {
    const show = (...selections: SelectionDto[]): HTMLElement => {
      TestBed.inject(StateService).setPrompt('I love <<walter>>.');
      gameService.getResultsForRound.and.returnValue(of({ranking: [], selections} as ResultDto));
      component.round = {id: 'round'} as RoundDto;
      fixture.detectChanges();
      return fixture.nativeElement.querySelector('.www-reveal');
    };
    const selection = (gap: string, sphinxResponse: boolean): SelectionDto =>
      ({gaps: [gap], sphinxResponse, authors: ['Ben'], selectors: []});
    const text = (key: 'results.sphinxAnswer' | 'results.noSphinxAnswer') => TestBed.inject(LanguageService).t(key);

    it('is shown in the prompt', () => {
      const reveal = show(selection('cake', false), selection('pizza', true));

      expect(reveal.querySelector('.www-kicker')!.textContent).toBe(text('results.sphinxAnswer'));
      expect(reveal.querySelector('.www-gap--filled')!.textContent).toBe('pizza');
    });

    it('is reported as missing, with the prompt still shown', () => {
      const reveal = show(selection('cake', false));

      expect(reveal.querySelector('.www-kicker')!.textContent).toBe(text('results.noSphinxAnswer'));
      expect(reveal.querySelector('.www-prompt')!.textContent).toContain('I love');
      expect(reveal.querySelector('.www-gap--filled')).toBeNull();
    });
  });
});
