import { ComponentFixture, TestBed } from '@angular/core/testing';

import { InitializationContainerComponent } from './initialization-container.component';
import { NO_ERRORS_SCHEMA } from "@angular/core";
import { StateService } from "../../service/state.service";
import { GameState } from "../../model/game-state";
import { InitializationState } from "../../model/initialization-state";

describe('InitializationContainerComponent', () => {
  let component: InitializationContainerComponent;
  let fixture: ComponentFixture<InitializationContainerComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      declarations: [InitializationContainerComponent],
      schemas: [NO_ERRORS_SCHEMA],
    })
      .compileComponents();

    fixture = TestBed.createComponent(InitializationContainerComponent);
    component = fixture.componentInstance;
  });

  it('returns to the lobby when the player still has a seat, i.e. after a restart', () => {
    const state = TestBed.inject(StateService);
    state.setGameId('ABCD');
    state.setPlayerId('me');
    component.joinWithId = true;

    fixture.detectChanges();

    expect(component.state).toBe(InitializationState.LOBBY);
  });

  it('returns to the welcome page when the player leaves the lobby, but not while they have a seat', () => {
    const state = TestBed.inject(StateService);
    state.setGameId('ABCD');
    state.setPlayerId('me');
    fixture.detectChanges();

    state.setState(GameState.INITIALIZATION);
    expect(component.state).toBe(InitializationState.LOBBY);

    state.setGameId('');
    state.setPlayerId('');
    state.leaveGame();
    expect(component.state).toBe(InitializationState.WELCOME_PAGE);
  });

  it('opens the next page at its top, wherever the last one was scrolled to', () => {
    const page = document.createElement('div');
    page.style.height = '5000px';
    document.body.appendChild(page);
    window.scrollTo(0, 300);
    expect(window.scrollY).toBe(300);

    component.setState(InitializationState.LOBBY);

    expect(window.scrollY).toBe(0);
    page.remove();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });
});
