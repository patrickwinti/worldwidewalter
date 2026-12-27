import { ChangeDetectionStrategy, Component, Input } from '@angular/core';
import { encode } from "uqr";

/** Blank modules around the code; the QR standard asks for four so scanners find its edges. */
const QUIET_ZONE = 4;

/**
 * Shows a text, usually a URL, as a QR code. It is generated in the browser and drawn as inline
 * SVG, so the text is not sent to an external service and the CSP needs no exception.
 */
@Component({
  selector: 'www-qr-code',
  templateUrl: './qr-code.component.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
  standalone: false,
})
export class QrCodeComponent {
  /** Accessible name of the image. */
  @Input() label = '';
  /** Width and height of the code in modules, including the quiet zone. */
  size = 0;
  /** SVG path covering all dark modules. */
  path = '';

  /** The text to encode. */
  @Input({ required: true }) set value(value: string) {
    const { data, size } = encode(value, { ecc: 'M', border: QUIET_ZONE });
    this.size = size;
    this.path = data
      .flatMap((row, y) => row.map((dark, x) => dark ? `M${x} ${y}h1v1h-1z` : ''))
      .join('');
  }
}
