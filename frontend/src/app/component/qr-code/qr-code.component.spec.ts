import { ComponentFixture, TestBed } from '@angular/core/testing';
import { encode } from "uqr";

import { QrCodeComponent } from './qr-code.component';

describe('QrCodeComponent', () => {
  let fixture: ComponentFixture<QrCodeComponent>;

  const show = (value: string): SVGElement => {
    fixture.componentRef.setInput('value', value);
    fixture.componentRef.setInput('label', 'Scan me');
    fixture.detectChanges();
    return fixture.nativeElement.querySelector('svg');
  };
  const path = (svg: SVGElement): string => svg.querySelector('path')!.getAttribute('d')!;

  beforeEach(async () => {
    await TestBed.configureTestingModule({ declarations: [QrCodeComponent] }).compileComponents();
    fixture = TestBed.createComponent(QrCodeComponent);
  });

  it('draws every dark module of the encoded value', () => {
    const svg = show('https://example.com/?gameId=WXYZ');
    const { data, size } = encode('https://example.com/?gameId=WXYZ', { ecc: 'M', border: 4 });

    expect(svg.getAttribute('viewBox')).toBe(`0 0 ${size} ${size}`);
    expect(path(svg).match(/M/g)!.length).toBe(data.flat().filter(dark => dark).length);
    // The finder pattern starts right after the quiet zone.
    expect(path(svg).startsWith('M4 4h1v1h-1z')).toBeTrue();
  });

  it('has an accessible name', () => {
    expect(show('WXYZ').getAttribute('aria-label')).toBe('Scan me');
  });

  it('redraws when the value changes', () => {
    const before = path(show('https://example.com/?gameId=WXYZ'));
    expect(path(show('https://example.com/?gameId=ABCD'))).not.toBe(before);
  });
});
