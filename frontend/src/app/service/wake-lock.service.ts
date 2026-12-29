import { Injectable, OnDestroy } from '@angular/core';

/**
 * Keeps the screen on while the player has a seat in a game, so the phone does not lock itself
 * while the others are still thinking.
 *
 * <p>The browser may refuse (not supported, battery saver, no HTTPS) or take the lock away again at
 * any time. The game works without it, so that is never reported to the player.
 */
@Injectable({
  providedIn: 'root'
})
export class WakeLockService implements OnDestroy {
  /** Whether the screen should stay on; the browser may still not grant it. */
  private wanted = false;
  private requesting = false;
  private lock: WakeLockSentinel | null = null;
  private readonly acquireIfNeeded = () => void this.acquire();

  /**
   * Keeps the screen on until {@link release}. The browser drops the lock whenever the page is
   * hidden, so it is taken again when the page is back. A tap also retries a lock that is missing:
   * Safari only grants the first one shortly after a tap, and the request that entered the game may
   * have taken longer than that.
   */
  hold(): void {
    if (!this.wanted) {
      this.wanted = true;
      document.addEventListener('visibilitychange', this.acquireIfNeeded);
      document.addEventListener('click', this.acquireIfNeeded);
    }
    this.acquireIfNeeded();
  }

  /**
   * Lets the screen turn off again.
   */
  release(): void {
    this.wanted = false;
    document.removeEventListener('visibilitychange', this.acquireIfNeeded);
    document.removeEventListener('click', this.acquireIfNeeded);
    const lock = this.lock;
    this.lock = null;
    lock?.release().catch(() => { /* already gone */ });
  }

  ngOnDestroy(): void {
    this.release();
  }

  private async acquire(): Promise<void> {
    if (!this.wanted || this.requesting || this.isHeld() || !navigator.wakeLock
      || document.visibilityState !== 'visible') {
      return;
    }
    this.requesting = true;
    try {
      this.lock = await navigator.wakeLock.request('screen');
      if (!this.wanted) {
        // The player left while the browser was still deciding.
        this.release();
      }
    } catch {
      // Refused; the next tap or return to the page tries again.
    } finally {
      this.requesting = false;
    }
  }

  private isHeld(): boolean {
    return this.lock !== null && !this.lock.released;
  }
}
