import { ChangeDetectionStrategy, Component, ElementRef, EventEmitter, Input, OnInit, Output, QueryList, ViewChildren } from '@angular/core';
import { RoundDto } from "@api";
import { Timed } from "../../../../model/timed";
import { WalterReplacement } from "../../../../model/walterReplacement";
import { containsNonEmptyString, isNonEmptyString } from "../../../../shared/util";
import { MAX_INPUT_LENGTH } from "../../../../shared/settings";

@Component({
  selector: 'www-enter-proposition',
  templateUrl: './enter-proposition.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})
export class EnterPropositionComponent implements OnInit {
  @Input() round: Timed<RoundDto>;
  /** End of the extra time the sphinx gets once the regular time is up, if it has started. */
  @Input() extraTimeDeadline?: number;
  @Output() propositionEmitter = new EventEmitter<string[]>();
  @ViewChildren('gap') gaps: QueryList<ElementRef<HTMLInputElement>>;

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

  /** Index of the next gap still to be filled after the given one, starting over at the first; undefined if there is no other. */
  nextEmptyGap(index: number): number | undefined {
    const others = this.proposition.map((_, i) => i).filter(i => i !== index);
    return [...others.filter(i => i > index), ...others.filter(i => i < index)]
      .find(i => !isNonEmptyString(this.proposition[i].text));
  }

  /**
   * Submits once every gap is filled and otherwise goes to the next empty one: the on-screen
   * keyboard covers the button. An Enter that only confirms a word of an input method does neither.
   */
  onEnter(event: Event, index: number): void {
    const {isComposing, repeat} = event as KeyboardEvent;
    if (isComposing || repeat) {
      return;
    }
    const next = this.nextEmptyGap(index);
    if (next !== undefined) {
      this.gaps.get(next)?.nativeElement.focus();
    } else if (isNonEmptyString(this.proposition[index].text)) {
      // Closes the keyboard, so that the player sees what they are waiting for.
      (event.target as HTMLElement).blur();
      this.emitProposition();
    }
  }

  emitProposition() {
    this.propositionEmitter.emit(
      this.proposition.map(value => value.text)
    )
  }

  protected readonly MAX_INPUT_LENGTH = MAX_INPUT_LENGTH;
}
