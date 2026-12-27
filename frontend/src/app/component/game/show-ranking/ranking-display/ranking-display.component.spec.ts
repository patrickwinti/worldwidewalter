import { ComponentFixture, TestBed } from '@angular/core/testing';

import { RankingDto } from '@api';
import { RankingDisplayComponent } from './ranking-display.component';

describe('RankingDisplayComponent', () => {
  let component: RankingDisplayComponent;
  let fixture: ComponentFixture<RankingDisplayComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      declarations: [RankingDisplayComponent]
    })
    .compileComponents();

    fixture = TestBed.createComponent(RankingDisplayComponent);
    component = fixture.componentInstance;
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  const show = (...points: number[]) => {
    fixture.componentRef.setInput('sortedResults',
      points.map((value, i) => ({playerName: 'Player ' + i, points: value} as RankingDto)));
    fixture.detectChanges();
  };
  const ranks = () => component.sortedResults.map(entry => component.rankOf(entry));
  const firstSpots = () => fixture.nativeElement.querySelectorAll('.www-podium__spot--first').length;

  it('ranks distinct points one after the other', () => {
    show(5, 3, 2, 1);

    expect(ranks()).toEqual([1, 2, 3, 4]);
    expect(firstSpots()).toBe(1);
  });

  it('gives equal points the same rank and skips the next one', () => {
    show(4, 4, 2, 2, 1);

    expect(ranks()).toEqual([1, 1, 3, 3, 5]);
    expect(firstSpots()).toBe(2);
  });

  it('ranks everyone first while nobody has points', () => {
    show(0, 0, 0);

    expect(ranks()).toEqual([1, 1, 1]);
    expect(firstSpots()).toBe(3);
  });

  it('keeps a tie across the podium and the list below it', () => {
    show(3, 2, 1, 1);

    expect(fixture.nativeElement.querySelector('.www-ranklist__pos').textContent).toBe('3');
  });
});
