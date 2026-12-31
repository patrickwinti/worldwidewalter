import { ChangeDetectionStrategy, Component, EventEmitter, Input, Output } from '@angular/core';
import { AuthorGuessDto, PropositionDto, PropositionSelectionDto, RoundDto } from "@api";
import { Timed } from "../../../../model/timed";
import { joinGaps } from "../../../../shared/util";


@Component({
  selector: 'www-select-proposition',
  templateUrl: './select-proposition.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})
export class SelectPropositionComponent {
  @Input() round: RoundDto;
  @Input() propositionSelectionDto: Timed<PropositionSelectionDto>;
  @Input() currentPlayerId: string;
  @Output() selectedPropositionEmitter = new EventEmitter<string>();
  /** The Sphinx's guesses who wrote what, whenever they change. */
  @Output() guessesEmitter = new EventEmitter<AuthorGuessDto[]>();

  selectedId: string | undefined;

  selectProposition(id: string | undefined): void {
    this.selectedPropositionEmitter.emit(id);
  }

  /** Mark a proposition as the (not yet submitted) choice; submission happens on confirm. */
  pick(proposition: PropositionDto): void {
    if (!proposition.readOnly) {
      this.selectedId = proposition.id;
    }
  }

  confirmSelection(): void {
    if (this.selectedId !== undefined) {
      this.selectedPropositionEmitter.emit(this.selectedId);
    }
  }

  isSphinx(): boolean {
    return this.round.sphinx?.id === this.currentPlayerId;
  }

  /** True for the player's own proposition(s) — shown but not selectable. Not used for the sphinx. */
  isOwn(proposition: PropositionDto): boolean {
    return proposition.readOnly;
  }

  showContinueButton(): boolean {
    // The sphinx no longer needs a manual button — they advance automatically once everyone
    // has selected. The button remains only for the edge case where a non-sphinx player has
    // no selectable proposition.
    return !this.isSphinx() && this.allPropositionsReadOnly();
  }

  /** The time is up: a pick that was marked but not confirmed yet still counts. */
  continue() {
    this.selectedPropositionEmitter.emit(this.selectedId);
  }

  private allPropositionsReadOnly(): boolean {
    return this.propositionSelectionDto.propositions.every(proposition => proposition.readOnly);
  }

  protected readonly joinGaps = joinGaps;
}
