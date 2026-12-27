import { Pipe, PipeTransform } from '@angular/core';
import { LanguageService } from "../service/language.service";
import { TranslationKey } from "./en";

/**
 * Translates a key in a template, e.g. {{ 'lobby.start' | t }}. Impure because the result also
 * depends on the current language; that one is a signal, so OnPush views refresh when it changes.
 */
@Pipe({
  name: 't',
  pure: false,
  standalone: false,
})
export class TranslatePipe implements PipeTransform {

  constructor(private languageService: LanguageService) {
  }

  transform(key: TranslationKey, params?: Record<string, string | number>): string {
    return this.languageService.t(key, params);
  }
}
