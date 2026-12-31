import { ComponentFixture, TestBed } from '@angular/core/testing';

import { RoundComponent } from './round.component';
import { NO_ERRORS_SCHEMA } from "@angular/core";
import { HttpErrorResponse } from "@angular/common/http";
import { BehaviorSubject, NEVER, of, Subject, throwError } from "rxjs";
import { StateService } from "../../../service/state.service";
import { GameService } from "../../../service/game.service";
import { NotificationService } from "../../../service/notification.service";
import { LoadingService } from "../../../service/loading.service";
import { PropositionDto, PropositionSelectionDto, RoundStatusDto } from "@api";
import { GameStatusService } from "../../../service/game-status.service";
import { GameState } from "../../../model/game-state";
import { getGameServiceMock, getGameStatusServiceMock, getStateServiceMock } from "../../../testing/mock-services";
import { TranslatePipe } from '../../../i18n/translate.pipe';

describe('RoundComponent', () => {
  let component: RoundComponent;
  let fixture: ComponentFixture<RoundComponent>;
  let stateService: jasmine.SpyObj<StateService>;
  let gameService: jasmine.SpyObj<GameService>;
  let notify: jasmine.Spy;
  let status: BehaviorSubject<RoundStatusDto | null>;

  beforeEach(async () => {
    stateService = getStateServiceMock();
    stateService.getStateObservable.and.returnValue(NEVER);
    stateService.getPlayerId.and.returnValue('me');
    gameService = getGameServiceMock();
    gameService.getAllPropositions.and.returnValue(NEVER);
    status = new BehaviorSubject<RoundStatusDto | null>(null);
    const gameStatusService = getGameStatusServiceMock();
    gameStatusService.getStatusObservable.and.returnValue(status);
    gameStatusService.keepFresh.and.returnValue(NEVER);
    await TestBed.configureTestingModule({
      declarations: [RoundComponent, TranslatePipe],
      providers: [
        {provide: StateService, useValue: stateService},
        {provide: GameService, useValue: gameService},
        {provide: GameStatusService, useValue: gameStatusService},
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

  describe('extra time of the Sphinx', () => {
    const PROPOSITIONS = RoundStatusDto.PhaseEnum.PROPOSITIONS;
    let state: BehaviorSubject<GameState>;

    beforeEach(() => {
      state = new BehaviorSubject<GameState>(GameState.ENTER_PROPOSITION);
      stateService.getStateObservable.and.returnValue(state);
      gameService.getResultsForRound.and.returnValue(NEVER);
      component.round = {...component.round, roundNumber: 2, sphinx: {id: 'me', playerName: 'Me'}};
      component.ngOnInit();
    });

    it('is waited for when the time runs out without an answer', async () => {
      await component.sendProposition(['']);
      expect(stateService.setState).not.toHaveBeenCalled();

      status.next({roundNumber: 2, phase: PROPOSITIONS, extraTimeRemainingMs: 60_000});
      const deadline = component.extraTimeDeadline;
      expect(deadline).toBeGreaterThan(Date.now() + 50_000);
      status.next({roundNumber: 2, phase: PROPOSITIONS, extraTimeRemainingMs: 1_000});
      expect(component.extraTimeDeadline).toBe(deadline);

      await component.sendProposition(['']);
      expect(stateService.setState).toHaveBeenCalledOnceWith(GameState.SELECT_PROPOSITION);
      expect(gameService.submitProposition).not.toHaveBeenCalled();
    });

    it('is not started by the status of another round', () => {
      status.next({roundNumber: 1, phase: RoundStatusDto.PhaseEnum.FINISHED});
      status.next({roundNumber: 2, phase: PROPOSITIONS});
      expect(component.extraTimeDeadline).toBeUndefined();
      expect(stateService.setState).not.toHaveBeenCalled();
    });

    it('moves the Sphinx on when the round ended without them', () => {
      status.next({roundNumber: 2, phase: RoundStatusDto.PhaseEnum.FINISHED});
      expect(stateService.setState).toHaveBeenCalledOnceWith(GameState.SELECT_PROPOSITION);
    });

    it('is no longer followed once the Sphinx has answered', () => {
      state.next(GameState.SELECT_PROPOSITION);
      status.next({roundNumber: 3, phase: PROPOSITIONS});
      expect(stateService.setState).not.toHaveBeenCalled();
    });
  });

  describe('sending the answer of the Sphinx fails', () => {
    beforeEach(() => component.round = {...component.round, sphinx: {id: 'me', playerName: 'Me'}});

    const failWith = (httpStatus: number) => gameService.submitProposition.and.returnValue(
      throwError(() => new HttpErrorResponse({status: httpStatus})));

    it('lets them try again, as there is no vote without it', async () => {
      failWith(500);
      await component.sendProposition(['a']);
      expect(notify).toHaveBeenCalledOnceWith(jasmine.objectContaining({kind: 'proposition-not-submitted'}));
      expect(stateService.setState).not.toHaveBeenCalled();

      gameService.submitProposition.and.returnValue(of(undefined));
      await component.sendProposition(['a']);
      expect(stateService.setState).toHaveBeenCalledOnceWith(GameState.SELECT_PROPOSITION);
    });

    [403, 404, 409].forEach(httpStatus =>
      it(`moves them on if another attempt would be refused as well: ${httpStatus}`, async () => {
        failWith(httpStatus);
        await component.sendProposition(['a']);
        expect(stateService.setState).toHaveBeenCalledOnceWith(GameState.SELECT_PROPOSITION);
      }));
  });

  it('does not hold up the others if their answer could not be sent', async () => {
    gameService.submitProposition.and.returnValue(throwError(() => new HttpErrorResponse({status: 500})));
    await component.sendProposition(['a']);
    expect(stateService.setState).toHaveBeenCalledOnceWith(GameState.SELECT_PROPOSITION);
  });

  describe('a player who is still writing', () => {
    const PhaseEnum = RoundStatusDto.PhaseEnum;

    beforeEach(() => {
      stateService.getStateObservable.and.returnValue(new BehaviorSubject<GameState>(GameState.ENTER_PROPOSITION));
      component.round = {...component.round, roundNumber: 2, sphinx: {id: '', playerName: 'Anna'}};
      component.ngOnInit();
    });

    [PhaseEnum.SELECTIONS, PhaseEnum.FINISHED].forEach(phase =>
      it(`is moved on when their answer is no longer accepted: ${phase}`, () => {
        status.next({roundNumber: 2, phase});
        expect(stateService.setState).toHaveBeenCalledOnceWith(GameState.SELECT_PROPOSITION);
      }));

    it('is left alone as long as they can answer, without the notice meant for the Sphinx', () => {
      status.next({roundNumber: 1, phase: PhaseEnum.FINISHED});
      status.next({roundNumber: 2, phase: PhaseEnum.PROPOSITIONS, extraTimeRemainingMs: 60_000});
      expect(stateService.setState).not.toHaveBeenCalled();
      expect(component.extraTimeDeadline).toBeUndefined();
    });

    it('is not moved on twice while their answer is on its way', async () => {
      const response = new Subject<void>();
      gameService.submitProposition.and.returnValue(response);
      const sending = component.sendProposition(['a']);
      status.next({roundNumber: 2, phase: PhaseEnum.SELECTIONS});
      expect(stateService.setState).not.toHaveBeenCalled();
      response.next();
      await sending;
      expect(stateService.setState).toHaveBeenCalledOnceWith(GameState.SELECT_PROPOSITION);
    });
  });

  it('moves the others on when their time is up, with or without an answer', async () => {
    await component.sendProposition(['']);
    expect(stateService.setState).toHaveBeenCalledOnceWith(GameState.SELECT_PROPOSITION);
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
