import { NO_ERRORS_SCHEMA } from "@angular/core";
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { BehaviorSubject, of, Subject, throwError } from "rxjs";
import { AwardDto, RankingDto, RoundStatusDto } from "@api";
import { FinalScreenComponent } from './final-screen.component';
import { GameService } from "../../../service/game.service";
import { GameStatusService } from "../../../service/game-status.service";
import { LanguageService } from "../../../service/language.service";
import { SessionService } from "../../../service/session.service";
import { StateService } from "../../../service/state.service";
import { TranslatePipe } from "../../../i18n/translate.pipe";
import { Language } from "../../../model/language";
import { getGameServiceMock, getGameStatusServiceMock } from "../../../testing/mock-services";

describe('FinalScreenComponent', () => {
  let fixture: ComponentFixture<FinalScreenComponent>;
  let gameService: jasmine.SpyObj<GameService>;
  let gameStatusService: jasmine.SpyObj<GameStatusService>;
  let sessionService: jasmine.SpyObj<SessionService>;
  let status: BehaviorSubject<RoundStatusDto | null>;
  let polling: Subject<RoundStatusDto>;

  const element = (): HTMLElement => fixture.nativeElement;
  const ranking = (points: Record<string, number>): RankingDto[] =>
    Object.entries(points).map(([playerName, value]) => ({ playerName, points: value }));

  beforeEach(() => {
    status = new BehaviorSubject<RoundStatusDto | null>({ gameEnded: true });
    polling = new Subject();
    gameService = getGameServiceMock();
    gameService.getResults.and.returnValue(of({ ranking: ranking({ Anna: 1, Ben: 4, Cleo: 2 }), selections: [] }));
    gameStatusService = getGameStatusServiceMock();
    gameStatusService.getStatusObservable.and.returnValue(status);
    gameStatusService.keepFresh.and.returnValue(polling);
    gameStatusService.isHost.and.returnValue(false);
    sessionService = jasmine.createSpyObj('SessionService', ['leave']);
    TestBed.configureTestingModule({
      declarations: [FinalScreenComponent, TranslatePipe],
      providers: [
        { provide: GameService, useValue: gameService },
        { provide: GameStatusService, useValue: gameStatusService },
        { provide: SessionService, useValue: sessionService }
      ],
      schemas: [NO_ERRORS_SCHEMA]
    });
    TestBed.inject(LanguageService).followGame(Language.en);
    TestBed.inject(StateService).setGameId('ABCD');
    fixture = TestBed.createComponent(FinalScreenComponent);
  });

  it('shows the final ranking, best player first', () => {
    let entries: RankingDto[] | null = null;
    fixture.detectChanges();
    fixture.componentInstance.ranking$.subscribe(loaded => entries = loaded.entries);

    expect(gameService.getResults).toHaveBeenCalledWith('ABCD');
    expect(entries!.map((entry: RankingDto) => entry.playerName)).toEqual(['Ben', 'Cleo', 'Anna']);
    expect(element().querySelector('h2')!.textContent).toBe('Ben wins!');
  });

  it('starts at the top, where the winner is', () => {
    const scrollTo = spyOn(window, 'scrollTo');
    fixture.detectChanges();
    expect(scrollTo.calls.mostRecent().args as unknown[]).toEqual([{ top: 0 }]);
  });

  it('hands the awards of the match to their component', () => {
    const awards: AwardDto[] = [{ type: 'BEST_BLUFFER', value: 4, winners: [{ playerNames: ['Ben'] }] }];
    gameService.getResults.and.returnValue(of({ ranking: ranking({ Ben: 4 }), selections: [], awards }));
    fixture.detectChanges();
    const shown: { awards?: AwardDto[] } | null = element().querySelector('www-awards') as any;
    expect(shown?.awards).toEqual(awards);
  });

  it('names everybody who won, or nobody', () => {
    const text = (points: Record<string, number>) => fixture.componentInstance.winnerText(ranking(points));
    expect(text({ Anna: 3, Ben: 3, Cleo: 3, Dan: 1 })).toBe('Anna, Ben and Cleo win!');
    expect(text({ Anna: 0, Ben: 0 })).toBe('Nobody scored');
  });

  it('can still be left when the ranking is gone', () => {
    gameService.getResults.and.returnValue(throwError(() => new Error('404')));
    fixture.detectChanges();
    expect(element().textContent).toContain('no longer available');
    element().querySelector<HTMLButtonElement>('.www-btn--ghost')!.click();
    expect(sessionService.leave).toHaveBeenCalledTimes(1);
  });

  it('offers another match to the host only, also to one who has just become it', () => {
    fixture.detectChanges();
    expect(element().querySelector('.www-btn--primary')).toBeNull();

    gameStatusService.isHost.and.returnValue(true);
    status.next({ gameEnded: true, hostId: 'me' });
    fixture.detectChanges();
    element().querySelector<HTMLButtonElement>('.www-btn--primary')!.click();
    expect(gameStatusService.restartGame).toHaveBeenCalledTimes(1);
  });

  it('stops fetching the status when it goes away', () => {
    fixture.detectChanges();
    expect(polling.observed).toBeTrue();
    fixture.destroy();
    expect(polling.observed).toBeFalse();
  });
});
