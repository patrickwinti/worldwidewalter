import { ComponentFixture, TestBed } from '@angular/core/testing';
import { BehaviorSubject, of, throwError } from "rxjs";
import { RoundStatusDto } from "@api";

import { OverlaySpinnerComponent } from './overlay-spinner.component';
import { LoadingService } from "../../service/loading.service";
import { StateService } from "../../service/state.service";
import { GameService } from "../../service/game.service";
import { WsService } from "../../service/ws.service";
import { getGameServiceMock, getLoadingServiceMock, getStateServiceMock, getWsServiceMock } from "../../testing/mock-services";
import { LanguageService } from "../../service/language.service";
import { GameState } from "../../model/game-state";
import { TranslatePipe } from '../../i18n/translate.pipe';
import { Language } from "../../model/language";

describe('OverlaySpinnerComponent', () => {
  let component: OverlaySpinnerComponent;
  let fixture: ComponentFixture<OverlaySpinnerComponent>;
  let loadingService: jasmine.SpyObj<LoadingService>;
  let stateService: jasmine.SpyObj<StateService>;
  let gameService: jasmine.SpyObj<GameService>;
  let wsService: jasmine.SpyObj<WsService>;
  let waitingForPlayers: BehaviorSubject<boolean>;

  const status = (overrides: Partial<RoundStatusDto> = {}): RoundStatusDto => ({
    phase: RoundStatusDto.PhaseEnum.PROPOSITIONS,
    expected: 4,
    completed: 2,
    waitingFor: ['Anna', 'Ben'],
    gameEnded: false,
    ...overrides
  });

  /** Turns the "waiting for players" flag on and lets the status snapshot promise settle. */
  async function startWaiting(): Promise<void> {
    waitingForPlayers.next(true);
    await fixture.whenStable();
  }

  beforeEach(async () => {
    waitingForPlayers = new BehaviorSubject<boolean>(false);
    loadingService = getLoadingServiceMock();
    loadingService.getIsLoadingObservable.and.returnValue(of(true));
    loadingService.getIsWaitingForPlayersObservable.and.returnValue(waitingForPlayers.asObservable());

    stateService = getStateServiceMock();
    stateService.getGameId.and.returnValue('ABCD');
    stateService.getCurrentState.and.returnValue(GameState.ENTER_PROPOSITION);

    gameService = getGameServiceMock();
    gameService.getRoundStatus.and.returnValue(of(status()));

    wsService = getWsServiceMock();

    await TestBed.configureTestingModule({
      declarations: [OverlaySpinnerComponent, TranslatePipe],
      providers: [
        { provide: LoadingService, useValue: loadingService },
        { provide: StateService, useValue: stateService },
        { provide: GameService, useValue: gameService },
        { provide: WsService, useValue: wsService }
      ]
    })
      .compileComponents();

    TestBed.inject(LanguageService).followGame(Language.en);
    fixture = TestBed.createComponent(OverlaySpinnerComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('shows the neutral loading text while no wait for other players is signalled', () => {
    expect(component.displayText).toBe('One moment…');
    expect(component.progressText).toBe('');
    expect(gameService.getRoundStatus).not.toHaveBeenCalled();
  });

  it('names the players the round is waiting for', async () => {
    await startWaiting();

    expect(component.displayText).toBe('Waiting for answers from Anna and Ben');
    expect(component.progressText).toBe('2 of 4');
  });

  it('asks for the status once per wait, not once per 425 retry', async () => {
    await startWaiting();

    // The interceptor re-flags the same wait on every retry.
    waitingForPlayers.next(true);
    waitingForPlayers.next(true);
    await fixture.whenStable();

    expect(gameService.getRoundStatus).toHaveBeenCalledTimes(1);
    expect(wsService.subscribe).toHaveBeenCalledTimes(1);
  });

  it('subscribes again on the next wait, since a reconnect drops all subscriptions', async () => {
    await startWaiting();
    waitingForPlayers.next(false);
    await startWaiting();

    expect(wsService.subscribe).toHaveBeenCalledTimes(2);
    expect(wsService.unsubscribe).not.toHaveBeenCalled();
  });

  it('uses the singular wording for a single missing answer', async () => {
    gameService.getRoundStatus.and.returnValue(of(status({ waitingFor: ['Anna'], completed: 3 })));

    await startWaiting();

    expect(component.displayText).toBe('Waiting for an answer from Anna');
    expect(component.progressText).toBe('3 of 4');
  });

  it('says what is missing in the selection phase', async () => {
    gameService.getRoundStatus.and.returnValue(of(status({
      phase: RoundStatusDto.PhaseEnum.SELECTIONS,
      waitingFor: ['Chris']
    })));

    await startWaiting();

    expect(component.displayText).toBe('Waiting for a pick from Chris');
  });

  it('turns a long list of names into a count', async () => {
    gameService.getRoundStatus.and.returnValue(of(status({
      waitingFor: ['Anna', 'Ben', 'Chris', 'Dora', 'Emil'],
      expected: 6,
      completed: 1
    })));

    await startWaiting();

    expect(component.displayText).toBe('Waiting for answers from Anna, Ben, Chris and 2 more');
  });

  it('asks for more players while the next round lacks them', async () => {
    gameService.getRoundStatus.and.returnValue(of(status({
      phase: RoundStatusDto.PhaseEnum.WAITING_FOR_PLAYERS, waitingFor: [], expected: 2, missingPlayers: 1
    })));

    await startWaiting();

    expect(component.displayText).toBe('1 more player needed for the next round. Game code: ABCD');
    expect(component.progressText).toBe('');
  });

  it('still names who a running round waits for when the next one lacks players', async () => {
    gameService.getRoundStatus.and.returnValue(of(status({ waitingFor: ['Anna'], missingPlayers: 1 })));

    await startWaiting();

    expect(component.displayText).toBe('Waiting for an answer from Anna');
  });

  it('falls back to the generic text when no names are known', async () => {
    gameService.getRoundStatus.and.returnValue(throwError(() => new Error('offline')));

    await startWaiting();

    expect(component.displayText).toBe('Waiting for other players');
    expect(component.progressText).toBe('');
  });

  it('subscribes to the round topic of the current game and drops it on destroy', async () => {
    await startWaiting();

    expect(wsService.subscribe).toHaveBeenCalledWith('/topic/games/ABCD/round', jasmine.any(Function));

    fixture.destroy();

    expect(wsService.unsubscribe).toHaveBeenCalledWith('/topic/games/ABCD/round');
  });

  it('updates the text from a pushed round status', async () => {
    await startWaiting();
    const push = wsService.subscribe.calls.mostRecent().args[1] as (body: RoundStatusDto) => void;

    push(status({ phase: RoundStatusDto.PhaseEnum.SELECTIONS, waitingFor: ['Dora'], completed: 3 }));

    expect(component.displayText).toBe('Waiting for a pick from Dora');
    expect(component.progressText).toBe('3 of 4');
  });

  it('forgets the names once the wait is over', async () => {
    await startWaiting();
    const push = wsService.subscribe.calls.mostRecent().args[1] as (body: RoundStatusDto) => void;

    waitingForPlayers.next(false);

    expect(component.displayText).toBe('One moment…');
    expect(component.progressText).toBe('');

    // A status arriving late must not put the old names back up.
    push(status());
    expect(component.displayText).toBe('One moment…');
  });

  it('does not ask for a status before a game is known', async () => {
    stateService.getGameId.and.returnValue('');

    await startWaiting();

    expect(gameService.getRoundStatus).not.toHaveBeenCalled();
    expect(wsService.subscribe).not.toHaveBeenCalled();
    expect(component.displayText).toBe('Waiting for other players');
  });
});
