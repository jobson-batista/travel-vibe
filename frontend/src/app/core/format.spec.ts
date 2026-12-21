import { afterEach, describe, expect, it, vi } from 'vitest';
import { formatDate, formatDateTime, formatMoment, fullDateTime, initial, localToday, plural, shrinkPhoto, squareAvatar } from './format';

describe('format', () => {
  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  it('writes a date in Portuguese', () => {
    expect(formatDate('2026-01-05')).toBe('5 jan 2026');
    expect(formatDate('2026-12-31')).toBe('31 dez 2026');
  });

  it('gives today in local time as yyyy-mm-dd', () => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date(2026, 1, 3, 23, 50));
    expect(localToday()).toBe('2026-02-03');
  });

  it('takes the first letter or digit of a name', () => {
    expect(initial('ana')).toBe('A');
    expect(initial('  ólavo')).toBe('Ó');
    expect(initial('#7 viagens')).toBe('7');
    expect(initial('')).toBe('?');
    expect(initial(null)).toBe('?');
  });

  it('pluralizes', () => {
    expect(plural(1, 'lugar', 'lugares')).toBe('1 lugar');
    expect(plural(0, 'lugar', 'lugares')).toBe('0 lugares');
    expect(plural(3, 'lugar', 'lugares')).toBe('3 lugares');
  });

  describe('formatDateTime', () => {
    const now = new Date(2026, 11, 20, 15, 0);
    const at = (y: number, m: number, d: number, h: number, min: number) => new Date(y, m, d, h, min).toISOString();

    it('says today and yesterday', () => {
      expect(formatDateTime(at(2026, 11, 20, 14, 5), now)).toBe('hoje às 14:05');
      expect(formatDateTime(at(2026, 11, 19, 9, 30), now)).toBe('ontem às 9:30');
    });

    it('shows the day, and the year only when it differs', () => {
      expect(formatDateTime(at(2026, 0, 12, 18, 20), now)).toBe('12 jan às 18:20');
      expect(formatDateTime(at(2025, 11, 31, 23, 59), now)).toBe('31 dez 2025 às 23:59');
    });

    it('reads after a verb', () => {
      expect(formatMoment(at(2026, 11, 20, 14, 5), now)).toBe('hoje às 14:05');
      expect(formatMoment(at(2026, 11, 19, 9, 30), now)).toBe('ontem às 9:30');
      expect(formatMoment(at(2026, 0, 12, 18, 20), now)).toBe('em 12 jan às 18:20');
      expect(formatMoment('x', now)).toBe('');
    });

    it('returns empty text for an invalid date', () => {
      expect(formatDateTime('not a date', now)).toBe('');
    });

    it('uses the current time by default', () => {
      expect(formatDateTime(new Date().toISOString())).toMatch(/^hoje às \d{1,2}:\d{2}$/);
    });

    it('gives the full date for the tooltip', () => {
      expect(fullDateTime(at(2026, 11, 20, 14, 5))).toMatch(/20\/12\/2026.*14:05/);
    });
  });

  describe('image processing', () => {
    let drawn: unknown[];
    let blob: Blob | null;

    /** jsdom has no image decoding nor canvas: these stand-ins behave like the browser's. */
    function stubImage(width: number, height: number, fails = false) {
      drawn = [];
      blob = new Blob(['jpeg'], { type: 'image/jpeg' });
      vi.stubGlobal('URL', { createObjectURL: vi.fn(() => 'blob:x'), revokeObjectURL: vi.fn() });
      vi.stubGlobal('Image', class {
        naturalWidth = width;
        naturalHeight = height;
        onload?: () => void;
        onerror?: () => void;
        set src(_: string) { setTimeout(() => (fails ? this.onerror?.() : this.onload?.()), 0); }
      });
      const create = document.createElement.bind(document);
      vi.spyOn(document, 'createElement').mockImplementation(((tag: string) => {
        if (tag !== 'canvas') return create(tag);
        const canvas = { width: 0, height: 0,
          getContext: () => ({ drawImage: (...args: unknown[]) => drawn.push(args) }),
          toBlob: (cb: (b: Blob | null) => void) => cb(blob) };
        return canvas as unknown as HTMLCanvasElement;
      }) as typeof document.createElement);
    }

    const file = new File(['x'], 'a.png', { type: 'image/png' });

    it('crops the centre square of a wide photo for the profile', async () => {
      stubImage(900, 500);
      expect(await squareAvatar(file)).toBe(blob);
      // source x = (900 - 500) / 2, square of 500 drawn into 500 (smaller than 512)
      expect(drawn[0]).toEqual([expect.anything(), 200, 0, 500, 500, 0, 0, 500, 500]);
      expect(URL.revokeObjectURL).toHaveBeenCalled();
    });

    it('shrinks a big profile photo to 512 px', async () => {
      stubImage(1000, 3000);
      await squareAvatar(file);
      expect(drawn[0]).toEqual([expect.anything(), 0, 1000, 1000, 1000, 0, 0, 512, 512]);
    });

    it('shrinks a place photo to 1600 px on the longest side, never enlarging', async () => {
      stubImage(3200, 1000);
      await shrinkPhoto(file);
      expect(drawn[0]).toEqual([expect.anything(), 0, 0, 1600, 500]);
      stubImage(800, 600);
      await shrinkPhoto(file);
      expect(drawn[0]).toEqual([expect.anything(), 0, 0, 800, 600]);
    });

    it('rejects an image it cannot read', async () => {
      stubImage(10, 10, true);
      await expect(squareAvatar(file)).rejects.toThrow('Não foi possível ler essa imagem.');
      await expect(shrinkPhoto(file)).rejects.toThrow('Não foi possível ler essa imagem.');
    });

    it('rejects when the browser cannot encode the result', async () => {
      stubImage(10, 10);
      blob = null;
      await expect(squareAvatar(file)).rejects.toThrow('Falha ao processar a foto.');
      await expect(shrinkPhoto(file)).rejects.toThrow('Falha ao processar a foto.');
    });
  });
});
