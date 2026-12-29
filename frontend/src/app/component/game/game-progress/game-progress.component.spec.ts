import { ComponentFixture, TestBed } from '@angular/core/testing';
import { BehaviorSubject } from "rxjs";
import { RoundStatusDto } from "@api";
import { GameProgressComponent } from './game-progress.component';
import { GameStatusService } from "../../../service/game-status.service";
import { LanguageService } from "../../../service/language.service";
import { TranslatePipe } from "../../../i18n/translate.pipe";
import { Language } from "../../../model/language";
import { getGameStatusServiceMock } from "../../../testing/mock-services";

describe('GameProgressComponent', () => {
  let fixture: ComponentFixture<GameProgressComponent>;
  let gameStatusService: jasmine.SpyObj<GameStatusService>;
  let status: BehaviorSubject<RoundStatusDto | null>;

  const element = (): HTMLElement => fixture.nativeElement;
  const buttons = () => Array.from(element().querySelectorAll('button')).map(button => button.textContent);

  /** Shows the bar for the given status and round on screen. */
  function show(shown: RoundStatusDto, host = false, inputs: Record<string, unknown> = {}): void {
    gameStatusService.isHost.and.returnValue(host);
    Object.entries(inputs).forEach(([name, value]) => fixture.componentRef.setInput(name, value));
    status.next(shown);
    fixture.detectChanges();
  }

  beforeEach(() => {
    status = new BehaviorSubject<RoundStatusDto | null>(null);
    gameStatusService = getGameStatusServiceMock();
    gameStatusService.getStatusObservable.and.returnValue(status);
    TestBed.configureTestingModule({
      declarations: [GameProgressComponent, TranslatePipe],
      providers: [{ provide: GameStatusService, useValue: gameStatusService }]
    });
    TestBed.inject(LanguageService).followGame(Language.en);
    fixture = TestBed.createComponent(GameProgressComponent);
  });

  it('shows how far the game has got, and nothing to press for ordinary players', () => {
    show({ roundNumber: 3, numberOfRounds: 10 });
    expect(element().textContent).toContain('Round 3 of 10');
    expect(element().textContent).not.toContain('Last round');
    expect(buttons()).toEqual([]);
  });

  it('tells everybody about the last round', () => {
    show({ roundNumber: 10, numberOfRounds: 10 });
    expect(element().textContent).toContain('Last round!');
    expect(buttons()).toEqual([]);
  });

  it('goes by the round on screen when the others have continued already', () => {
    show({ roundNumber: 10, numberOfRounds: 10 }, true, { roundNumber: 9 });
    expect(element().textContent).toContain('Round 9 of 10');
    expect(element().textContent).not.toContain('Last round');
  });

  it('lets the host extend the game in its last round', () => {
    show({ roundNumber: 10, numberOfRounds: 10 }, true);
    element().querySelector<HTMLButtonElement>('.www-progress__extend')!.click();
    expect(gameStatusService.extendGame).toHaveBeenCalledTimes(1);

    show({ roundNumber: 10, numberOfRounds: 11 }, true);
    expect(buttons()).toEqual(['End game']);
  });

  it('does not offer the extension twice on the results screen', () => {
    show({ roundNumber: 1, numberOfRounds: 1, extensionRemainingMs: 5000 }, true, { extensionOfferedElsewhere: true });
    expect(buttons()).toEqual(['End game']);
  });

  it('ends the game only after a confirmation', () => {
    const confirm = spyOn(window, 'confirm').and.returnValue(false);
    show({ roundNumber: 1, numberOfRounds: 3 }, true);
    const end = element().querySelector('button')!;
    end.click();
    expect(gameStatusService.endGame).not.toHaveBeenCalled();
    confirm.and.returnValue(true);
    end.click();
    expect(gameStatusService.endGame).toHaveBeenCalledTimes(1);
  });
});
