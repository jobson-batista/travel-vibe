import { describe, expect, it } from 'vitest';
import {
  IDENTITY, MAX_SCALE, clampView, dismissFade, distance, doubleTap, fit, isDoubleTap, isTap, midpoint, pan, pinch,
  shouldDismiss, zoomAt,
} from './zoom';

const box = { width: 400, height: 800 };
// A landscape photo shown whole in a portrait frame: full width, 300 px tall.
const content = fit({ width: 1600, height: 1200 }, box);

describe('zoom', () => {
  it('fits a photo whole inside the frame', () => {
    expect(content).toEqual({ width: 400, height: 300 });
    const portrait = fit({ width: 1200, height: 1600 }, box);
    expect(portrait.width).toBe(400);
    expect(portrait.height).toBeCloseTo(533.33);
  });

  it('uses the frame size while the photo size is still unknown', () => {
    expect(fit({ width: 0, height: 0 }, box)).toEqual(box);
  });

  it('keeps the scale between 1 and the maximum', () => {
    expect(clampView({ scale: 0.5, x: 0, y: 0 }, box, content).scale).toBe(1);
    expect(clampView({ scale: 9, x: 0, y: 0 }, box, content).scale).toBe(MAX_SCALE);
  });

  it('keeps an unzoomed photo centred', () => {
    expect(clampView({ scale: 1, x: 50, y: -30 }, box, content)).toEqual(IDENTITY);
  });

  it('lets a zoomed photo move only until its edges reach the frame', () => {
    // At 2x the photo is 800 x 600: 200 px to spare on each side, none vertically.
    expect(clampView({ scale: 2, x: 500, y: 500 }, box, content)).toEqual({ scale: 2, x: 200, y: 0 });
    expect(clampView({ scale: 3, x: -1000, y: 1000 }, box, content)).toEqual({ scale: 3, x: -400, y: 50 });
  });

  it('zooms keeping the point under the finger in place', () => {
    const view = zoomAt(IDENTITY, 2, { x: 100, y: 0 }, box, content);
    expect(view).toEqual({ scale: 2, x: -100, y: 0 });
    // The point that was at x = 100 is still there: -100 + 2 * 100.
    expect(view.x + view.scale * 100).toBe(100);
  });

  it('follows two fingers: their distance sets the scale and their midpoint the position', () => {
    const view = pinch(IDENTITY, [{ x: -50, y: 0 }, { x: 50, y: 0 }], [{ x: -100, y: 0 }, { x: 100, y: 0 }], box, content);
    expect(view).toEqual({ scale: 2, x: 0, y: 0 });
    const moved = pinch(IDENTITY, [{ x: -50, y: 0 }, { x: 50, y: 0 }], [{ x: -60, y: 0 }, { x: 140, y: 0 }], box, content);
    expect(moved).toEqual({ scale: 2, x: 40, y: 0 });
  });

  it('ignores a pinch that starts with both fingers on the same spot', () => {
    const start = { scale: 2, x: 10, y: 0 };
    expect(pinch(start, [{ x: 5, y: 5 }, { x: 5, y: 5 }], [{ x: 0, y: 0 }, { x: 90, y: 0 }], box, content)).toBe(start);
  });

  it('moves a zoomed photo with one finger, within its edges', () => {
    expect(pan({ scale: 2, x: 0, y: 0 }, { x: 150, y: 80 }, box, content)).toEqual({ scale: 2, x: 150, y: 0 });
    expect(pan({ scale: 2, x: 150, y: 0 }, { x: 150, y: 0 }, box, content)).toEqual({ scale: 2, x: 200, y: 0 });
  });

  it('zooms in with a double tap and back out with another', () => {
    const zoomed = doubleTap(IDENTITY, { x: 0, y: 0 }, box, content);
    expect(zoomed).toEqual({ scale: 2, x: 0, y: 0 });
    expect(doubleTap(zoomed, { x: 30, y: 30 }, box, content)).toEqual(IDENTITY);
  });

  it('measures points', () => {
    expect(distance({ x: 0, y: 0 }, { x: 3, y: 4 })).toBe(5);
    expect(midpoint({ x: 0, y: 0 }, { x: 10, y: -4 })).toEqual({ x: 5, y: -2 });
  });

  it('tells a tap from a drag or a long press', () => {
    expect(isTap({ x: 0, y: 0 }, { x: 4, y: 4 }, 120)).toBe(true);
    expect(isTap({ x: 0, y: 0 }, { x: 20, y: 0 }, 120)).toBe(false);
    expect(isTap({ x: 0, y: 0 }, { x: 0, y: 0 }, 600)).toBe(false);
  });

  it('tells a double tap: close in time and place to the previous tap', () => {
    const previous = { at: 1000, point: { x: 0, y: 0 } };
    expect(isDoubleTap(previous, 1200, { x: 10, y: 10 })).toBe(true);
    expect(isDoubleTap(previous, 1400, { x: 10, y: 10 })).toBe(false);
    expect(isDoubleTap(previous, 1200, { x: 100, y: 0 })).toBe(false);
    expect(isDoubleTap(null, 1200, { x: 0, y: 0 })).toBe(false);
  });

  it('lightens the background as the photo is pulled down', () => {
    expect(dismissFade(0, 800)).toBe(1);
    expect(dismissFade(-50, 800)).toBe(1);
    expect(dismissFade(400, 800)).toBeCloseTo(0.6);
    expect(dismissFade(2000, 800)).toBeCloseTo(0.2);
    expect(dismissFade(10, 0)).toBeCloseTo(0.2);
  });

  it('closes when pulled far enough or flicked down fast', () => {
    expect(shouldDismiss(200, 800, 800)).toBe(true);
    expect(shouldDismiss(80, 60, 800)).toBe(true);
    expect(shouldDismiss(80, 400, 800)).toBe(false);
    expect(shouldDismiss(20, 5, 800)).toBe(false);
    expect(shouldDismiss(40, 0, 800)).toBe(true);
  });
});
