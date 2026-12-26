// Math for the full-screen photo viewer: zoom, how far a zoomed photo may move, taps and the swipe down that closes.
// No DOM here, so it is unit-tested. Points are in pixels from the centre of the photo's frame.

export const MAX_SCALE = 3;
export const DOUBLE_TAP_SCALE = 2;

export interface Point { x: number; y: number; }
export interface Size { width: number; height: number; }
/** Applied as `translate(x, y) scale(scale)` with the origin at the centre. */
export interface View { scale: number; x: number; y: number; }

export const IDENTITY: View = { scale: 1, x: 0, y: 0 };

/** Size of a photo shown whole inside the frame (`object-fit: contain`). */
export function fit(natural: Size, box: Size): Size {
  if (natural.width <= 0 || natural.height <= 0) return box;
  const ratio = Math.min(box.width / natural.width, box.height / natural.height);
  return { width: natural.width * ratio, height: natural.height * ratio };
}

export const clampScale = (scale: number) => Math.min(MAX_SCALE, Math.max(1, scale));

/** `|| 0` turns -0 into 0, so a centred photo always reads { x: 0, y: 0 }. */
const within = (value: number, limit: number) => Math.min(limit, Math.max(-limit, value)) || 0;

/** Keeps the scale between 1 and the maximum and never lets an edge of the photo come inside the frame. */
export function clampView(view: View, box: Size, content: Size): View {
  const scale = clampScale(view.scale);
  const maxX = Math.max(0, (content.width * scale - box.width) / 2);
  const maxY = Math.max(0, (content.height * scale - box.height) / 2);
  return { scale, x: within(view.x, maxX), y: within(view.y, maxY) };
}

/** Zooms to {@code scale} keeping the point under {@code focus} where it is. */
export function zoomAt(view: View, scale: number, focus: Point, box: Size, content: Size): View {
  const next = clampScale(scale);
  const k = next / view.scale;
  return clampView({ scale: next, x: focus.x - (focus.x - view.x) * k, y: focus.y - (focus.y - view.y) * k }, box, content);
}

export const distance = (a: Point, b: Point) => Math.hypot(a.x - b.x, a.y - b.y);
export const midpoint = (a: Point, b: Point): Point => ({ x: (a.x + b.x) / 2, y: (a.y + b.y) / 2 });

/** Two fingers: the scale follows their distance and the photo follows their midpoint. */
export function pinch(start: View, from: [Point, Point], to: [Point, Point], box: Size, content: Size): View {
  const startDistance = distance(from[0], from[1]);
  if (startDistance < 1) return start;
  const scale = clampScale(start.scale * distance(to[0], to[1]) / startDistance);
  const m0 = midpoint(from[0], from[1]);
  const m1 = midpoint(to[0], to[1]);
  const k = scale / start.scale;
  return clampView({ scale, x: m1.x - (m0.x - start.x) * k, y: m1.y - (m0.y - start.y) * k }, box, content);
}

/** One finger on a zoomed photo moves it, up to its edges. */
export function pan(start: View, delta: Point, box: Size, content: Size): View {
  return clampView({ scale: start.scale, x: start.x + delta.x, y: start.y + delta.y }, box, content);
}

/** Double tap: zooms in on the tapped point, or back to the whole photo when already zoomed. */
export function doubleTap(view: View, focus: Point, box: Size, content: Size): View {
  return view.scale > 1 ? IDENTITY : zoomAt(view, DOUBLE_TAP_SCALE, focus, box, content);
}

/** A touch that barely moved and was short. */
export const isTap = (from: Point, to: Point, ms: number) => distance(from, to) < 10 && ms < 300;

/** A second tap close in time and place to the previous one. */
export function isDoubleTap(previous: { at: number; point: Point } | null, at: number, point: Point): boolean {
  return !!previous && at - previous.at < 300 && distance(previous.point, point) < 40;
}

/** How dark the background stays while the photo is pulled down: from 1 (at rest) to 0.2 (pulled a screen's height). */
export function dismissFade(dy: number, height: number): number {
  return 1 - 0.8 * Math.min(1, Math.max(0, dy) / Math.max(1, height));
}

/** Let go after pulling down: closes when pulled far enough, or flicked down fast. */
export function shouldDismiss(dy: number, ms: number, height: number): boolean {
  return dy > height * 0.18 || (dy > 30 && dy / Math.max(1, ms) > 0.6);
}
