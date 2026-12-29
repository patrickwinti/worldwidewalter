import { Injectable } from '@angular/core';
import { LanguageService } from "./language.service";
import { getJoinUrl } from "../shared/util";

/** The player closed the share sheet, or tapped the button again while it was still open. */
const HARMLESS_ERRORS = ['AbortError', 'InvalidStateError'];

/**
 * Invites others through the share sheet of the device (Web Share API).
 */
@Injectable({
  providedIn: 'root'
})
export class ShareService {

  constructor(private languageService: LanguageService) {
  }

  /**
   * Whether this browser has a share sheet; without one there is no point in offering it.
   */
  canShare(): boolean {
    return typeof navigator.share === 'function';
  }

  /**
   * Opens the share sheet with the link to join the given game and a short invitation in the
   * language of the interface.
   *
   * @return false if the browser could not share; closing the sheet without sharing is no failure
   */
  async shareGame(gameId: string): Promise<boolean> {
    try {
      await navigator.share({ text: this.languageService.t('lobby.shareText'), url: getJoinUrl(gameId) });
      return true;
    } catch (error) {
      return error instanceof DOMException && HARMLESS_ERRORS.includes(error.name);
    }
  }
}
