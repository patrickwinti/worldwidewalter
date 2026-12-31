import { fakeAsync, TestBed, tick } from '@angular/core/testing';
import { HttpErrorResponse } from "@angular/common/http";
import { of, Subject, throwError } from "rxjs";
import { RoundStatusDto } from "@api";
import { GameStatusService } from './game-status.service';
import { GameService } from "./game.service";
import { NotificationService } from "./notification.service";
import { StateService } from "./state.service";
import { WsService } from "./ws.service";
import { GameState } from "../model/game-state";
import { getGameServiceMock, getWsServiceMock } from "../testing/mock-services";

describe('GameStatusService', () => {
  const RUNNING: RoundStatusDto = { gameStarted: true, gameEnded: false, hostId: 'host', roundNumber: 1 };
  const ENDED: RoundStatusDto = { ...RUNNING, gameEnded: true };
  const LOBBY: RoundStatusDto = { ...RUNNING, gameStarted: false };

  let service: GameStatusService;
  let gameService: jasmine.SpyObj<GameService>;
  let wsService: jasmine.SpyObj<WsService>;
  let state: StateService;
  let connected: Subject<void>;
  let latest: RoundStatusDto | null;

  const push = (status: RoundStatusDto) => wsService.subscribe.calls.mostRecent().args[1](status);

  beforeEach(() => {
    connected = new Subject();
    gameService = getGameServiceMock();
    gameService.getRoundStatus.and.returnValue(of(RUNNING));
    wsService = getWsServiceMock();
    wsService.getConnectedObservable.and.returnValue(connected);
    TestBed.configureTestingModule({
      providers: [{ provide: GameService, useValue: gameService }, { provide: WsService, useValue: wsService }]
    });
    service = TestBed.inject(GameStatusService);
    state = TestBed.inject(StateService);
    state.setGameId('ABCD');
    state.setPlayerId('me');
    state.setState(GameState.ENTER_PROPOSITION);
    service.getStatusObservable().subscribe(status => latest = status);
  });

  it('follows the round topic, starting with a snapshot, until it is stopped', () => {
    service.follow();
    expect(wsService.subscribe.calls.mostRecent().args[0]).toBe('/topic/games/ABCD/round');
    expect(latest).toEqual(RUNNING);

    service.stop();
    expect(wsService.unsubscribe).toHaveBeenCalledOnceWith('/topic/games/ABCD/round');
    expect(latest).toBeNull();
  });

  it('takes the player to the final screen from any state', () => {
    for (const from of [GameState.REQUEST_NEW_ROUND, GameState.ENTER_PROPOSITION, GameState.SELECT_PROPOSITION,
      GameState.SHOW_RESULTS_AND_RANKING]) {
      state.setState(GameState.INITIALIZATION);
      state.setState(from);
      service.follow();
      push(ENDED);
      expect(state.getCurrentState()).toBe(GameState.GAME_ENDED);
    }
  });

  it('catches up on the end after a reconnect', () => {
    service.follow();
    gameService.getRoundStatus.and.returnValue(of(ENDED));
    connected.next();
    expect(state.getCurrentState()).toBe(GameState.GAME_ENDED);
  });

  it('goes back to the lobby after a restart, or into the next match if that has begun', () => {
    service.follow();
    push(ENDED);
    push(LOBBY);
    expect(state.getCurrentState()).toBe(GameState.INITIALIZATION);

    state.setState(GameState.GAME_ENDED);
    push(RUNNING);
    expect(state.getCurrentState()).toBe(GameState.REQUEST_NEW_ROUND);
  });

  it('drops a snapshot that a push has overtaken', () => {
    const snapshot = new Subject<RoundStatusDto>();
    gameService.getRoundStatus.and.returnValue(snapshot);
    service.follow();
    push(ENDED);
    snapshot.next(RUNNING);
    expect(latest).toEqual(ENDED);
  });

  it('drops a snapshot of a game the player has left', () => {
    const snapshot = new Subject<RoundStatusDto>();
    gameService.getRoundStatus.and.returnValue(snapshot);
    service.follow();
    state.setGameId('');
    state.leaveGame();
    snapshot.next(ENDED);
    expect(state.getCurrentState()).toBe(GameState.INITIALIZATION);
    expect(latest).toBeNull();
  });

  it('keeps the status fresh while subscribed, also after a failure', fakeAsync(() => {
    gameService.getRoundStatus.and.returnValue(throwError(() => new Error('offline')));
    const polling = service.keepFresh().subscribe();
    tick(0);
    gameService.getRoundStatus.and.returnValue(of(RUNNING));
    tick(2000);
    expect(latest).toEqual(RUNNING);
    polling.unsubscribe();
    tick(4000);
    expect(gameService.getRoundStatus).toHaveBeenCalledTimes(2);
  }));

  it('recognises the host', () => {
    expect(service.isHost(null)).toBeFalse();
    expect(service.isHost(RUNNING)).toBeFalse();
    expect(service.isHost({ ...RUNNING, hostId: 'me' })).toBeTrue();
  });

  it('sends the actions of the host and fetches their effect', async () => {
    gameService.extendGame.and.returnValue(of(undefined));
    gameService.endGame.and.returnValue(of(undefined));
    gameService.restartGame.and.returnValue(of(undefined));
    await service.extendGame();
    await service.endGame();
    await service.restartGame();
    expect(gameService.extendGame).toHaveBeenCalledOnceWith('ABCD');
    expect(gameService.endGame).toHaveBeenCalledOnceWith('ABCD');
    expect(gameService.restartGame).toHaveBeenCalledOnceWith('ABCD');
    expect(gameService.getRoundStatus).toHaveBeenCalledTimes(3);
  });

  it('reports an action that failed, but not one that the game has overtaken', async () => {
    const notify = spyOn(TestBed.inject(NotificationService), 'notify');
    for (const status of [403, 409, 410]) {
      gameService.extendGame.and.returnValue(throwError(() => new HttpErrorResponse({ status })));
      await service.extendGame();
    }
    expect(notify).not.toHaveBeenCalled();

    gameService.extendGame.and.returnValue(throwError(() => new HttpErrorResponse({ status: 0 })));
    await service.extendGame();
    expect(notify).toHaveBeenCalledTimes(1);
  });
});
