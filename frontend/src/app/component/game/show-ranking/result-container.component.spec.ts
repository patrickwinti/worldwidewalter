import { ComponentFixture, fakeAsync, TestBed, tick } from '@angular/core/testing';

import { ResultContainerComponent } from './result-container.component';
import { NO_ERRORS_SCHEMA } from "@angular/core";
import { getGameServiceMock } from "../../../testing/mock-services";
import { GameService } from "../../../service/game.service";
import { RankingDto, ResultDto, RoundDto } from "@api";
import { of, throwError } from 'rxjs';
import { StateService } from '../../../service/state.service';
import { By } from '@angular/platform-browser';
import { TranslatePipe } from '../../../i18n/translate.pipe';

describe('ShowRankingComponent', () => {
  let component: ResultContainerComponent;
  let fixture: ComponentFixture<ResultContainerComponent>;
  let gameService = getGameServiceMock();
  gameService.getRoundStatus.and.returnValue(of({missingPlayers: 0}));

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      declarations: [ResultContainerComponent, TranslatePipe],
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
