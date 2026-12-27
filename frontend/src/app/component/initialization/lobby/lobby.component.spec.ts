import { By } from '@angular/platform-browser';
import { ComponentFixture, fakeAsync, TestBed, tick } from '@angular/core/testing';

import { LobbyComponent } from './lobby.component';
import { getGameServiceMock, getStateServiceMock } from "../../../testing/mock-services";
import { of } from "rxjs";
import { GameService } from "../../../service/game.service";
import { StateService } from "../../../service/state.service";
import { WsService } from "../../../service/ws.service";
import { LobbyDto } from "@api";
import { InitializationState } from "../../../model/initialization-state";
import { LanguageService } from "../../../service/language.service";
import { SessionService } from "../../../service/session.service";
import { TranslatePipe } from '../../../i18n/translate.pipe';
import { QrCodeComponent } from '../../qr-code/qr-code.component';
import { Language } from "../../../model/language";

describe('LobbyComponent', () => {
  let component: LobbyComponent;
  let fixture: ComponentFixture<LobbyComponent>;
  let gameService = getGameServiceMock();
  let stateService = getStateServiceMock();
  let wsService = jasmine.createSpyObj('WsService', ['subscribe', 'unsubscribe', 'connect', 'disconnect']);
  let sessionService = jasmine.createSpyObj('SessionService', ['leave']);

  const lobby = (over: Partial<LobbyDto>): LobbyDto =>
    ({players: [], hostId: 'host-1', started: false, minimumPlayers: 4, ended: false, language: Language.de, ...over});

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      declarations: [LobbyComponent, QrCodeComponent, TranslatePipe],
      providers: [
        {provide: GameService, useValue: gameService},
        {provide: StateService, useValue: stateService},
        {provide: WsService, useValue: wsService},
        {provide: SessionService, useValue: sessionService}
      ]
    }).compileComponents();

    fixture = TestBed.createComponent(LobbyComponent);
    component = fixture.componentInstance;
    stateService.getGameId.and.returnValue('WXYZ');
    stateService.getPlayerId.and.returnValue('host-1');
    gameService.getLobby.and.returnValue(of(lobby({})));
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('subscribes to the lobby topic and loads the initial snapshot', fakeAsync(() => {
    fixture.detectChanges();
    tick();
    expect(wsService.subscribe).toHaveBeenCalledWith('/topic/games/WXYZ/lobby', jasmine.any(Function));
    expect(gameService.getLobby).toHaveBeenCalledWith('WXYZ');
    expect(component.isHost).toBeTrue();
  }));

  it('shows a QR code with the link to this game', () => {
    fixture.detectChanges();
    const qrCode = fixture.debugElement.query(By.directive(QrCodeComponent));

    expect(component.joinUrl).toBe(window.location.origin + '/?gameId=WXYZ');
    const expected = new QrCodeComponent();
    expected.value = component.joinUrl;
    expect(qrCode.componentInstance.path).toBe(expected.path);
  });

  it('shows the interface in the language of the game', () => {
    component['onLobbyUpdate'](lobby({language: Language.de}));
    expect(TestBed.inject(LanguageService).language()).toBe(Language.de);
    component['onLobbyUpdate'](lobby({language: Language.en}));
    expect(TestBed.inject(LanguageService).language()).toBe(Language.en);
  });

  it('leaves the game and returns to the welcome page', fakeAsync(() => {
    const emitted: InitializationState[] = [];
    component.initializationStateEmitter.subscribe(state => emitted.push(state));
    sessionService.leave.and.resolveTo();

    component.leaveGame();
    tick();

    expect(sessionService.leave).toHaveBeenCalled();
    expect(emitted).toEqual([InitializationState.WELCOME_PAGE]);
  }));

  it('enables start only for the host once the minimum players joined', () => {
    component['onLobbyUpdate'](lobby({players: [{id: 'host-1', playerName: 'A'}]}));
    expect(component.canStart).toBeFalse();

    component['onLobbyUpdate'](lobby({
      players: [{id: 'host-1', playerName: 'A'}, {id: '2', playerName: 'B'},
        {id: '3', playerName: 'C'}, {id: '4', playerName: 'D'}]
    }));
    expect(component.canStart).toBeTrue();
  });

  it('does not offer start to a non-host', () => {
    stateService.getPlayerId.and.returnValue('someone-else');
    component['onLobbyUpdate'](lobby({
      players: [{id: 'host-1', playerName: 'A'}, {id: '2', playerName: 'B'},
        {id: '3', playerName: 'C'}, {id: '4', playerName: 'D'}]
    }));
    expect(component.isHost).toBeFalse();
    expect(component.canStart).toBeFalse();
  });

  it('transitions to DONE when the lobby reports the game as started', () => {
    spyOn(component.initializationStateEmitter, 'emit');
    component['onLobbyUpdate'](lobby({started: true}));
    expect(component.initializationStateEmitter.emit).toHaveBeenCalledWith(InitializationState.DONE);
  });
});
