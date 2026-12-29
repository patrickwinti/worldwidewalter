import { ComponentFixture, TestBed } from '@angular/core/testing';

import { RoundComponent } from './round.component';
import { NO_ERRORS_SCHEMA } from "@angular/core";
import { HttpErrorResponse } from "@angular/common/http";
import { NEVER, of, Subject, throwError } from "rxjs";
import { StateService } from "../../../service/state.service";
import { GameService } from "../../../service/game.service";
import { NotificationService } from "../../../service/notification.service";
import { LoadingService } from "../../../service/loading.service";
import { PropositionDto, PropositionSelectionDto } from "@api";
import { GameState } from "../../../model/game-state";
import { getGameServiceMock, getStateServiceMock } from "../../../testing/mock-services";
import { TranslatePipe } from '../../../i18n/translate.pipe';

describe('RoundComponent', () => {
  let component: RoundComponent;
  let fixture: ComponentFixture<RoundComponent>;
  let stateService: jasmine.SpyObj<StateService>;
  let gameService: jasmine.SpyObj<GameService>;
  let notify: jasmine.Spy;

  beforeEach(async () => {
    stateService = getStateServiceMock();
    stateService.getStateObservable.and.returnValue(NEVER);
    stateService.getPlayerId.and.returnValue('me');
    gameService = getGameServiceMock();
    gameService.getAllPropositions.and.returnValue(NEVER);
    await TestBed.configureTestingModule({
      declarations: [RoundComponent, TranslatePipe],
      providers: [
        {provide: StateService, useValue: stateService},
        {provide: GameService, useValue: gameService},
      ],
      schemas: [NO_ERRORS_SCHEMA]
    })
      .compileComponents();

    fixture = TestBed.createComponent(RoundComponent);
    component = fixture.componentInstance;
    component.round = {id: 'r1', prompt: 'I am Walter', walters: ['Walter'], nextStep: 'PROPOSE'};
    notify = spyOn(TestBed.inject(NotificationService), 'notify');
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  const failToLoadAnswersWith = (status: number) => {
    gameService.getAllPropositions.and.returnValue(throwError(() => new HttpErrorResponse({status})));
    component.ngOnInit();
    component.propositionSelectionDto$.subscribe();
  };

  describe('vibration when the vote opens after a wait', () => {
    let vibrate: jasmine.Spy;
    const answer = (readOnly: boolean): PropositionDto => ({id: 'a', gaps: ['x'], readOnly, own: readOnly, numberOfAuthors: 1});

    beforeEach(() => {
      vibrate = jasmine.createSpy('vibrate');
      Object.defineProperty(navigator, 'vibrate', {configurable: true, value: vibrate});
    });
    afterEach(() => delete (navigator as { vibrate?: unknown }).vibrate);

    const openVoteWith = (...propositions: PropositionDto[]) => {
      const response = new Subject<PropositionSelectionDto>();
      gameService.getAllPropositions.and.returnValue(response);
      component.ngOnInit();
      component.propositionSelectionDto$.subscribe();
      TestBed.inject(LoadingService).setWaitingForPlayers(true);
      response.next({propositions} as PropositionSelectionDto);
    };

    it('tells a player who can vote', () => {
      openVoteWith(answer(true), answer(false));
      expect(vibrate).toHaveBeenCalledTimes(1);
    });

    it('leaves out the sphinx, who only watches', () => {
      component.round = {...component.round, sphinx: {id: 'me', playerName: 'Me'}};
      openVoteWith(answer(true), answer(false));
      expect(vibrate).not.toHaveBeenCalled();
    });

    it('leaves out a player who has nothing to pick from', () => {
      openVoteWith(answer(true));
      expect(vibrate).not.toHaveBeenCalled();
    });
  });

  it('shows the results if the round finished while the player was cut off', () => {
    failToLoadAnswersWith(409);

    expect(stateService.setState).toHaveBeenCalledOnceWith(GameState.SHOW_RESULTS_AND_RANKING);
  });

  it('enters the current round if the game has moved on without the player', () => {
    failToLoadAnswersWith(404);

    expect(stateService.setState).toHaveBeenCalledOnceWith(GameState.REQUEST_NEW_ROUND);
  });

  it('leaves the end of the game to the final screen', async () => {
    failToLoadAnswersWith(410);
    expect(stateService.setState).not.toHaveBeenCalled();

    gameService.submitProposition.and.returnValue(throwError(() => new HttpErrorResponse({status: 410})));
    gameService.submitPropositionSelection.and.returnValue(throwError(() => new HttpErrorResponse({status: 410})));
    await component.sendProposition(['a']);
    await component.submitSelection('p1');
    expect(notify).not.toHaveBeenCalled();
  });

  it('sends an answer once, even if the timer expires while it is on its way', async () => {
    const response = new Subject<void>();
    gameService.submitProposition.and.returnValue(response);

    const first = component.sendProposition(['a']);
    const second = component.sendProposition(['a']);
    response.next();
    await Promise.all([first, second]);

    expect(gameService.submitProposition).toHaveBeenCalledTimes(1);
    expect(stateService.setState).toHaveBeenCalledOnceWith(GameState.SELECT_PROPOSITION);
    expect(notify).not.toHaveBeenCalled();
  });

  it('tells the player when their pick was refused, and moves on', async () => {
    gameService.submitPropositionSelection.and.returnValue(throwError(() => new HttpErrorResponse({status: 409})));

    await component.submitSelection('p1');

    expect(notify).toHaveBeenCalledOnceWith(jasmine.objectContaining({kind: 'selection-not-submitted'}));
    expect(stateService.setState).toHaveBeenCalledOnceWith(GameState.SHOW_RESULTS_AND_RANKING);
  });

  it('accepts a pick after the answer was sent', async () => {
    gameService.submitProposition.and.returnValue(of(undefined));
    gameService.submitPropositionSelection.and.returnValue(of(undefined));

    await component.sendProposition(['a']);
    await component.submitSelection('p1');

    expect(gameService.submitPropositionSelection).toHaveBeenCalledOnceWith('r1', 'p1');
  });

  describe('guesses of the Sphinx', () => {
    const guess = (playerId: string) => [{propositionId: 'p1', playerId}];

    it('are saved one after the other, skipping those already outdated', async () => {
      const first = new Subject<void>();
      gameService.guessAuthors.and.returnValues(first, of(undefined));

      const saving = component.saveGuesses(guess('anna'));
      component.saveGuesses(guess('ben'));
      component.saveGuesses(guess('cleo'));
      expect(gameService.guessAuthors).toHaveBeenCalledOnceWith('r1', guess('anna'));
      first.next();
      await saving;

      expect(gameService.guessAuthors.calls.allArgs()).toEqual([['r1', guess('anna')], ['r1', guess('cleo')]]);
    });

    it('may fail without bothering the Sphinx or blocking the next ones', async () => {
      gameService.guessAuthors.and.returnValues(throwError(() => new HttpErrorResponse({status: 409})), of(undefined));

      await component.saveGuesses(guess('anna'));
      await component.saveGuesses(guess('ben'));

      expect(gameService.guessAuthors).toHaveBeenCalledTimes(2);
      expect(notify).not.toHaveBeenCalled();
      expect(stateService.setState).not.toHaveBeenCalled();
    });
  });
});
