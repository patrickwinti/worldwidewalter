import { ChangeDetectionStrategy, Component, EventEmitter, Input, OnInit, Output } from '@angular/core';
import { RoundDto } from "@api";
import { Timed } from "../../../../model/timed";
import { WalterReplacement } from "../../../../model/walterReplacement";
import { containsNonEmptyString } from "../../../../shared/util";
import { MAX_INPUT_LENGTH } from "../../../../shared/settings";

@Component({
  selector: 'www-enter-proposition',
  templateUrl: './enter-proposition.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})
export class EnterPropositionComponent implements OnInit {
  @Input() round: Timed<RoundDto>;
  @Output() propositionEmitter = new EventEmitter<string[]>();

  proposition: Array<WalterReplacement>;

  get numberOfWalters(): number {
    return this.round.walters.length;
  }

  get canEmitProposition(): boolean {
    return containsNonEmptyString(this.proposition.map(value => value.text));
  }

  ngOnInit(): void {
    this.proposition = new Array<WalterReplacement>();
    for (let i = 0; i < this.numberOfWalters; i++) {
      this.proposition.push({text: ''} as WalterReplacement);
    }
  }

  emitProposition() {
    this.propositionEmitter.emit(
      this.proposition.map(value => value.text)
    )
  }

  protected readonly MAX_INPUT_LENGTH = MAX_INPUT_LENGTH;
}
