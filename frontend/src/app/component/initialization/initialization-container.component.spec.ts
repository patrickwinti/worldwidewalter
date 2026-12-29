import { ComponentFixture, TestBed } from '@angular/core/testing';

import { InitializationContainerComponent } from './initialization-container.component';
import { NO_ERRORS_SCHEMA } from "@angular/core";
import { StateService } from "../../service/state.service";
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

  it('should create', () => {
    expect(component).toBeTruthy();
  });
});
