import { ComponentFixture, fakeAsync, TestBed, tick } from '@angular/core/testing';

import { GameContainerComponent } from './game-container.component';
import { NO_ERRORS_SCHEMA } from "@angular/core";
import { getGameServiceMock, getGameStatusServiceMock, getStateServiceMock } from "../../testing/mock-services";
import { StateService } from "../../service/state.service";
import { GameService } from "../../service/game.service";
import { GameStatusService } from "../../service/game-status.service";
import { GameState } from "../../model/game-state";
import { TurnSignalService } from "../../service/turn-signal.service";
import { RoundDto } from "@api";
import { BehaviorSubject, NEVER, of } from "rxjs";

describe('GameContainerComponent', () => {
  let component: GameContainerComponent;
  let fixture: ComponentFixture<GameContainerComponent>;
  let stateService = getStateServiceMock();
  let gameService = getGameServiceMock();
  let gameStatusService = getGameStatusServiceMock();

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      declarations: [GameContainerComponent],
      providers: [
        {provide: StateService, useValue: stateService},
        {provide: GameService, useValue: gameService},
        {provide: GameStatusService, useValue: gameStatusService},
      ],
      schemas: [NO_ERRORS_SCHEMA]
    })
      .compileComponents();

    fixture = TestBed.createComponent(GameContainerComponent);
    component = fixture.componentInstance;
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('follows the game while it is on screen, and shows the final screen once it has ended', () => {
    stateService.getStateObservable.and.returnValue(of(GameState.GAME_ENDED));
    gameService.enterRound.and.returnValue(of(undefined));

    fixture.detectChanges();
    expect(gameStatusService.follow).toHaveBeenCalled();
    expect(fixture.nativeElement.querySelector('www-final-screen')).not.toBeNull();
    expect(fixture.nativeElement.querySelector('www-error')).toBeNull();

    fixture.destroy();
    expect(gameStatusService.stop).toHaveBeenCalled();
  });

  const continueAt: [RoundDto.NextStepEnum, GameState][] = [
    [RoundDto.NextStepEnum.PROPOSE, GameState.ENTER_PROPOSITION],
    [RoundDto.NextStepEnum.SELECT, GameState.SELECT_PROPOSITION],
    [RoundDto.NextStepEnum.RESULTS, GameState.SHOW_RESULTS_AND_RANKING],
  ];
  continueAt.forEach(([nextStep, state]) =>
    it(`takes the player to where they left off: ${nextStep}`, () => {
      const round: RoundDto = {id: 'r1', prompt: 'I am Walter', walters: ['Walter'], nextStep};
      stateService.getStateObservable.and.returnValue(of(GameState.REQUEST_NEW_ROUND));
      gameService.enterRound.and.returnValue(of(undefined));
      gameService.getRound.and.returnValue(of(round));

      component.ngOnInit();
      component.round$.subscribe();

      expect(stateService.setState).toHaveBeenCalledWith(state);
      expect(stateService.setPrompt).toHaveBeenCalledWith('I am Walter');
    }));

  it('stays at the results after a reload, but moves on when the player continues', () => {
    const state = new BehaviorSubject(GameState.REQUEST_NEW_ROUND);
    stateService.getStateObservable.and.returnValue(state);
    stateService.getGameId.and.returnValue('ABCD');
    gameService.enterRound.calls.reset();
    gameService.enterRound.and.returnValue(of(undefined));

    component.ngOnInit();
    expect(gameService.enterRound.calls.mostRecent().args).toEqual(['ABCD', true]);

    state.next(GameState.REQUEST_NEW_ROUND);
    expect(gameService.enterRound.calls.mostRecent().args).toEqual(['ABCD', false]);
  });

  it('enters the next round if it started right while the player came back', fakeAsync(() => {
    const round: RoundDto = {id: 'r2', prompt: 'I am Walter', walters: ['Walter'], nextStep: 'PROPOSE'};
    stateService.getStateObservable.and.returnValue(NEVER);
    stateService.getGameId.and.returnValue('ABCD');
    gameService.enterRound.and.returnValue(of(undefined));
    gameService.getRound.and.returnValues(NEVER, of(round));
    const shown = jasmine.createSpy('shown');

    component.ngOnInit();
    component.round$.subscribe(shown);
    tick(5000);

    expect(gameService.enterRound.calls.mostRecent().args).toEqual(['ABCD']);
    expect(shown).toHaveBeenCalledOnceWith(round);
  }));

  continueAt.forEach(([nextStep]) => {
    const vibrates = nextStep === RoundDto.NextStepEnum.PROPOSE;
    it(`${vibrates ? 'vibrates' : 'does not vibrate'} when the round opens after a wait: ${nextStep}`, () => {
      const vibrate = jasmine.createSpy('vibrate');
      Object.defineProperty(navigator, 'vibrate', {configurable: true, value: vibrate});
      stateService.getStateObservable.and.returnValue(of(GameState.REQUEST_NEW_ROUND));
      gameService.enterRound.and.returnValue(of(undefined));
      gameService.getRound.and.returnValue(of({id: 'r1', prompt: 'I am Walter', walters: ['Walter'], nextStep}));
      TestBed.inject(TurnSignalService).endLobbyWait();

      component.ngOnInit();
      component.round$.subscribe();

      expect(vibrate).toHaveBeenCalledTimes(vibrates ? 1 : 0);
      delete (navigator as { vibrate?: unknown }).vibrate;
    });
  });
});
