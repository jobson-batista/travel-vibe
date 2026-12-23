import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

// Single-stroke pictograms (no emoji: emoji look different on every phone).
const PATHS: Record<string, string> = {
  RESTAURANT: 'M7 3v8M5 3v5a2 2 0 0 0 4 0V3M7 11v10M17 21V3c-2.2 0-3.5 2.4-3.5 6.5 0 2.5 1.2 3.5 3.5 3.5',
  BAR: 'M5 4h14l-7 8zM12 12v8M8 20h8',
  CAFE: 'M5 9h11v4a6 6 0 0 1-6 6h0a5 5 0 0 1-5-5zM16 10h1.5a2.5 2.5 0 0 1 0 5H16M9 3v3M12.5 3v3',
  HOTEL: 'M3 19V6M3 15h18v4M21 15v-2.5a3 3 0 0 0-3-3h-7V15M7 12.5a1.8 1.8 0 1 0 0-3.6 1.8 1.8 0 0 0 0 3.6',
  MUSEUM: 'M3 9l9-5 9 5zM5.5 9v9M10 9v9M14 9v9M18.5 9v9M3 20.5h18',
  BEACH: 'M4 12a8 8 0 0 1 16 0zM12 12v7M3 21c2-1.3 4-1.3 6 0s4 1.3 6 0 4-1.3 6 0',
  PARK: 'M12 3l-5 8h3l-4 6h12l-4-6h3zM12 17v4',
  ATTRACTION: 'M4 8h3.5L9.5 5h5l2 3H20v11H4zM12 16.5a3.3 3.3 0 1 0 0-6.6 3.3 3.3 0 0 0 0 6.6',
  SHOPPING: 'M5 8h14l-1.2 13H6.2zM9 8V6.5a3 3 0 0 1 6 0V8',
  OTHER: 'M12 21s-7-6.3-7-11.7a7 7 0 0 1 14 0C19 14.7 12 21 12 21zM12 11.8a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5',
  PLUS: 'M12 5v14M5 12h14',
  FRIENDS: 'M9 11a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7zM2.5 20a6.5 6.5 0 0 1 13 0M15.5 4.3a3.5 3.5 0 0 1 0 6.4M18 13.8a6.5 6.5 0 0 1 3.5 6.2',
  ACCOUNT: 'M12 12a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM4 21a8 8 0 0 1 16 0',
  HOME: 'M3.5 11 12 4l8.5 7M6 9.5V20h12V9.5',
  GPS: 'M12 2.5v3.5M12 18v3.5M2.5 12H6M18 12h3.5M12 17.5a5.5 5.5 0 1 0 0-11 5.5 5.5 0 0 0 0 11zM12 13.5a1.5 1.5 0 1 0 0-3 1.5 1.5 0 0 0 0 3',
  SEARCH: 'M10.5 17a6.5 6.5 0 1 0 0-13 6.5 6.5 0 0 0 0 13zM15.5 15.5 20 20',
  ROUTE: 'M6 19a2 2 0 1 0 0-4 2 2 0 0 0 0 4zM18 9a2 2 0 1 0 0-4 2 2 0 0 0 0 4zM8 17h7.5a3.5 3.5 0 0 0 0-7h-7a3.5 3.5 0 0 1 0-7H16',
  BACK: 'M15 5l-7 7 7 7',
  CLOSE: 'M6 6l12 12M18 6 6 18',
  COMPASS: 'M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM15.5 8.5l-2 5-5 2 2-5z',
  OFFLINE: 'M3 3l18 18M8.2 8.3A4.5 4.5 0 0 0 7 17h9.5M11 5.2A6 6 0 0 1 17.8 10a3.6 3.6 0 0 1 2.4 6.2',
  HELP: 'M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM9.5 9.3a2.6 2.6 0 0 1 5 1c0 1.7-2.5 2.2-2.5 3.7M12 17.2v.1',
  BOOKMARK: 'M6.5 3.5h11v17L12 16.5l-5.5 4z',
  SEND: 'M4 12l16-8-6 16-2.5-6.5zM11.5 13.5 20 4',
  COMMENT: 'M4 5h16v11H9l-5 4z',
  CAMERA: 'M4 8h3.5L9.5 5h5l2 3H20v11H4zM12 16.5a3.3 3.3 0 1 0 0-6.6 3.3 3.3 0 0 0 0 6.6',
  CHECK: 'M5 12.5l4.5 4.5L19 7.5',
  SOUND: 'M4 9.5h3.5L12 5.5v13l-4.5-4H4zM15.5 9a4 4 0 0 1 0 6M18 6.5a7.5 7.5 0 0 1 0 11',
  MUTE: 'M4 9.5h3.5L12 5.5v13l-4.5-4H4zM16 9.5l5 5M21 9.5l-5 5',
  SUN: 'M12 16a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM12 2.5v2M12 19.5v2M2.5 12h2M19.5 12h2M5.3 5.3l1.4 1.4M17.3 17.3l1.4 1.4M5.3 18.7l1.4-1.4M17.3 6.7l1.4-1.4',
};
PATHS['PIN'] = PATHS['OTHER'];
PATHS['PHOTO'] = PATHS['ATTRACTION'];

@Component({
  selector: 'app-icon',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<svg viewBox="0 0 24 24" class="icon" aria-hidden="true" focusable="false"><path [attr.d]="path()" /></svg>`,
})
export class Icon {
  readonly name = input.required<string>();
  protected readonly path = computed(() => PATHS[this.name()] ?? PATHS['OTHER']);
}
