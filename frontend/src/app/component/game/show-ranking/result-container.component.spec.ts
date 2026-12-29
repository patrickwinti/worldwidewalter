import { ComponentFixture, TestBed } from '@angular/core/testing';

import { ResultContainerComponent } from './result-container.component';
import { NO_ERRORS_SCHEMA } from "@angular/core";
import { getGameServiceMock, getGameStatusServiceMock } from "../../../testing/mock-services";
import { GameService } from "../../../service/game.service";
import { GameStatusService } from "../../../service/game-status.service";
import { RankingDto, ResultDto, RoundDto, RoundStatusDto, SelectionDto } from "@api";
import { BehaviorSubject, EMPTY, of } from 'rxjs';
import { StateService } from '../../../service/state.service';
import { LanguageService } from '../../../service/language.service';
import { PromptDisplayComponent } from '../prompt-display/prompt-display.component';
import { TranslatePipe } from '../../../i18n/translate.pipe';

describe('ShowRankingComponent', () => {
  let component: ResultContainerComponent;
  let fixture: ComponentFixture<ResultContainerComponent>;
  let gameService = getGameServiceMock();
  let gameStatusService: jasmine.SpyObj<GameStatusService>;
  let status: BehaviorSubject<RoundStatusDto | null>;

  beforeEach(async () => {
    status = new BehaviorSubject<RoundStatusDto | null>(null);
    gameStatusService = getGameStatusServiceMock();
    gameStatusService.getStatusObservable.and.returnValue(status);
    gameStatusService.keepFresh.and.returnValue(EMPTY);
    gameStatusService.isHost.and.returnValue(false);
    await TestBed.configureTestingModule({
      declarations: [ResultContainerComponent, PromptDisplayComponent, TranslatePipe],
      providers: [
        {provide: GameService, useValue: gameService},
        {provide: GameStatusService, useValue: gameStatusService}
      ],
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

    const show = (next: RoundStatusDto | null) => {
      status.next(next);
      fixture.detectChanges();
    };

    it('is blocked until enough players are there', () => {
      show({missingPlayers: 1});
      expect(button().disabled).toBeTrue();
      expect(fixture.nativeElement.querySelector('.www-dock p').textContent).toContain('ABCD');

      show({missingPlayers: 0});
      expect(button().disabled).toBeFalse();
      expect(fixture.nativeElement.querySelector('.www-dock p')).toBeNull();
    });

    it('stays possible while the status is not known', () => {
      show(null);
      expect(button().disabled).toBeFalse();
    });

    it('gives way to the wait for the host after the last round', () => {
      show({missingPlayers: 0, extensionRemainingMs: 60000});
      expect(button()).toBeNull();
      const deadline = component.extensionDeadline;

      show({missingPlayers: 0, extensionRemainingMs: 10});
      expect(component.extensionDeadline).toBe(deadline);

      show({missingPlayers: 0});
      expect(button().disabled).toBeFalse();
    });

    it('lets the host finish or extend the game after the last round', () => {
      gameStatusService.isHost.and.returnValue(true);
      show({extensionRemainingMs: 60000});
      const [finish, extend] = fixture.nativeElement.querySelectorAll('.www-dock button');

      extend.click();
      expect(gameStatusService.extendGame).toHaveBeenCalledTimes(1);
      finish.click();
      expect(gameStatusService.endGame).toHaveBeenCalledTimes(1);
    });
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
