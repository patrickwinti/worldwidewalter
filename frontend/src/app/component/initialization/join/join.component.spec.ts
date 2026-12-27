import { ComponentFixture, fakeAsync, TestBed, tick } from '@angular/core/testing';
import { throwError } from "rxjs";
import { HttpErrorResponse, HttpStatusCode } from "@angular/common/http";

import { JoinComponent } from './join.component';
import { NO_ERRORS_SCHEMA } from "@angular/core";
import { GameService } from "../../../service/game.service";
import { getGameServiceMock, getStateServiceMock } from "../../../testing/mock-services";
import { StateService } from "../../../service/state.service";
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
