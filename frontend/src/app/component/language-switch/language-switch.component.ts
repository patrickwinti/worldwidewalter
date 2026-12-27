import { ChangeDetectionStrategy, Component, Input } from '@angular/core';
import { LanguageService } from "../../service/language.service";
import { TranslationKey } from "../../i18n/en";
import { Language } from "../../model/language";

/**
 * Lets the player pick their language. On the welcome page that is also the language of a game
 * they create.
 */
@Component({
  selector: 'www-language-switch',
  templateUrl: './language-switch.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})
export class LanguageSwitchComponent {
  @Input() labelKey: TranslationKey = 'language.label';

  /** Each language in its own words, so it is recognisable whatever the current one is. */
  readonly options = [
    { language: Language.de, name: 'Deutsch' },
    { language: Language.en, name: 'English' }
  ];

  constructor(private languageService: LanguageService) {
  }

  isSelected(language: Language): boolean {
    return this.languageService.language() === language;
  }

  choose(language: Language): void {
    this.languageService.choose(language);
  }
}
