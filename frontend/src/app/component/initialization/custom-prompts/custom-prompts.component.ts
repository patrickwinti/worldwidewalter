import { ChangeDetectionStrategy, ChangeDetectorRef, Component, ElementRef, Input, OnDestroy, OnInit, ViewChild } from '@angular/core';
import { HttpErrorResponse, HttpStatusCode } from "@angular/common/http";
import { firstValueFrom, Subscription } from "rxjs";
import { CustomPromptDto, CustomPromptsDto } from "@api";
import { GameService } from "../../../service/game.service";
import { StateService } from "../../../service/state.service";
import { TranslationKey } from "../../../i18n/en";
import { MAX_PROMPT_LENGTH } from "../../../shared/settings";
import { countGaps, hasTextAroundGaps, insertGap } from "../../../shared/prompt";

/**
 * Lets a player add sentences of their own to the game while it is in the lobby, and take them out
 * again, in a sheet that opens from a single line in the lobby. Of the others' sentences it only shows how many there are: they are a surprise.
 */
@Component({
  selector: 'www-custom-prompts',
  templateUrl: './custom-prompts.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})
export class CustomPromptsComponent implements OnInit, OnDestroy {
  /** Number of sentences all players have added, from the lobby. */
  @Input() total = 0;
  @ViewChild('field') field?: ElementRef<HTMLTextAreaElement>;

  /** The player's own sentences and the limits; null until they have been loaded. */
  own: CustomPromptsDto | null = null;
  text = '';
  busy = false;
  /** Why the last request failed, if it did. */
  errorKey: TranslationKey | null = null;

  private loading = new Subscription();

  constructor(private gameService: GameService,
              private stateService: StateService,
              private cd: ChangeDetectorRef) {
  }

  ngOnInit(): void {
    this.load();
  }

  ngOnDestroy(): void {
    this.loading.unsubscribe();
  }

  get prompts(): CustomPromptDto[] {
    return this.own?.prompts ?? [];
  }

  /** Why no more sentences can be added, or null if there is room. */
  get fullKey(): TranslationKey | null {
    if (!this.own) {
      return null;
    }
    if (this.prompts.length >= this.own.maximumPerPlayer) {
      return 'prompts.fullPlayer';
    }
    return this.total >= this.own.maximumPerGame ? 'prompts.fullGame' : null;
  }

  /** What is still wrong with the sentence being typed, or null if it can be added. */
  get problemKey(): TranslationKey | null {
    const gaps = countGaps(this.text);
    if (gaps === 0) {
      return 'prompts.needsGap';
    }
    if (gaps > (this.own?.maximumGaps ?? gaps)) {
      return 'prompts.tooManyGaps';
    }
    return hasTextAroundGaps(this.text) ? null : 'prompts.needsText';
  }

  get canAdd(): boolean {
    return !this.busy && this.problemKey === null;
  }

  /**
   * Inserts the placeholder where the cursor is, so that nobody has to know how it is spelled, and
   * lets the player type on behind it.
   */
  insertGap(): void {
    const field = this.field?.nativeElement;
    if (!field) {
      return;
    }
    const inserted = insertGap(field.value, field.selectionStart, field.selectionEnd);
    if (inserted.text.length <= MAX_PROMPT_LENGTH) {
      this.text = inserted.text;
      // Set right away as well: ngModel writes the value later, which would move the cursor.
      field.value = inserted.text;
      field.setSelectionRange(inserted.cursor, inserted.cursor);
    }
    field.focus();
  }

  /**
   * Adds the sentence. If that fails it stays in the field for another try.
   */
  async add(): Promise<void> {
    if (!this.canAdd) {
      return;
    }
    await this.run(async () => {
      const added = await firstValueFrom(this.gameService.addCustomPrompt(this.gameId, this.text));
      this.setPrompts([...this.prompts, added]);
      this.text = '';
    });
  }

  async remove(prompt: CustomPromptDto): Promise<void> {
    await this.run(async () => {
      try {
        await firstValueFrom(this.gameService.removeCustomPrompt(this.gameId, prompt.id));
      } catch (error) {
        // Already gone, e.g. removed in another tab: then it is as the player wants it.
        if ((error as HttpErrorResponse).status !== HttpStatusCode.NotFound) {
          throw error;
        }
      }
      this.setPrompts(this.prompts.filter(other => other.id !== prompt.id));
    });
  }

  /** Closes the sheet on a tap beside it. The dialog itself is only hit there: its content fills it. */
  closeFromBackdrop(event: Event, sheet: HTMLDialogElement): void {
    if (event.target === sheet) {
      sheet.close();
    }
  }

  private get gameId(): string {
    return this.stateService.getGameId();
  }

  private setPrompts(prompts: CustomPromptDto[]): void {
    this.own = this.own && {...this.own, prompts};
  }

  private async run(request: () => Promise<void>): Promise<void> {
    if (this.busy) {
      return;
    }
    this.busy = true;
    this.errorKey = null;
    try {
      await request();
    } catch (error) {
      this.errorKey = CustomPromptsComponent.errorKeyFor(error as HttpErrorResponse);
      // An answer lost on the way or a second tab may have left the list behind.
      this.load();
    } finally {
      this.busy = false;
      this.cd.markForCheck();
    }
  }

  private load(): void {
    this.loading.unsubscribe();
    this.loading = this.gameService.getCustomPrompts(this.gameId).subscribe({
      next: own => {
        this.own = own;
        this.cd.markForCheck();
      },
      error: () => { /* the list stays as it was, or the section hidden; the game works without it */ }
    });
  }

  private static errorKeyFor(error: HttpErrorResponse): TranslationKey {
    switch (error.status) {
      case HttpStatusCode.UnprocessableEntity:
        return 'prompts.duplicate';
      case HttpStatusCode.Conflict:
        return 'prompts.fullGame';
      case HttpStatusCode.TooManyRequests:
        return 'common.tooManyRequests';
      default:
        return 'prompts.error';
    }
  }

  protected readonly MAX_PROMPT_LENGTH = MAX_PROMPT_LENGTH;
}
