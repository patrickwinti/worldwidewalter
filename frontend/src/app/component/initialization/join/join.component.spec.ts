import { ComponentFixture, fakeAsync, TestBed, tick } from '@angular/core/testing';
import { Subject, throwError } from "rxjs";
import { FormsModule } from "@angular/forms";
import { PlayerCredentialsDto } from "@api";
import { HttpErrorResponse, HttpStatusCode } from "@angular/common/http";

import { JoinComponent } from './join.component';
import { NO_ERRORS_SCHEMA } from "@angular/core";
import { GameService } from "../../../service/game.service";
import { getGameServiceMock, getStateServiceMock } from "../../../testing/mock-services";
import { StateService } from "../../../service/state.service";
import { LanguageService } from "../../../service/language.service";
import SpyObj = jasmine.SpyObj;
import { LanguageSwitchComponent } from '../../language-switch/language-switch.component';
import { TranslatePipe } from '../../../i18n/translate.pipe';

describe('JoinComponent', () => {
  let component: JoinComponent;
  let stateService: SpyObj<StateService>;
  let fixture: ComponentFixture<JoinComponent>;
  let gameService: SpyObj<GameService>;

  beforeEach(async () => {
    gameService = getGameServiceMock();
    stateService = getStateServiceMock();

    await TestBed.configureTestingModule({
      imports: [FormsModule],
      declarations: [JoinComponent, TranslatePipe, LanguageSwitchComponent],
      providers: [
        {provide: GameService, useValue: gameService},
        {provide: StateService, useValue: stateService}
      ],
      schemas: [NO_ERRORS_SCHEMA]
    })
      .compileComponents();

    fixture = TestBed.createComponent(JoinComponent);
    component = fixture.componentInstance;
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('asks to wait when this network joined too often (429)', fakeAsync(() => {
    gameService.joinGame.and.returnValue(
      throwError(() => new HttpErrorResponse({status: HttpStatusCode.TooManyRequests})));
    component.playerName = 'Maria';
    component.joinGameId = 'abcd';

    component.joinGame();
    tick();

    expect(component.errorKey).toBe('common.tooManyRequests');
    expect(component.joinGameId).toBe('ABCD', 'the code is kept for the next attempt');
  }));

  describe('Enter in the name field', () => {
    const enter = (init: KeyboardEventInit = {}) => fixture.nativeElement.querySelector('#join-name')
      .dispatchEvent(new KeyboardEvent('keydown', {key: 'Enter', ...init}));
    let answer: Subject<PlayerCredentialsDto>;

    beforeEach(fakeAsync(() => {
      answer = new Subject();
      gameService.joinGame.and.returnValue(answer);
      stateService.getGameId.and.returnValue('ABCD');
      stateService.getPlayerName.and.returnValue('Maria');
      fixture.detectChanges();
      tick();
    }));

    it('joins, but only once while the answer is on its way', fakeAsync(() => {
      enter();
      enter();
      component.joinGame();

      expect(gameService.joinGame).toHaveBeenCalledOnceWith({playerName: 'Maria'}, 'ABCD');
    }));

    it('can be tried again after an error', fakeAsync(() => {
      enter();
      answer.error(new HttpErrorResponse({status: HttpStatusCode.UnprocessableEntity}));
      tick();
      expect(component.errorKey).toBe('join.nameTaken');

      enter();
      expect(gameService.joinGame).toHaveBeenCalledTimes(2);
    }));

    it('does nothing without a name or a complete code, nor while an input method is composing', fakeAsync(() => {
      enter({isComposing: true});
      component.playerName = ' ';
      enter();
      component.playerName = '\u200B';
      enter();
      component.playerName = 'Maria';
      component.joinGameId = 'ABC';
      enter();

      expect(gameService.joinGame).not.toHaveBeenCalled();
    }));
  });

  describe('copy link', () => {
    const copy = async () => {
      stateService.getGameId.and.returnValue('ABCD');
      fixture.detectChanges();
      fixture.nativeElement.querySelector('.www-btn--icon').click();
      await fixture.whenStable();
      fixture.detectChanges();
      return fixture.nativeElement.querySelector('.www-error-text')?.textContent;
    };
    const failed = () => TestBed.inject(LanguageService).t('join.copyFailed');

    it('copies the link to the game', async () => {
      const writeText = spyOn(navigator.clipboard, 'writeText').and.resolveTo();

      expect(await copy()).toBeUndefined();

      expect(writeText).toHaveBeenCalledOnceWith(window.location.origin + '/?gameId=ABCD');
    });

    it('says so if the browser refuses', async () => {
      spyOn(navigator.clipboard, 'writeText').and.rejectWith(new DOMException('', 'NotAllowedError'));

      expect(await copy()).toBe(failed());
    });

    it('says so if there is no clipboard, as over plain HTTP', async () => {
      spyOnProperty(navigator, 'clipboard').and.returnValue(undefined as unknown as Clipboard);

      expect(await copy()).toBe(failed());
    });
  });

  describe('ngOnInit', () => {
    it('should set gameIdIsReadOnly to true if gameId presetValue present', () => {
      // arrange
      stateService.getGameId.and.returnValue('presetId');

      // act
      component.ngOnInit();

      // assert
      expect(component.gameIdIsReadOnly).toBeTrue();
      expect(component.joinGameId).toEqual('presetId');
    });

    it('should set gameIdIsReadOnly to false if no gameId presetValue present', () => {
      // arrange
      stateService.getGameId.and.returnValue('');

      // act
      component.ngOnInit();

      // assert
      expect(component.gameIdIsReadOnly).toBeFalse();
      expect(component.joinGameId).toEqual('');
    });
  })
});
