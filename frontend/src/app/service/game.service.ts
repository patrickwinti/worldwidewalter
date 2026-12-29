import { Injectable } from '@angular/core';
import { HttpContext } from "@angular/common/http";
import { RETRY_UNREACHABLE, RETRY_WHEN_THROTTLED, SKIP_LOADING } from "./http-polling.interceptor";
import { map, Observable, retry } from "rxjs";
import { AppConfigService } from "./app-config.service";
import { StateService } from "./state.service";
import {
  AppInfoControllerService,
  AuthorGuessDto,
  CustomPromptControllerService,
  CustomPromptDto,
  CustomPromptsDto,
  GameControllerService,
  GameCreatedDto,
  LaughsDto,
  LobbyDto,
  PlayerCredentialsDto,
  PlayerJoinRequestDto,
  PropositionSelectionDto,
  PropositionSubmissionDto,
  ResultDto,
  RoundControllerService,
  RoundDto,
  RoundStatusDto,
  VersionDto
} from "@api";
import { Deck } from "../model/deck";
import { Language } from "../model/language";
import { Timed, withDeadline } from "../model/timed";

/** A player's answer is theirs alone, so a hiccup on the way to the server is retried. */
const SUBMIT_RETRIES = 2;
const SUBMIT_RETRY_DELAY_MS = 500;

/**
 * Options of the requests that carry a player through a round, or into it from the lobby. All of them can be repeated safely,
 * so they outlast a network drop instead of leaving the player stranded in the middle of the round.
 */
function roundRequest(skipLoading = false) {
  return { context: new HttpContext().set(RETRY_UNREACHABLE, true).set(SKIP_LOADING, skipLoading) };
}

/**
 * Thin facade over the OpenAPI-generated {@link GameControllerService} /
 * {@link RoundControllerService} (generated from {@code ../openapi.json}).
 *
 * It keeps the call sites in the components unchanged, injects the current player's secret token
 * for the {@code X-PLAYER-TOKEN} header parameter, and preserves the behaviours the generated code
 * does not know about:
 * <ul>
 *   <li>the 425 "Too Early" polling retry &mdash; handled by {@code HttpPollingInterceptor}
 *       which still wraps every generated request;</li>
 *   <li>{@code markAbsentAfterDestruction} using the Beacon API on {@code pagehide}, which cannot
 *       go through {@code HttpClient};</li>
 *   <li>the retry around a player's own submission, so a single failed request does not
 *       silently drop their answer.</li>
 * </ul>
 */
@Injectable({
  providedIn: 'root'
})
export class GameService {

  constructor(private gameApi: GameControllerService,
              private roundApi: RoundControllerService,
              private appInfoApi: AppInfoControllerService,
              private stateService: StateService,
              private appConfigService: AppConfigService,
              private customPromptApi: CustomPromptControllerService) {
  }

  private get playerToken(): string {
    return this.stateService.getPlayerToken();
  }

  /**
   * Creates a game of the given length that draws its prompts from the given deck. A 429 (too many games from this network) or 503 (server full) is not retried:
   * the player asked for it, so the welcome page says why it did not work.
   */
  requestNewGame(playerName: string, language: Language, deck: Deck, numberOfRounds: number): Observable<GameCreatedDto> {
    return this.gameApi.createGame({ playerName, language, deck, numberOfRounds }, 'body', false,
      { context: new HttpContext().set(RETRY_WHEN_THROTTLED, false) });
  }

  startGame(gameId: string): Observable<void> {
    return this.gameApi.startGame(gameId, this.playerToken);
  }

  getLobby(gameId: string): Observable<LobbyDto> {
    return this.gameApi.getLobby(gameId);
  }

  /**
   * Same as {@link getLobby}, but in the background, for catching up after a WebSocket reconnect:
   * no loading spinner over the lobby, and repeated while the backend cannot be reached, as the
   * network is often still shaky at that moment.
   */
  refreshLobby(gameId: string): Observable<LobbyDto> {
    return this.gameApi.getLobby(gameId, 'body', false, roundRequest(true));
  }

  /**
   * The sentences this player has added to the game and the limits for adding more. Loaded in the
   * background, as the lobby is usable without them.
   */
  getCustomPrompts(gameId: string): Observable<CustomPromptsDto> {
    return this.customPromptApi.getCustomPrompts(gameId, this.playerToken, 'body', false, roundRequest(true));
  }

  /**
   * Adds a sentence to the game. Neither a 429 nor a lost connection is retried: the player is
   * looking at the form, which says so and keeps the sentence.
   */
  addCustomPrompt(gameId: string, text: string): Observable<CustomPromptDto> {
    return this.customPromptApi.addCustomPrompt(gameId, this.playerToken, { text }, 'body', false,
      { context: new HttpContext().set(RETRY_WHEN_THROTTLED, false).set(SKIP_LOADING, true) });
  }

  /**
   * Removes a sentence this player has added; see {@link addCustomPrompt}.
   */
  removeCustomPrompt(gameId: string, promptId: string): Observable<void> {
    return this.customPromptApi.removeCustomPrompt(gameId, promptId, this.playerToken, 'body', false,
      { context: new HttpContext().set(RETRY_WHEN_THROTTLED, false).set(SKIP_LOADING, true) });
  }

