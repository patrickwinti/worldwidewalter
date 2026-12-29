import { fakeAsync, TestBed, tick } from '@angular/core/testing';
import { HttpErrorResponse } from "@angular/common/http";
import { of, throwError } from "rxjs";

import { SessionService } from './session.service';
import { GameService } from "./game.service";
import { LanguageService } from "./language.service";
import { StateService } from "./state.service";
import { CookieService } from "./cookie.service";
import { WakeLockService } from "./wake-lock.service";
import { WsService } from "./ws.service";
import { LobbyDto, PlayerCredentialsDto } from "@api";
import { GameState } from "../model/game-state";
import { Language } from "../model/language";

describe('SessionService', () => {
  let service: SessionService;
  let gameService: jasmine.SpyObj<GameService>;
  let stateService: StateService;
  let cookies: Map<string, string>;
  let wsService: jasmine.SpyObj<WsService>;
  let wakeLockService: jasmine.SpyObj<WakeLockService>;

  const lobby = (over: Partial<LobbyDto>): LobbyDto =>
    ({players: [], hostId: 'h', started: false, minimumPlayers: 4, ended: false, language: Language.de, ...over});

  beforeEach(() => {
    cookies = new Map();
    const cookieService = {
      get: (name: string) => cookies.get(name) ?? '',
      set: (name: string, value: string) => cookies.set(name, value),
      delete: (name: string) => cookies.delete(name)
    };
    gameService = jasmine.createSpyObj('GameService', ['rejoinGame', 'getLobby', 'leaveGame']);
    gameService.leaveGame.and.returnValue(of(undefined));
    wsService = jasmine.createSpyObj('WsService', ['connect', 'disconnect']);
    wakeLockService = jasmine.createSpyObj('WakeLockService', ['hold', 'release']);

    TestBed.configureTestingModule({
      providers: [
        {provide: GameService, useValue: gameService},
        {provide: CookieService, useValue: cookieService},
        {provide: WsService, useValue: wsService},
        {provide: WakeLockService, useValue: wakeLockService}
      ]
    });
    service = TestBed.inject(SessionService);
    stateService = TestBed.inject(StateService);
  });

  const player = (id: string): PlayerCredentialsDto => ({id, playerName: 'Anna', token: 'secret-' + id});

  it('start remembers the player and connects the websocket with the secret token', () => {
    service.start('ABCD', player('p1'));

    expect(service.getSavedSession())
      .toEqual({gameId: 'ABCD', playerId: 'p1', playerToken: 'secret-p1', playerName: 'Anna'});
    expect(stateService.getGameId()).toBe('ABCD');
    expect(stateService.getPlayerId()).toBe('p1');
    expect(stateService.getPlayerToken()).toBe('secret-p1');
    expect(wsService.connect).toHaveBeenCalledWith('ABCD', 'secret-p1');
    expect(gameService.leaveGame).not.toHaveBeenCalled();
  });

  it('keeps the screen on from entering a game until leaving it', async () => {
    service.start('ABCD', player('p1'));
    expect(wakeLockService.hold).toHaveBeenCalledTimes(1);
    expect(wakeLockService.release).not.toHaveBeenCalled();

    await service.leave();
    expect(wakeLockService.release).toHaveBeenCalledTimes(1);
  });

  it('does not offer a remembered game without a token, which could not be rejoined', () => {
    cookies.set('gameId', 'ABCD');
    cookies.set('playerId', 'p1');

    expect(service.getSavedSession()).toBeNull();
  });

  it('start leaves a different game remembered before, with that game\'s token', () => {
    service.start('ABCD', player('p1'));
    service.start('WXYZ', player('p2'));

    expect(gameService.leaveGame).toHaveBeenCalledOnceWith('p1', 'ABCD', 'secret-p1');
    expect(service.getSavedSession()?.gameId).toBe('WXYZ');
  });

  it('start does not remove another player of the same game, e.g. a second tab', () => {
    service.start('ABCD', player('p1'));
    service.start('ABCD', player('p2'));

    expect(gameService.leaveGame).not.toHaveBeenCalled();
    expect(service.getSavedSession()?.playerId).toBe('p2');
  });

  it('leave removes the player on the server and forgets everything', fakeAsync(() => {
    service.start('ABCD', player('p1'));
    stateService.setState(GameState.ENTER_PROPOSITION);

    service.leave();
    tick();

    expect(gameService.leaveGame).toHaveBeenCalledOnceWith('p1', 'ABCD', 'secret-p1');
    expect(service.getSavedSession()).toBeNull();
    expect(cookies.has('playerToken')).toBeFalse();
    expect(stateService.getGameId()).toBe('');
    expect(stateService.getPlayerToken()).toBe('');
    expect(wsService.disconnect).toHaveBeenCalled();
    expect(stateService.isInitializing()).toBeTrue();
  }));

  it('leave still forgets the session if the server call fails', fakeAsync(() => {
    service.start('ABCD', player('p1'));
    gameService.leaveGame.and.returnValue(throwError(() => new Error('gone')));

    service.leave();
    tick();

    expect(service.getSavedSession()).toBeNull();
  }));

  it('resume takes over the language of the game and leaving gives it back', async () => {
    cookies.set('language', 'en');
    gameService.rejoinGame.and.returnValue(of(player('p1')));
    gameService.getLobby.and.returnValue(of(lobby({started: true, language: Language.de})));
    const languageService = TestBed.inject(LanguageService);

    await service.resume({gameId: 'ABCD', playerId: 'p1', playerToken: 'secret-p1', playerName: 'Anna'});
    expect(languageService.language()).toBe(Language.de);

    await service.leave();
    expect(languageService.language()).toBe(Language.en);
  });

  it('resume rejoins with the remembered token and reports whether the game has started', async () => {
    gameService.rejoinGame.and.returnValue(of(player('p1')));
    gameService.getLobby.and.returnValue(of(lobby({started: true})));

    const started = await service.resume({gameId: 'ABCD', playerId: 'p1', playerToken: 'secret-p1', playerName: 'Anna'});

    expect(started).toBeTrue();
    expect(gameService.rejoinGame).toHaveBeenCalledOnceWith('ABCD', 'p1', 'secret-p1');
    expect(stateService.getPlayerToken()).toBe('secret-p1');
    expect(wsService.connect).toHaveBeenCalledWith('ABCD', 'secret-p1');
  });

  describe('when resuming fails', () => {
    const saved = {gameId: 'ABCD', playerId: 'p1', playerToken: 'secret-p1', playerName: 'Anna'};

    const failWith = (status: number) => {
      cookies.set('gameId', 'ABCD');
      cookies.set('playerId', 'p1');
      cookies.set('playerToken', 'secret-p1');
      cookies.set('playerName', 'Anna');
      gameService.rejoinGame.and.returnValue(throwError(() => new HttpErrorResponse({status})));
    };

    for (const status of [403, 404]) {
      it(`forgets the session if the seat is gone (${status})`, async () => {
        failWith(status);

        await expectAsync(service.resume(saved)).toBeRejected();

        expect(service.getSavedSession()).toBeNull();
        expect(cookies.size).toBe(0);
      });
    }

    for (const status of [0, 429, 503]) {
      it(`keeps the session if the seat may still be there (${status})`, async () => {
        failWith(status);

        await expectAsync(service.resume(saved)).toBeRejected();

        expect(service.getSavedSession()).toEqual(saved);
      });
    }
  });
});
