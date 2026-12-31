import { ComponentFixture, TestBed } from '@angular/core/testing';

import { ResultContainerComponent } from './result-container.component';
import { NO_ERRORS_SCHEMA } from "@angular/core";
import { getGameServiceMock, getGameStatusServiceMock } from "../../../testing/mock-services";
import { GameService } from "../../../service/game.service";
import { GameStatusService } from "../../../service/game-status.service";
import { RankingDto, ResultDto, RoundDto, RoundStatusDto } from "@api";
import { BehaviorSubject, EMPTY, of } from 'rxjs';
import { StateService } from '../../../service/state.service';
import { By } from '@angular/platform-browser';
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
      declarations: [ResultContainerComponent, TranslatePipe],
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

    it('tells a player who is still here how far the next round has got', () => {
      const PhaseEnum = RoundStatusDto.PhaseEnum;
      const notice = () => component.nextRoundNotice?.key;
      component.round = {id: 'round', roundNumber: 1} as RoundDto;
      show({roundNumber: 1, phase: PhaseEnum.FINISHED, joinable: false});
      expect(notice()).toBeUndefined();

      show({roundNumber: 2, phase: PhaseEnum.WAITING_FOR_PLAYERS, joinable: true});
      expect(notice()).toBe('results.nextRoundWaiting');
      show({roundNumber: 2, phase: PhaseEnum.PROPOSITIONS, joinable: true});
      expect(notice()).toBe('results.nextRoundStarted');
      expect(fixture.nativeElement.querySelector('.www-dock p').textContent).toContain('2');
      show({roundNumber: 2, phase: PhaseEnum.SELECTIONS, joinable: false});
      expect(notice()).toBe('results.nextRoundMissed');
      expect(button().disabled).toBeFalse();

      show({roundNumber: 2, phase: PhaseEnum.WAITING_FOR_PLAYERS, joinable: true, missingPlayers: 1});
      expect(notice()).toBeUndefined();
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

  it('hands the results to the reveal, which holds back the ranking and the button', () => {
    const result = {ranking: [], selections: []} as ResultDto;
    TestBed.inject(StateService).setPrompt('I love <<walter>>.');
    gameService.getResultsForRound.and.returnValue(of(result));
    component.round = {id: 'round'} as RoundDto;
    fixture.detectChanges();

    const reveal = fixture.debugElement.query(By.css('www-answer-reveal'));
    expect(reveal.properties['result']).toBe(result);
    expect(reveal.properties['prompt']).toBe('I love <<walter>>.');
    expect(reveal.query(By.css('[afterReveal] www-ranking-display'))).not.toBeNull();
    expect(reveal.query(By.css('.www-dock'))).not.toBeNull();
  });
});
