import { ChangeDetectionStrategy, Component, Input } from '@angular/core';
import { PlayerDto } from "@api";
import { LanguageService } from "../../../../service/language.service";

@Component({
  selector: 'www-sphinx-display',
  templateUrl: './sphinx-display.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})
export class SphinxDisplayComponent {
  @Input() sphinx?: PlayerDto;
  @Input() currentPlayerId: string;

  constructor(private languageService: LanguageService) {
  }

  private get sphinxName(): string {
    return this.sphinx?.playerName ?? '';
  }

  get isCurrentPlayer(): boolean {
    return this.sphinx?.id === this.currentPlayerId;
  }

  get badgeText(): string {
    return this.isCurrentPlayer ? this.languageService.t('sphinx.you') : this.languageService.t('sphinx.other', { name: this.sphinxName });
  }

  get questionText(): string {
    return this.isCurrentPlayer
      ? this.languageService.t('sphinx.questionYou')
      : this.languageService.t('sphinx.questionOther', { name: this.sphinxName });
  }
}
