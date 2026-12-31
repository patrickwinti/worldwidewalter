import { ChangeDetectionStrategy, Component, EventEmitter, Input, Output } from '@angular/core';
import { SelectionDto } from "@api";
import { joinGaps } from "../../../../shared/util";

/**
 * One answer of the finished round: who wrote it, who picked it, what that earned, whom the Sphinx
 * took for the author, and the laughs about it.
 */
@Component({
  selector: 'www-revealed-answer',
  templateUrl: './revealed-answer.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})
export class RevealedAnswerComponent {
  @Input() selection: SelectionDto;
  /** Off for the Sphinx's answer, which is already shown inside the prompt. */
  @Input() showAnswer = true;
  @Input() laughs = 0;
  @Input() laughedByMe = false;
  @Output() laughToggled = new EventEmitter<void>();

  protected readonly joinGaps = joinGaps;
}
