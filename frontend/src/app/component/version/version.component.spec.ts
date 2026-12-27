import { ComponentFixture, TestBed } from '@angular/core/testing';
import { of, throwError } from "rxjs";
import { VersionComponent } from './version.component';
import { GameService } from "../../service/game.service";
import { getGameServiceMock } from "../../testing/mock-services";

describe('VersionComponent', () => {
  let fixture: ComponentFixture<VersionComponent>;
  let gameService: jasmine.SpyObj<GameService>;

  function render(): string {
    fixture = TestBed.createComponent(VersionComponent);
    fixture.detectChanges();
    return (fixture.nativeElement as HTMLElement).textContent?.trim() ?? '';
  }

  beforeEach(async () => {
    gameService = getGameServiceMock();
    await TestBed.configureTestingModule({
      declarations: [VersionComponent],
      providers: [{ provide: GameService, useValue: gameService }]
    }).compileComponents();
  });

  it('shows version and revision', () => {
    gameService.getVersion.and.returnValue(of({ version: '1.0.5', revision: 'abc1234' }));

    expect(render()).toBe('v1.0.5 · abc1234');
  });

  it('leaves out an unknown revision', () => {
    gameService.getVersion.and.returnValue(of({ version: '1.0.5', revision: 'unknown' }));

    expect(render()).toBe('v1.0.5');
  });

  it('shows nothing when the version cannot be loaded', () => {
    gameService.getVersion.and.returnValue(throwError(() => new Error('offline')));

    expect(render()).toBe('');
  });
});
