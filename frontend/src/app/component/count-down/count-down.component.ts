import {
  ChangeDetectionStrategy,
  ChangeDetectorRef,
  Component,
  EventEmitter,
  Input,
  OnDestroy,
  OnInit,
  Output
} from '@angular/core';
import { Subject, takeUntil, timer } from "rxjs";

@Component({
  selector: 'www-count-down',
  templateUrl: './count-down.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})
export class CountDownComponent implements OnInit, OnDestroy {
  /** End of the phase in epoch milliseconds on this device's clock (see withDeadline), if it has one. */
  @Input() deadline?: number;
  @Output() timeoutEmitter = new EventEmitter<void>();

  public secondsToTimeout: number;
  public minutesToTimeout: number;

  private timeDifference: number;
  private timeout: number;
  private startTime: number;
  /** The deadline is reported once; a second emission would submit the same answer twice. */
  private hasTimedOut = false;

  /** Circumference of the progress ring (r = 23). */
  readonly ringCircumference = 2 * Math.PI * 23;

  private readonly milliSecondsInASecond = 1000;
  private readonly secondsInAMinute = 60;
  private readonly minutesInAnHour = 60;
  private readonly TIMEOUT_REDUCTION = 2 * this.milliSecondsInASecond;

  private readonly destroy$ = new Subject<boolean>();

  constructor(private cd: ChangeDetectorRef) {
  }

  ngOnInit(): void {
    if (this.deadline === undefined) {
      // No deadline for this phase (the backend left it unset) — nothing to count down.
      return;
    }
    this.timeout = this.deadline - this.TIMEOUT_REDUCTION;
    this.startTime = Date.now();
    timer(0, 1000)
      .pipe(takeUntil(this.destroy$))
      .subscribe(() => {
        this.timeDifference = this.getTimeDifference();
        this.allocateTimeUnits();
        this.cd.markForCheck();
        if (this.timeDifference <= 1000 && !this.hasTimedOut) {
          this.hasTimedOut = true;
          this.timeoutEmitter.emit();
        }
        if (this.timeDifference < 0) {
          this.secondsToTimeout = 0;
          this.minutesToTimeout = 0;
          this.destroy$.next(true);
          this.destroy$.complete();
        }
      });
  }

  /** Fraction of time still remaining, clamped to [0, 1]. */
  get remainingRatio(): number {
    const total = this.timeout - this.startTime;
    if (!total || total <= 0) {
      return 0;
    }
    return Math.min(1, Math.max(0, this.timeDifference / total));
  }

  get ringDashOffset(): number {
    return this.ringCircumference * (1 - this.remainingRatio);
  }

  get isUrgent(): boolean {
    return this.timeDifference <= 15000;
  }

  get clock(): string {
    const minutes = Math.max(0, this.minutesToTimeout || 0);
    const seconds = Math.max(0, this.secondsToTimeout || 0);
    return minutes + ':' + (seconds < 10 ? '0' + seconds : seconds);
  }

  ngOnDestroy(): void {
    this.destroy$.next(true);
    this.destroy$.complete();
  }

  private getTimeDifference(): number {
    return this.timeout - Date.now();
  }

  private allocateTimeUnits(): void {
    this.secondsToTimeout = Math.floor((this.timeDifference) / (this.milliSecondsInASecond) % this.secondsInAMinute);
    this.minutesToTimeout = Math.floor((this.timeDifference) / (this.milliSecondsInASecond * this.minutesInAnHour) % this.secondsInAMinute);
  }
}
