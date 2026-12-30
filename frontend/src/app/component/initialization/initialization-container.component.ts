import { ChangeDetectionStrategy, ChangeDetectorRef, Component, EventEmitter, Input, OnDestroy, OnInit, Output } from '@angular/core';
import { skip, Subscription } from "rxjs";
import { InitializationState } from "../../model/initialization-state";
import { StateService } from "../../service/state.service";
import { isNonEmptyString } from "../../shared/util";

@Component({
  selector: 'www-initialization-container',
  templateUrl: './initialization-container.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})
export class InitializationContainerComponent implements OnInit, OnDestroy {
  @Output() startGameEmitter = new EventEmitter<void>();
  @Input() joinWithId: boolean;
  state: InitializationState;
  InitializationState = InitializationState;
  id: string;

  private stateChanges = new Subscription();

  constructor(private stateService: StateService,
              private cd: ChangeDetectorRef) {
  }

  ngOnInit(): void {
    if (isNonEmptyString(this.stateService.getGameId()) && isNonEmptyString(this.stateService.getPlayerId())) {
      // Back from a game that the host has restarted: the seat is still taken.
      this.state = InitializationState.LOBBY;
    } else if (this.joinWithId && this.stateService.getGameId() != '') {
      this.state = InitializationState.JOIN_GAME;
    } else {
      this.state = InitializationState.WELCOME_PAGE;
    }
    // Leaving from the app bar gives up the seat while the lobby is on screen.
    this.stateChanges = this.stateService.getStateObservable().pipe(skip(1)).subscribe(() => {
      if (this.state === InitializationState.LOBBY && !isNonEmptyString(this.stateService.getPlayerId())) {
        this.state = InitializationState.WELCOME_PAGE;
        this.cd.markForCheck();
      }
    });
  }

  ngOnDestroy(): void {
    this.stateChanges.unsubscribe();
  }

  setState(state: InitializationState) {
    this.state = state;
    // The next page starts at its top, also when the last one was scrolled up by the keyboard.
    window.scrollTo(0, 0);
    if (state === InitializationState.DONE) {
      this.startGameEmitter.emit();
    }
  }
}
