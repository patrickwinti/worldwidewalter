import { fakeAsync, TestBed, tick } from '@angular/core/testing';
import { of, throwError } from "rxjs";

import { SessionService } from './session.service';
import { GameService } from "./game.service";
import { LanguageService } from "./language.service";
import { StateService } from "./state.service";
import { CookieService } from "./cookie.service";
import { WsService } from "./ws.service";
import { LobbyDto, PlayerDto } from "@api";
import { GameState } from "../model/game-state";
import { Language } from "../model/language";

describe('SessionService', () => {
  let service: SessionService;
  let gameService: jasmine.SpyObj<GameService>;
  let stateService: StateService;
  let cookies: Map<string, string>;
  let wsService: jasmine.SpyObj<WsService>;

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

    TestBed.configureTestingModule({
      providers: [
        {provide: GameService, useValue: gameService},
        {provide: CookieService, useValue: cookieService},
        {provide: WsService, useValue: wsService}
      ]
    });
    service = TestBed.inject(SessionService);
    stateService = TestBed.inject(StateService);
  });

  const player = (id: string): PlayerDto => ({id, playerName: 'Anna'});

  it('start remembers the player and connects the websocket', () => {
    service.start('ABCD', player('p1'));

    expect(service.getSavedSession()).toEqual({gameId: 'ABCD', playerId: 'p1', playerName: 'Anna'});
    expect(stateService.getGameId()).toBe('ABCD');
    expect(stateService.getPlayerId()).toBe('p1');
    expect(wsService.connect).toHaveBeenCalledWith('ABCD', 'p1');
    expect(gameService.leaveGame).not.toHaveBeenCalled();
  });

  it('start leaves a different game remembered before', () => {
    service.start('ABCD', player('p1'));
    service.start('WXYZ', player('p2'));

    expect(gameService.leaveGame).toHaveBeenCalledOnceWith('p1', 'ABCD');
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

    expect(gameService.leaveGame).toHaveBeenCalledOnceWith('p1', 'ABCD');
    expect(service.getSavedSession()).toBeNull();
    expect(stateService.getGameId()).toBe('');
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

    await service.resume({gameId: 'ABCD', playerId: 'p1', playerName: 'Anna'});
    expect(languageService.language()).toBe(Language.de);

    await service.leave();
    expect(languageService.language()).toBe(Language.en);
  });

  it('resume reports whether the game has started', async () => {
    gameService.rejoinGame.and.returnValue(of(player('p1')));
    gameService.getLobby.and.returnValue(of(lobby({started: true})));

    const started = await service.resume({gameId: 'ABCD', playerId: 'p1', playerName: 'Anna'});

    expect(started).toBeTrue();
    expect(wsService.connect).toHaveBeenCalledWith('ABCD', 'p1');
  });

  it('resume forgets the session if the player is gone', async () => {
    cookies.set('gameId', 'ABCD');
    cookies.set('playerId', 'p1');
    gameService.rejoinGame.and.returnValue(throwError(() => new Error('not found')));

    await expectAsync(service.resume({gameId: 'ABCD', playerId: 'p1', playerName: 'Anna'})).toBeRejected();
    expect(service.getSavedSession()).toBeNull();
  });
});
