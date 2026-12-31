import { ComponentFixture, TestBed } from '@angular/core/testing';
import { BehaviorSubject, EMPTY, of, Subject } from "rxjs";
import { RoundStatusDto } from "@api";

import { OverlaySpinnerComponent } from './overlay-spinner.component';
import { LoadingService } from "../../service/loading.service";
import { StateService } from "../../service/state.service";
import { GameStatusService } from "../../service/game-status.service";
import { getGameStatusServiceMock, getLoadingServiceMock, getStateServiceMock } from "../../testing/mock-services";
import { LanguageService } from "../../service/language.service";
import { GameState } from "../../model/game-state";
import { TranslatePipe } from '../../i18n/translate.pipe';
import { Language } from "../../model/language";

describe('OverlaySpinnerComponent', () => {
  let component: OverlaySpinnerComponent;
  let fixture: ComponentFixture<OverlaySpinnerComponent>;
  let loadingService: jasmine.SpyObj<LoadingService>;
  let stateService: jasmine.SpyObj<StateService>;
  let gameStatusService: jasmine.SpyObj<GameStatusService>;
  let statuses: Subject<RoundStatusDto | null>;
  let waitingForPlayers: BehaviorSubject<boolean>;

  const status = (overrides: Partial<RoundStatusDto> = {}): RoundStatusDto => ({
    phase: RoundStatusDto.PhaseEnum.PROPOSITIONS,
    expected: 4,
    completed: 2,
    waitingFor: ['Anna', 'Ben'],
    gameEnded: false,
    ...overrides
  });

  /** Makes every fetch of the status publish the given one, like the real service. */
  function serve(served: RoundStatusDto): void {
    gameStatusService.refresh.and.callFake(() => {
      statuses.next(served);
      return of(served);
    });
  }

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

    statuses = new Subject();
    gameStatusService = getGameStatusServiceMock();
    gameStatusService.getStatusObservable.and.returnValue(statuses);
    serve(status());

    await TestBed.configureTestingModule({
      declarations: [OverlaySpinnerComponent, TranslatePipe],
      providers: [
        { provide: LoadingService, useValue: loadingService },
        { provide: StateService, useValue: stateService },
        { provide: GameStatusService, useValue: gameStatusService }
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
    expect(gameStatusService.refresh).not.toHaveBeenCalled();
  });

  it('names the players the round is waiting for', async () => {
    await startWaiting();

    expect(component.displayText).toBe('Waiting for answers from Anna and Ben');
    expect(component.progressText).toBe('2 of 4');
  });

  it('marks a wait for the others, during which the app bar stays usable', async () => {
    const overlay = () => fixture.nativeElement.querySelector('.www-overlay').classList;
    expect(overlay()).not.toContain('www-overlay--waiting');

    await startWaiting();
    fixture.detectChanges();

    expect(overlay()).toContain('www-overlay--waiting');
  });

  it('asks for the status once per wait, not once per 425 retry', async () => {
    await startWaiting();

    // The interceptor re-flags the same wait on every retry.
    waitingForPlayers.next(true);
    waitingForPlayers.next(true);
    await fixture.whenStable();

    expect(gameStatusService.refresh).toHaveBeenCalledTimes(1);
  });

  it('uses the singular wording for a single missing answer', async () => {
    serve(status({ waitingFor: ['Anna'], completed: 3 }));

    await startWaiting();

    expect(component.displayText).toBe('Waiting for an answer from Anna');
    expect(component.progressText).toBe('3 of 4');
  });

  it('says that the Sphinx is in their extra time', async () => {
    serve(status({ waitingFor: ['Anna'], completed: 3, extraTimeRemainingMs: 60_000 }));

    await startWaiting();

    expect(component.displayText).toBe('Extra time for the Sphinx. Waiting for an answer from Anna');
  });

  it('says what is missing in the selection phase', async () => {
    serve(status({
      phase: RoundStatusDto.PhaseEnum.SELECTIONS,
      waitingFor: ['Chris']
    }));

    await startWaiting();

    expect(component.displayText).toBe('Waiting for a pick from Chris');
  });

  it('turns a long list of names into a count', async () => {
    serve(status({
      waitingFor: ['Anna', 'Ben', 'Chris', 'Dora', 'Emil'],
      expected: 6,
      completed: 1
    }));

    await startWaiting();

    expect(component.displayText).toBe('Waiting for answers from Anna, Ben, Chris and 2 more');
  });

  it('asks for more players while the next round lacks them', async () => {
    serve(status({
      phase: RoundStatusDto.PhaseEnum.WAITING_FOR_PLAYERS, waitingFor: [], expected: 2, missingPlayers: 1
    }));

    await startWaiting();

    expect(component.displayText).toBe('1 more player needed for the next round. Game code: ABCD');
    expect(component.progressText).toBe('');
  });

  it('still names who a running round waits for when the next one lacks players', async () => {
    serve(status({ waitingFor: ['Anna'], missingPlayers: 1 }));

    await startWaiting();

    expect(component.displayText).toBe('Waiting for an answer from Anna');
  });

  it('says that the host may add a round while a late player waits after the last one', async () => {
    stateService.getCurrentState.and.returnValue(GameState.REQUEST_NEW_ROUND);
    serve(status({ phase: RoundStatusDto.PhaseEnum.FINISHED, waitingFor: [], extensionRemainingMs: 1000 }));

    await startWaiting();

    expect(component.displayText).toBe('The last round is over. Waiting for the host to add another one');
    expect(component.progressText).toBe('');
  });

  it('tells a late player that they are in the next round, until that one opens', async () => {
    stateService.getCurrentState.and.returnValue(GameState.REQUEST_NEW_ROUND);
    serve(status({ roundNumber: 4 }));

    await startWaiting();
    expect(component.displayText).toBe('This round is already running. You will be in the next one');
    expect(component.progressText).toBe('');

    statuses.next(status({ phase: RoundStatusDto.PhaseEnum.FINISHED, waitingFor: [], roundNumber: 4 }));
    expect(component.displayText).toBe('This round is already running. You will be in the next one');

    statuses.next(status({ phase: RoundStatusDto.PhaseEnum.WAITING_FOR_PLAYERS, roundNumber: 5 }));
    expect(component.displayText).toBe('Waiting for Anna and Ben');
  });

  it('does not call a player late whose round starts while they wait for it', async () => {
    stateService.getCurrentState.and.returnValue(GameState.REQUEST_NEW_ROUND);
    serve(status({ phase: RoundStatusDto.PhaseEnum.WAITING_FOR_PLAYERS, roundNumber: 5 }));

    await startWaiting();
    statuses.next(status({ roundNumber: 5 }));

    expect(component.displayText).toBe('Waiting for answers from Anna and Ben');
  });

  it('falls back to the generic text when no names are known', async () => {
    gameStatusService.refresh.and.returnValue(EMPTY);

    await startWaiting();

    expect(component.displayText).toBe('Waiting for other players');
    expect(component.progressText).toBe('');
  });

  it('updates the text from a pushed round status', async () => {
    await startWaiting();

    statuses.next(status({ phase: RoundStatusDto.PhaseEnum.SELECTIONS, waitingFor: ['Dora'], completed: 3 }));

    expect(component.displayText).toBe('Waiting for a pick from Dora');
    expect(component.progressText).toBe('3 of 4');
  });

  it('forgets the names once the wait is over', async () => {
    await startWaiting();

    waitingForPlayers.next(false);

    expect(component.displayText).toBe('One moment…');
    expect(component.progressText).toBe('');

    // A status arriving late must not put the old names back up.
    statuses.next(status());
    expect(component.displayText).toBe('One moment…');
  });

  it('does not ask for a status before a game is known', async () => {
    stateService.getGameId.and.returnValue('');

    await startWaiting();

    expect(gameStatusService.refresh).not.toHaveBeenCalled();
    expect(component.displayText).toBe('Waiting for other players');
  });
});