  /**
   * Joins a game. A 429 is not retried: the join page tells the player to wait instead.
   */
  joinGame(playerJoinRequestDto: PlayerJoinRequestDto, gameId: string): Observable<PlayerCredentialsDto> {
    return this.gameApi.enterGame(gameId, playerJoinRequestDto, 'body', false,
      { context: new HttpContext().set(RETRY_WHEN_THROTTLED, false) });
  }

  /**
   * Enters the current round, or the next one if it is finished. With {@code resume}, a player who
   * comes back to a finished round they played stays in it, to see its results.
   */
  enterRound(gameId: string, resume = false): Observable<void> {
    return this.gameApi.enterRound(gameId, this.playerToken, resume, 'body', false, roundRequest());
  }

  getRound(gameId: string): Observable<Timed<RoundDto>> {
    return this.gameApi.getRound(gameId, this.playerToken, 'body', false, roundRequest())
      .pipe(map(round => withDeadline(round, round.submissionRemainingMs)));
  }

  submitProposition(roundId: string, proposition: PropositionSubmissionDto): Observable<void> {
    return this.roundApi.submitProposition(roundId, this.playerToken, proposition, 'body', false, roundRequest())
      .pipe(retry({ count: SUBMIT_RETRIES, delay: SUBMIT_RETRY_DELAY_MS }));
  }

  getAllPropositions(roundId: string): Observable<Timed<PropositionSelectionDto>> {
    return this.roundApi.getAllPropositionForRound(roundId, this.playerToken, 'body', false, roundRequest())
      .pipe(map(selection => withDeadline(selection, selection.selectionRemainingMs)));
  }

  submitPropositionSelection(roundId: string, id: string): Observable<void> {
    return this.roundApi.selectProposition(roundId, id, this.playerToken, 'body', false, roundRequest())
      .pipe(retry({ count: SUBMIT_RETRIES, delay: SUBMIT_RETRY_DELAY_MS }));
  }

  /**
   * Saves whom the Sphinx takes for the author of which proposition, replacing earlier guesses. In
   * the background, so that the answers stay readable.
   */
  guessAuthors(roundId: string, guesses: AuthorGuessDto[]): Observable<void> {
    return this.roundApi.guessAuthors(roundId, this.playerToken, { guesses }, 'body', false, roundRequest(true));
  }

  /**
   * Laughs about an answer of a finished round, or takes that back.
   *
   * @return the laughs of the round after the change
   */
  setLaugh(roundId: string, propositionId: string, laughing: boolean): Observable<LaughsDto> {
    return laughing
      ? this.roundApi.addLaugh(roundId, propositionId, this.playerToken, 'body', false, roundRequest(true))
      : this.roundApi.removeLaugh(roundId, propositionId, this.playerToken, 'body', false, roundRequest(true));
  }

  getResultsForRound(roundId: string, skipLoading = false): Observable<ResultDto> {
    return this.roundApi.getRoundResults(roundId, this.playerToken, 'body', false, roundRequest(skipLoading));
  }

  /** Ranking over the whole game; final once the game has ended. */
  getResults(gameId: string): Observable<ResultDto> {
    return this.gameApi.getGameResults(gameId, 'body', false, roundRequest());
  }

  /**
   * Removes the given player from the given game. Takes the token explicitly rather than from
   * {@link StateService}, because a previously remembered game may be left while another one is
   * already the current one.
   */
  leaveGame(playerId: string, gameId: string, playerToken: string): Observable<void> {
    return this.gameApi.leaveGame(gameId, playerId, playerToken);
  }

  /**
   * Tells the backend that this client is going away (tab closed or reloaded). This only marks
   * the player as absent: they keep their seat and their points, so a reload can rejoin the
   * running game instead of losing it.
   *
   * <p>The Beacon API cannot set headers, so the secret token is the (text/plain) body instead
   * of the {@code X-PLAYER-TOKEN} header. It is never put into the URL, which ends up in logs.
   */
  markAbsentAfterDestruction(playerId: string, playerToken: string, gameId: string): boolean {
    return navigator.sendBeacon(
      this.appConfigService.getBaseUrl() + '/games/' + gameId + '/players/' + playerId + '/disconnect',
      playerToken);
  }

  endGame(gameId: string): Observable<void> {
    return this.gameApi.endGame(gameId, this.playerToken);
  }

  /** Adds one round to a game in its last round. */
  extendGame(gameId: string): Observable<void> {
    return this.gameApi.extendGame(gameId, this.playerToken);
  }

  restartGame(gameId: string): Observable<void> {
    return this.gameApi.restartGame(gameId, this.playerToken);
  }

  /**
   * What the current round is waiting for (phase, how many players are done, who is missing).
   * The same payload is pushed on the /topic/games/{gameId}/round WebSocket topic.
   */
  getRoundStatus(gameId: string): Observable<RoundStatusDto> {
    return this.gameApi.getRoundStatus(gameId, 'body', false,
      { context: new HttpContext().set(SKIP_LOADING, true) });
  }

  /**
   * Takes a remembered seat back after a reload; the token from the cookie proves it is ours.
   */
  rejoinGame(gameId: string, playerId: string, playerToken: string): Observable<PlayerCredentialsDto> {
    return this.gameApi.rejoinGame(gameId, playerId, playerToken);
  }

  /**
   * Version and git revision of the backend build that serves this page, for the footer.
   * Loaded in the background, so it never shows the loading spinner.
   */
  getVersion(): Observable<VersionDto> {
    return this.appInfoApi.getVersion('body', false,
      { context: new HttpContext().set(SKIP_LOADING, true) });
  }
}
