import { ComponentFixture, fakeAsync, TestBed, tick } from '@angular/core/testing';

import { WelcomeComponent } from './welcome.component';
import { getGameServiceMock, getStateServiceMock } from "../../../testing/mock-services"
import { of, throwError } from "rxjs";
import { CommonModule } from "@angular/common";
import { HttpErrorResponse, HttpStatusCode } from "@angular/common/http";
import { FormsModule } from "@angular/forms";
import { GameService } from "../../../service/game.service";
import { GameCreatedDto, LobbyDto } from "@api";
import { StateService } from "../../../service/state.service";
import { LanguageService } from "../../../service/language.service";
import { SessionService } from "../../../service/session.service";
import { InitializationState } from "../../../model/initialization-state";
import { LanguageSwitchComponent } from '../../language-switch/language-switch.component';
import { TranslatePipe } from '../../../i18n/translate.pipe';
import { Language } from "../../../model/language";
import { Deck } from "../../../model/deck";
import { TranslationKey } from "../../../i18n/en";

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
      imports: [CommonModule, FormsModule],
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
    expect(gameService.requestNewGame).toHaveBeenCalledWith('Host', Language.de, Deck.standard, 10);
    expect(sessionService.start).toHaveBeenCalledOnceWith('gameId', {id: 'hostId', playerName: 'Host', token: 'host-secret'});
  }))

  for (const [index, deck, hint] of [[0, Deck.standard, 'welcome.deckStandardHint'], [1, Deck.mixed, 'welcome.deckMixedHint'],
    [2, Deck.dirty, 'welcome.deckDirtyHint']] as [number, Deck, TranslationKey][]) {
    it(`creates the game with the ${deck} deck once picked and says what that means`, fakeAsync(() => {
      gameService.requestNewGame.and.returnValue(of({
        gameId: 'gameId',
        host: {id: 'hostId', playerName: 'Host', token: 'host-secret'}
      } as GameCreatedDto));
      component.playerName = 'Host';
      TestBed.inject(LanguageService).followGame(Language.de);
      fixture.detectChanges();
      tick();
      const options: HTMLButtonElement[] =
        Array.from(fixture.nativeElement.querySelectorAll('.www-segmented__option:not([lang])'));
      expect(options.map(option => option.getAttribute('aria-pressed'))).toEqual(['true', 'false', 'false']);

      options[index].click();
      fixture.detectChanges();
      expect(options[index].getAttribute('aria-pressed')).toBe('true');
      expect(fixture.nativeElement.querySelector('[role=status]').textContent)
        .toBe(TestBed.inject(LanguageService).t(hint));
      component.requestNewGame();
      tick();

      expect(gameService.requestNewGame).toHaveBeenCalledWith('Host', Language.de, deck, 10);
    }));
  }

  it('hints at the home screen unless there is a game to resume', fakeAsync(() => {
    const hint = () => fixture.nativeElement.querySelector('.www-install-hint');
    component.savedSession = {gameId: 'ABCD', playerId: 'p1', playerToken: 'secret-1', playerName: 'Anna'};
    fixture.detectChanges();
    expect(hint()).toBeNull();

    sessionService.leave.and.resolveTo();
    component.leaveSavedGame();
    tick();
    fixture.detectChanges();
    expect(hint().textContent).toBe(TestBed.inject(LanguageService).t('welcome.installHint'));
  }));

  it('creates the game with the chosen number of rounds, within bounds', fakeAsync(() => {
    gameService.requestNewGame.and.returnValue(of({gameId: 'gameId', host: {id: 'h', playerName: 'Host', token: 't'}}));
    component.playerName = 'Host';
    fixture.detectChanges();
    const [fewer, more]: HTMLButtonElement[] = Array.from(fixture.nativeElement.querySelectorAll('.www-stepper__button'));
    fewer.click();
    fewer.click();
    more.click();
    component.requestNewGame();
    tick();
    expect(gameService.requestNewGame.calls.mostRecent().args[3]).toBe(9);

    component.changeRounds(-100);
    expect(component.numberOfRounds).toBe(1);
    component.changeRounds(100);
    expect(component.numberOfRounds).toBe(50);
  }));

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

    it('shortens a remembered name from before names were limited', fakeAsync(() => {
      sessionService.getSavedSession.and.returnValue({...saved, playerName: 'A'.repeat(42)});
      gameService.getLobby.and.returnValue(of(lobby({})));
      component.ngOnInit();
      tick();
      expect(component.playerName).toBe('A'.repeat(20));
      expect(component.canCreateGame).toBeTrue();
    }));

    it('offers to return to a game that has ended, for its final ranking', fakeAsync(() => {
      gameService.getLobby.and.returnValue(of(lobby({ended: true})));
      component.ngOnInit();
      tick();
      expect(component.savedSession).toEqual(saved);
      expect(sessionService.forget).not.toHaveBeenCalled();
    }));

    it('forgets a game that no longer exists', fakeAsync(() => {
      gameService.getLobby.and.returnValue(throwError(() => new HttpErrorResponse({status: 404})));
      component.ngOnInit();
      tick();
      expect(component.savedSession).toBeNull();
      expect(sessionService.forget).toHaveBeenCalled();
    }));

    for (const status of [0, 503]) {
      it(`still offers the game if checking it fails (${status})`, fakeAsync(() => {
        gameService.getLobby.and.returnValue(throwError(() => new HttpErrorResponse({status})));
        component.ngOnInit();
        tick();
        expect(component.savedSession).toEqual(saved);
        expect(sessionService.forget).not.toHaveBeenCalled();
      }));
    }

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

    const errorText = () => {
      fixture.detectChanges();
      return fixture.nativeElement.querySelector('.www-error-text')?.textContent;
    };
    const resumeCard = () => fixture.nativeElement.querySelector('.www-resume-card');

    for (const status of [403, 404]) {
      it(`says the game is no longer available if the seat is gone (${status})`, fakeAsync(() => {
        gameService.getLobby.and.returnValue(of(lobby({})));
        fixture.detectChanges();
        tick();
        sessionService.resume.and.rejectWith(new HttpErrorResponse({status}));

        component.resumeGame();
        tick();

        expect(errorText()).toBe(TestBed.inject(LanguageService).t('welcome.resumeError'));
        expect(resumeCard()).toBeNull();
      }));
    }

    for (const status of [0, 503]) {
      it(`keeps offering the game and says to try again on a temporary failure (${status})`, fakeAsync(() => {
        gameService.getLobby.and.returnValue(of(lobby({})));
        fixture.detectChanges();
        tick();
        sessionService.resume.and.rejectWith(new HttpErrorResponse({status}));

        component.resumeGame();
        tick();

        expect(errorText()).toBe(TestBed.inject(LanguageService).t('welcome.resumeRetry'));
        expect(resumeCard()).not.toBeNull();
      }));
    }

    it('clears the old error message on another try', fakeAsync(() => {
      component.savedSession = saved;
      component.resumeErrorKey = 'welcome.resumeRetry';
      sessionService.resume.and.resolveTo(true);

      component.resumeGame();

      expect(component.resumeErrorKey).toBeNull();
      tick();
      expect(component.resumeErrorKey).toBeNull();
    }));

    it('clears the error message when the player leaves the game instead', fakeAsync(() => {
      component.savedSession = saved;
      component.resumeErrorKey = 'welcome.resumeRetry';
      sessionService.leave.and.resolveTo();

      component.leaveSavedGame();
      tick();

      expect(component.resumeErrorKey).toBeNull();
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
