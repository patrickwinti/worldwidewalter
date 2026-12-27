import { ChangeDetectionStrategy, ChangeDetectorRef, Component, OnInit } from '@angular/core';
import { GameService } from "../../service/game.service";

/**
 * Small version string in the footer ("v1.0.5 · abc1234"), so it is visible at a glance which
 * build is online. Shows nothing if the version cannot be loaded, e.g. against an older backend.
 */
@Component({
  selector: 'www-version',
  templateUrl: './version.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})
export class VersionComponent implements OnInit {
  label = '';

  constructor(private gameService: GameService,
              private changeDetector: ChangeDetectorRef) {
  }

  ngOnInit(): void {
    this.gameService.getVersion().subscribe({
      next: version => {
        this.label = version.revision && version.revision !== 'unknown'
          ? `v${version.version} · ${version.revision}`
          : `v${version.version}`;
        this.changeDetector.markForCheck();
      },
      error: () => {
        // The version is a nicety: a failed request must not surface as an error to players.
      }
    });
  }
}
