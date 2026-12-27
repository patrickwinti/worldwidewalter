import { ComponentFixture, TestBed } from '@angular/core/testing';

import { ResultContainerComponent } from './result-container.component';
import { NO_ERRORS_SCHEMA } from "@angular/core";
import { getGameServiceMock } from "../../../testing/mock-services";
import { GameService } from "../../../service/game.service";
import { RankingDto, ResultDto, RoundDto, SelectionDto } from "@api";
import { of } from 'rxjs';
import { StateService } from '../../../service/state.service';
import { LanguageService } from '../../../service/language.service';
import { PromptDisplayComponent } from '../prompt-display/prompt-display.component';
import { TranslatePipe } from '../../../i18n/translate.pipe';

describe('ShowRankingComponent', () => {
  let component: ResultContainerComponent;
  let fixture: ComponentFixture<ResultContainerComponent>;
  let gameService = getGameServiceMock();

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
