import { ChangeDetectionStrategy, Component, EventEmitter, Input, OnInit, Output } from '@angular/core';
import { AuthorGuessDto, PropositionDto, PropositionSelectionDto } from "@api";
import { joinGaps } from "../../../../shared/util";

/**
 * What the Sphinx does while the others vote: guess who wrote which suggestion. There is nothing to
 * confirm, because the voting may end at any moment: every change is emitted to be saved.
 */
@Component({
  selector: 'www-author-guess',
  templateUrl: './author-guess.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})
export class AuthorGuessComponent implements OnInit {
  @Input() propositionSelectionDto: PropositionSelectionDto;
  /** All current guesses, whenever one of them changes. */
  @Output() guessesChanged = new EventEmitter<AuthorGuessDto[]>();

  /** Player id per proposition id. */
  private guesses = new Map<string, string>();

  ngOnInit(): void {
    // Not empty if the Sphinx has reloaded the page.
    this.guesses = new Map((this.propositionSelectionDto.authorGuesses ?? [])
      .map(guess => [guess.propositionId, guess.playerId]));
  }

  guessFor(proposition: PropositionDto): string {
    return this.guesses.get(proposition.id) ?? '';
  }

  /** Whether the player is already the guess for another suggestion; everybody wrote only one. */
  isUsedElsewhere(playerId: string, proposition: PropositionDto): boolean {
    return [...this.guesses].some(([id, guessed]) => guessed === playerId && id !== proposition.id);
  }

  /** Picking somebody who is the guess for another suggestion moves them over from there. */
  guess(proposition: PropositionDto, playerId: string): void {
    this.guesses = new Map([...this.guesses]
      .filter(([id, guessed]) => id !== proposition.id && guessed !== playerId));
    if (playerId) {
      this.guesses.set(proposition.id, playerId);
    }
    this.guessesChanged.emit([...this.guesses]
      .map(([propositionId, guessed]) => ({ propositionId, playerId: guessed })));
  }

  protected readonly joinGaps = joinGaps;
}
