import { ComponentFixture, fakeAsync, TestBed, tick } from '@angular/core/testing';

import { WelcomeComponent } from './welcome.component';
import { getGameServiceMock, getStateServiceMock } from "../../../testing/mock-services"
import { of, throwError } from "rxjs";
import { HttpErrorResponse, HttpStatusCode } from "@angular/common/http";
import { GameService } from "../../../service/game.service";
import { GameCreatedDto, LobbyDto } from "@api";
import { StateService } from "../../../service/state.service";
import { LanguageService } from "../../../service/language.service";
import { SessionService } from "../../../service/session.service";
import { InitializationState } from "../../../model/initialization-state";
import { LanguageSwitchComponent } from '../../language-switch/language-switch.component';
import { TranslatePipe } from '../../../i18n/translate.pipe';
import { Language } from "../../../model/language";

describe('TestComponent', () => {
  let component: WelcomeComponent;
  let fixture: ComponentFixture<WelcomeComponent>;
  let gameService = getGameServiceMock();
  let stateService = getStateServiceMock();
  let sessionService: jasmine.SpyObj<SessionService>;

  beforeEach(async () => {
    sessionService = jasmine.createSpyObj('SessionService', ['getSavedSession', 'start', 'resume', 'leave', 'forget']);
    sessionService.getSavedSession.and.returnValue(null);
    await TestBed.configureTestingModule({
      declarations: [WelcomeComponent, TranslatePipe, LanguageSwitchComponent],
      providers: [
        {provide: GameService, useValue: gameService},
        {provide: StateService, useValue: stateService},
        {provide: SessionService, useValue: sessionService}
      ]
    })
      .compileComponents();

    fixture = TestBed.createComponent(WelcomeComponent);
    component = fixture.componentInstance;
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('createGame should call gameService and start the session as host', fakeAsync(() => {
    // arrange
    gameService.requestNewGame.and.returnValue(of({
      gameId: 'gameId',
      host: {id: 'hostId', playerName: 'Host', token: 'host-secret'}
    } as GameCreatedDto));
    component.playerName = 'Host';
    TestBed.inject(LanguageService).followGame(Language.de);

    // act
    component.requestNewGame();
    tick();

    // assert
    expect(gameService.requestNewGame).toHaveBeenCalledWith('Host', Language.de);
    expect(sessionService.start).toHaveBeenCalledOnceWith('gameId', {id: 'hostId', playerName: 'Host', token: 'host-secret'});
  }))

  describe('when creating the game fails', () => {
    const failWith = (status: number) => {
      gameService.requestNewGame.and.returnValue(throwError(() => new HttpErrorResponse({status})));
      component.playerName = 'Host';
    };

    it('asks to wait when this network created too many games (429)', fakeAsync(() => {
      failWith(HttpStatusCode.TooManyRequests);
      component.requestNewGame();
      tick();

      expect(component.createErrorKey).toBe('common.tooManyRequests');
      expect(sessionService.start).not.toHaveBeenCalled();
    }));

    it('says the server is full (503)', fakeAsync(() => {
      failWith(HttpStatusCode.ServiceUnavailable);
      component.requestNewGame();
      tick();

      expect(component.createErrorKey).toBe('common.serverFull');
    }));

    it('shows the generic message for other errors', fakeAsync(() => {
      failWith(HttpStatusCode.InternalServerError);
      component.requestNewGame();
      tick();

      expect(component.createErrorKey).toBe('welcome.createError');
    }));
  });

  describe('saved session', () => {
    const saved = {gameId: 'ABCD', playerId: 'p1', playerToken: 'secret-1', playerName: 'Anna'};
    const lobby = (over: Partial<LobbyDto>): LobbyDto =>
      ({players: [], hostId: 'h', started: false, minimumPlayers: 4, ended: false, language: Language.de, ...over});

    beforeEach(() => sessionService.getSavedSession.and.returnValue(saved));

    it('offers to resume a game that still exists', fakeAsync(() => {
      gameService.getLobby.and.returnValue(of(lobby({})));
      component.ngOnInit();
      tick();
      expect(component.savedSession).toEqual(saved);
      expect(component.playerName).toBe('Anna');
    }));

    it('forgets a game that has ended', fakeAsync(() => {
      gameService.getLobby.and.returnValue(of(lobby({ended: true})));
      component.ngOnInit();
      tick();
      expect(component.savedSession).toBeNull();
      expect(sessionService.forget).toHaveBeenCalled();
    }));

    it('forgets a game that no longer exists', fakeAsync(() => {
      gameService.getLobby.and.returnValue(throwError(() => new HttpErrorResponse({status: 404})));
      component.ngOnInit();
      tick();
      expect(component.savedSession).toBeNull();
      expect(sessionService.forget).toHaveBeenCalled();
    }));

    it('resumes into the lobby or the running game', fakeAsync(() => {
      const emitted: InitializationState[] = [];
      component.initializationStateEmitter.subscribe(state => emitted.push(state));
      component.savedSession = saved;

      sessionService.resume.and.resolveTo(false);
      component.resumeGame();
      tick();
      sessionService.resume.and.resolveTo(true);
      component.resumeGame();
      tick();

      expect(emitted).toEqual([InitializationState.LOBBY, InitializationState.DONE]);
    }));

    it('shows an error if resuming fails', fakeAsync(() => {
      component.savedSession = saved;
      sessionService.resume.and.rejectWith(new Error('gone'));
      component.resumeGame();
      tick();
      expect(component.savedSession).toBeNull();
      expect(component.resumeError).toBeTrue();
    }));

    it('leaves the saved game', fakeAsync(() => {
      component.savedSession = saved;
      sessionService.leave.and.resolveTo();
      component.leaveSavedGame();
      tick();
      expect(sessionService.leave).toHaveBeenCalled();
      expect(component.savedSession).toBeNull();
    }));
  });
});
