import { By } from '@angular/platform-browser';
import { ComponentFixture, fakeAsync, TestBed, tick } from '@angular/core/testing';

import { LobbyComponent } from './lobby.component';
import { getGameServiceMock, getStateServiceMock, getWsServiceMock } from "../../../testing/mock-services";
import { HttpErrorResponse } from "@angular/common/http";
import { of, Subject, throwError } from "rxjs";
import { GameService } from "../../../service/game.service";
import { StateService } from "../../../service/state.service";
import { WsService } from "../../../service/ws.service";
import { LobbyDto } from "@api";
import { InitializationState } from "../../../model/initialization-state";
import { LanguageService } from "../../../service/language.service";
import { ShareService } from "../../../service/share.service";
import { TurnSignalService } from "../../../service/turn-signal.service";
import { NotificationService } from "../../../service/notification.service";
import { SessionService } from "../../../service/session.service";
import { TranslatePipe } from '../../../i18n/translate.pipe';
import { QrCodeComponent } from '../../qr-code/qr-code.component';
import { Language } from "../../../model/language";
import { Deck } from "../../../model/deck";
import { FormsModule } from "@angular/forms";
import { CustomPromptsComponent } from "../custom-prompts/custom-prompts.component";

describe('LobbyComponent', () => {
  let component: LobbyComponent;
  let fixture: ComponentFixture<LobbyComponent>;
  let gameService = getGameServiceMock();
  let stateService = getStateServiceMock();
  let wsService = getWsServiceMock();
  let connected: Subject<void>;
  let shareService: jasmine.SpyObj<ShareService>;
  let turnSignalService: jasmine.SpyObj<TurnSignalService>;
  let sessionService: jasmine.SpyObj<SessionService>;

  const lobby = (over: Partial<LobbyDto>): LobbyDto =>
    ({players: [], hostId: 'host-1', started: false, minimumPlayers: 4, ended: false, language: Language.de, ...over});

  /** Delivers a message on the lobby topic. */
  const push = (body: LobbyDto) => wsService.subscribe.calls.mostRecent().args[1](body);

  beforeEach(async () => {
    connected = new Subject<void>();
    shareService = jasmine.createSpyObj('ShareService', ['canShare', 'shareGame']);
    turnSignalService = jasmine.createSpyObj('TurnSignalService', ['endLobbyWait']);
    sessionService = jasmine.createSpyObj('SessionService', ['forget']);
    wsService.getConnectedObservable.and.returnValue(connected);
    gameService.refreshLobby.calls.reset();
    await TestBed.configureTestingModule({
      imports: [FormsModule],
      declarations: [LobbyComponent, CustomPromptsComponent, QrCodeComponent, TranslatePipe],
      providers: [
        {provide: GameService, useValue: gameService},
        {provide: StateService, useValue: stateService},
        {provide: WsService, useValue: wsService},
        {provide: ShareService, useValue: shareService},
        {provide: TurnSignalService, useValue: turnSignalService},
        {provide: SessionService, useValue: sessionService}
      ]
    }).compileComponents();

    fixture = TestBed.createComponent(LobbyComponent);
    component = fixture.componentInstance;
    stateService.getGameId.and.returnValue('WXYZ');
    stateService.getPlayerId.and.returnValue('host-1');
    gameService.getLobby.and.returnValue(of(lobby({})));
    // Asked for every few seconds, so also in tests that let time pass for another reason.
    gameService.refreshLobby.and.returnValue(of(lobby({})));
    gameService.getCustomPrompts.and.returnValue(
      of({prompts: [], maximumPerPlayer: 2, maximumPerGame: 40, maximumGaps: 3}));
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

  it('tells everyone when the deck contains dirty prompts', () => {
    const badge = () => fixture.nativeElement.querySelector('.www-badge');
    fixture.detectChanges();
    expect(badge()).toBeNull();

    for (const [deck, key] of [[Deck.mixed, 'lobby.mixedDeck'], [Deck.dirty, 'lobby.dirtyDeck']] as const) {
      push(lobby({deck}));
      fixture.detectChanges();
      expect(badge().textContent).toBe(TestBed.inject(LanguageService).t(key));
    }

    push(lobby({deck: Deck.standard}));
    fixture.detectChanges();
    expect(badge()).toBeNull();
  });

  it('passes on live how many sentences the players have added', () => {
    fixture.detectChanges();
    const customPrompts = fixture.debugElement.query(By.directive(CustomPromptsComponent)).componentInstance;
    expect(customPrompts.total).toBe(0);

    push(lobby({customPrompts: 3}));
    fixture.detectChanges();

    expect(customPrompts.total).toBe(3);
  });

  it('picks up a start it missed while the WebSocket was down', () => {
    const emit = spyOn(component.initializationStateEmitter, 'emit');
    fixture.detectChanges();
    expect(emit).not.toHaveBeenCalled();
    gameService.refreshLobby.and.returnValue(of(lobby({started: true})));

    connected.next();

    expect(gameService.refreshLobby).toHaveBeenCalledOnceWith('WXYZ');
    expect(emit).toHaveBeenCalledOnceWith(InitializationState.DONE);
  });

  it('catches up on the next reconnect even if snapshots failed before', () => {
    gameService.getLobby.and.returnValue(throwError(() => new Error('offline')));
    fixture.detectChanges();
    gameService.refreshLobby.and.returnValue(throwError(() => new Error('offline')));
    connected.next();
    expect(component.lobby).toBeNull();
    gameService.refreshLobby.and.returnValue(of(lobby({hostId: 'host-2'})));

    connected.next();

    expect(component.lobby?.hostId).toBe('host-2');
  });

  describe('when the game no longer exists', () => {
    const gone = () => throwError(() => new HttpErrorResponse({status: 404}));
    let emit: jasmine.Spy;
    let notify: jasmine.Spy;
    const expectBackAtStart = () => {
      expect(sessionService.forget).toHaveBeenCalledTimes(1);
      expect(notify).toHaveBeenCalledOnceWith(jasmine.objectContaining({kind: 'game-gone'}));
      expect(emit).toHaveBeenCalledOnceWith(InitializationState.WELCOME_PAGE);
    };

    beforeEach(() => {
      emit = spyOn(component.initializationStateEmitter, 'emit');
      notify = spyOn(TestBed.inject(NotificationService), 'notify');
    });

    it('notices by itself, although nothing is broadcast', fakeAsync(() => {
      gameService.refreshLobby.and.returnValue(of(lobby({})));
      fixture.detectChanges();
      tick(10_000);
      expect(gameService.refreshLobby).toHaveBeenCalledTimes(1);
      expect(sessionService.forget).not.toHaveBeenCalled();

      gameService.refreshLobby.and.returnValue(gone());
      tick(10_000);

      expectBackAtStart();
      fixture.destroy();
    }));

    it('notices after a restart of the backend', () => {
      gameService.refreshLobby.and.returnValue(gone());
      fixture.detectChanges();

      connected.next();

      expectBackAtStart();
    });

    it('notices when the host tries to start it', fakeAsync(() => {
      gameService.startGame.and.returnValue(gone());
      fixture.detectChanges();

      component.startGame();
      tick();

      expectBackAtStart();
      fixture.destroy();
    }));

    it('leaves the player alone who has moved on before the answer arrived', fakeAsync(() => {
      const answer = new Subject<void>();
      gameService.startGame.and.returnValue(answer);
      fixture.detectChanges();
      component.startGame();
      fixture.destroy();

      answer.error(new HttpErrorResponse({status: 404}));
      tick();

      expect(sessionService.forget).not.toHaveBeenCalled();
      expect(notify).not.toHaveBeenCalled();
    }));

    it('stays in the lobby after any other error', () => {
      gameService.refreshLobby.and.returnValue(throwError(() => new HttpErrorResponse({status: 500})));
      fixture.detectChanges();

      connected.next();

      expect(sessionService.forget).not.toHaveBeenCalled();
      expect(emit).not.toHaveBeenCalled();
    });
  });

  it('does not let an older snapshot overwrite a pushed update', () => {
    const snapshot = new Subject<LobbyDto>();
    gameService.getLobby.and.returnValue(snapshot);
    fixture.detectChanges();

    push(lobby({hostId: 'new-host'}));
    snapshot.next(lobby({hostId: 'old-host'}));

    expect(component.lobby?.hostId).toBe('new-host');
  });

  it('ignores reconnects and late snapshots once destroyed', () => {
    const emit = spyOn(component.initializationStateEmitter, 'emit');
    const snapshot = new Subject<LobbyDto>();
    gameService.refreshLobby.and.returnValue(snapshot);
    fixture.detectChanges();
    connected.next();

    fixture.destroy();
    snapshot.next(lobby({started: true}));
    connected.next();

    expect(wsService.unsubscribe).toHaveBeenCalledWith('/topic/games/WXYZ/lobby');
    expect(gameService.refreshLobby).toHaveBeenCalledTimes(1);
    expect(connected.observed).toBeFalse();
    expect(emit).not.toHaveBeenCalled();
  });

  it('shows a QR code with the link to this game', () => {
    fixture.detectChanges();
    const qrCode = fixture.debugElement.query(By.directive(QrCodeComponent));

    expect(component.joinUrl).toBe(window.location.origin + '/?gameId=WXYZ');
    const expected = new QrCodeComponent();
    expected.value = component.joinUrl;
    expect(qrCode.componentInstance.path).toBe(expected.path);
  });

  it('enlarges the QR code on a tap and closes it on the next one', () => {
    fixture.detectChanges();
    const dialog: HTMLDialogElement = fixture.nativeElement.querySelector('.www-qr-dialog');
    expect(dialog.open).toBeFalse();

    fixture.nativeElement.querySelector('.www-code-card__qr').click();
    expect(dialog.open).toBeTrue();
    expect(dialog.querySelector('www-qr-code path')!.getAttribute('d'))
      .toBe(fixture.nativeElement.querySelector('.www-code-card__qr path').getAttribute('d'));

    dialog.querySelector('svg')!.dispatchEvent(new MouseEvent('click', {bubbles: true}));
    expect(dialog.open).toBeFalse();
  });

  const shareIcon = (): HTMLButtonElement => fixture.nativeElement.querySelector('.www-code-card__share-icon');

  it('opens the share sheet from the icon next to the code', () => {
    shareService.canShare.and.returnValue(true);
    shareService.shareGame.and.resolveTo(true);
    fixture.detectChanges();

    shareIcon().click();

    expect(shareIcon().title).toBe(TestBed.inject(LanguageService).t('lobby.share'));
    expect(shareService.shareGame).toHaveBeenCalledOnceWith('WXYZ');
  });

  it('copies the link from the same icon where the browser cannot share', () => {
    const copyLink = spyOn(component, 'copyLink');
    shareService.canShare.and.returnValue(false);
    fixture.detectChanges();

    shareIcon().click();

    expect(shareIcon().title).toBe(TestBed.inject(LanguageService).t('common.copyLink'));
    expect(shareService.shareGame).not.toHaveBeenCalled();
    expect(copyLink).toHaveBeenCalledTimes(1);
  });

  it('copies the link if sharing failed, but not if the player closed the share sheet', async () => {
    const copyLink = spyOn(component, 'copyLink');
    shareService.canShare.and.returnValue(true);
    shareService.shareGame.and.resolveTo(true);
    await component.shareLink();
    expect(copyLink).not.toHaveBeenCalled();

    shareService.shareGame.and.resolveTo(false);
    await component.shareLink();
    expect(copyLink).toHaveBeenCalledTimes(1);
  });

  it('ends the wait of a player when the host starts the game', () => {
    stateService.getPlayerId.and.returnValue('someone-else');
    fixture.detectChanges();
    expect(turnSignalService.endLobbyWait).not.toHaveBeenCalled();

    push(lobby({started: true}));

    expect(turnSignalService.endLobbyWait).toHaveBeenCalledTimes(1);
  });

  it('knows no wait for the host, who starts the game themselves', () => {
    fixture.detectChanges();
    push(lobby({started: true}));

    expect(turnSignalService.endLobbyWait).not.toHaveBeenCalled();
  });

  it('knows no wait for a player who joins a running game', () => {
    stateService.getPlayerId.and.returnValue('someone-else');
    gameService.getLobby.and.returnValue(of(lobby({started: true})));
    fixture.detectChanges();

    expect(turnSignalService.endLobbyWait).not.toHaveBeenCalled();
  });

  it('shows the interface in the language of the game', () => {
    component['onLobbyUpdate'](lobby({language: Language.de}));
    expect(TestBed.inject(LanguageService).language()).toBe(Language.de);
    component['onLobbyUpdate'](lobby({language: Language.en}));
    expect(TestBed.inject(LanguageService).language()).toBe(Language.en);
  });

  it('enables start only for the host once the minimum players joined', () => {
    component['onLobbyUpdate'](lobby({players: [{id: 'host-1', playerName: 'A'}]}));
    expect(component.canStart).toBeFalse();

    component['onLobbyUpdate'](lobby({
      players: [{id: 'host-1', playerName: 'A'}, {id: '2', playerName: 'B'},
        {id: '3', playerName: 'C'}, {id: '4', playerName: 'D'}]
    }));
    expect(component.canStart).toBeTrue();
  });

  it('shows a free seat for every player still missing, and tells the host how many', () => {
    const freeSeats = () => fixture.nativeElement.querySelectorAll('.www-player--empty').length;
    const missing = () => TestBed.inject(LanguageService).t('lobby.missingMany', {count: 2});
    fixture.detectChanges();
    push(lobby({minimumPlayers: 3, players: [{id: 'host-1', playerName: 'A'}]}));
    fixture.detectChanges();
    expect(freeSeats()).toBe(2);
    expect(fixture.nativeElement.textContent).toContain(missing());

    push(lobby({
      minimumPlayers: 3,
      players: [{id: 'host-1', playerName: 'A'}, {id: '2', playerName: 'B'}, {id: '3', playerName: 'C'}]
    }));
    fixture.detectChanges();
    expect(freeSeats()).toBe(0);
    expect(fixture.nativeElement.textContent).not.toContain(missing());
  });

  describe('when starting fails', () => {
    let notify: jasmine.Spy;
    let answer: Subject<void>;
    const start = () => fixture.nativeElement.querySelector('.www-dock .www-btn--primary').click();

    beforeEach(() => {
      notify = spyOn(TestBed.inject(NotificationService), 'notify');
      answer = new Subject();
      gameService.startGame.and.returnValue(answer);
      gameService.getLobby.and.returnValue(of(lobby({minimumPlayers: 1, players: [{id: 'host-1', playerName: 'A'}]})));
      fixture.detectChanges();
    });

    it('tells the host, who can try again', fakeAsync(() => {
      start();
      answer.error(new Error('offline'));
      tick();

      expect(notify).toHaveBeenCalledOnceWith(jasmine.objectContaining({kind: 'host-action-failed'}));
      expect(component.canStart).toBeTrue();
    }));

    it('stays quiet if the game has started and only the answer got lost', fakeAsync(() => {
      start();
      push(lobby({started: true}));
      answer.error(new Error('offline'));
      tick();

      expect(notify).not.toHaveBeenCalled();
    }));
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
