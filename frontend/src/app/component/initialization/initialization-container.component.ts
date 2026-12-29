import { ChangeDetectionStrategy, Component, EventEmitter, Input, OnInit, Output } from '@angular/core';
import { InitializationState } from "../../model/initialization-state";
import { StateService } from "../../service/state.service";
import { isNonEmptyString } from "../../shared/util";

@Component({
  selector: 'www-initialization-container',
  templateUrl: './initialization-container.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})
export class InitializationContainerComponent implements OnInit {
  @Output() startGameEmitter = new EventEmitter<void>();
  @Input() joinWithId: boolean;
  state: InitializationState;
  InitializationState = InitializationState;
  id: string;

  constructor(private stateService: StateService) {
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
  }

  setState(state: InitializationState) {
    this.state = state;
    if (state === InitializationState.DONE) {
      this.startGameEmitter.emit();
    }
  }
}
