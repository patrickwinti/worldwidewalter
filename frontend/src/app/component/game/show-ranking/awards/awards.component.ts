import { ChangeDetectionStrategy, Component, Input } from '@angular/core';
import { AwardDto } from "@api";
import { TranslationKey } from "../../../../i18n/en";

/** How each award is presented. */
const PRESENTATION: Record<AwardDto.TypeEnum, { icon: string, title: TranslationKey, value: TranslationKey }> = {
  [AwardDto.TypeEnum.BEST_BLUFFER]: { icon: '🎭', title: 'awards.bestBluffer', value: 'awards.bestBlufferValue' },
  [AwardDto.TypeEnum.BEST_SPHINX_READER]: { icon: '🔮', title: 'awards.bestReader', value: 'awards.bestReaderValue' },
  [AwardDto.TypeEnum.MOST_PREDICTABLE_SPHINX]: { icon: '📖', title: 'awards.predictableSphinx', value: 'awards.predictableSphinxValue' },
  [AwardDto.TypeEnum.FUNNIEST_ANSWER]: { icon: '😂', title: 'awards.funniestAnswer', value: 'awards.funniestAnswerValue' },
};

/**
 * The awards of a whole match, for the final screen. Shows nothing if there are none, so it can be
 * placed without a check around it.
 */
@Component({
  selector: 'www-awards',
  templateUrl: './awards.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})
export class AwardsComponent {
  /** The {@code awards} of the whole-game results ({@code GameService.getResults}). */
  @Input() awards: AwardDto[] | null | undefined;

  readonly presentation = PRESENTATION;
}
