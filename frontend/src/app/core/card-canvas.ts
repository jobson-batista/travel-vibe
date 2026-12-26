import { RecapCard } from './recap';

/** Draws a recap card as a 1080×1350 PNG, on the phone (no server, no outside service). Black and white only. */
const W = 1080;
const H = 1350;
const PAD = 96;
const FONT = 'system-ui, -apple-system, "Segoe UI", Roboto, sans-serif';
const WHITE = '#ffffff';
const MUTED = '#8e8e93';

const FOOTER_SIZE = 36;
/** Baseline of the site address, as far from the bottom as the logo is from the top. */
export const FOOTER_Y = H - PAD;
/** Clear space between the lowest content and the top of the site address. */
const FOOTER_GAP = 64;
/** Lowest point any content may reach: the address's cap height plus the clear space above it. */
export const CONTENT_LIMIT = FOOTER_Y - Math.round(FOOTER_SIZE * 0.75) - FOOTER_GAP;

export const PHOTO_MAX = 470;
export const PHOTO_MIN = 240;
const PHOTO_GAP = 90;

/** Part of a font below the baseline (descenders such as "g" or "p"). */
const descent = (size: number) => Math.round(size * 0.25);

function loadImage(src: string): Promise<HTMLImageElement | null> {
  return new Promise((resolve) => {
    const img = new Image();
    img.onload = () => resolve(img);
    img.onerror = () => resolve(null);
    img.src = src;
  });
}

/**
 * Writes text in lines that fit the width; returns the y after the last line.
 * With draw false it only measures, so the layout can be planned before anything is painted.
 */
function wrap(ctx: CanvasRenderingContext2D, text: string, y: number, lineHeight: number, maxLines = 3, draw = true): number {
  const fill = (t: string, at: number) => { if (draw) ctx.fillText(t, PAD, at); };
  const words = text.split(/\s+/);
  let line = '';
  let lines = 0;
  for (const w of words) {
    const test = line ? `${line} ${w}` : w;
    if (ctx.measureText(test).width > W - 2 * PAD && line) {
      fill(line, y);
      y += lineHeight;
      line = w;
      if (++lines === maxLines - 1) break;
    } else {
      line = test;
    }
  }
  if (line) {
    fill(line, y);
    y += lineHeight;
  }
  return y;
}

function roundedClip(ctx: CanvasRenderingContext2D, x: number, y: number, w: number, h: number, r: number): void {
  ctx.beginPath();
  ctx.roundRect(x, y, w, h, r);
  ctx.clip();
}

/** Stats and lines, from y down. Returns the lowest point drawn (or y when there is nothing). */
function drawBody(ctx: CanvasRenderingContext2D, card: RecapCard, y: number, draw: boolean): number {
  let bottom = y;
  for (const s of card.stats ?? []) {
    ctx.fillStyle = WHITE;
    ctx.font = `800 150px ${FONT}`;
    if (draw) ctx.fillText(s.value, PAD, y + 120);
    const numberWidth = ctx.measureText(s.value).width;
    ctx.fillStyle = MUTED;
    ctx.font = `600 52px ${FONT}`;
    if (draw) ctx.fillText(s.label, PAD + numberWidth + 28, y + 120);
    bottom = y + 120 + descent(150);
    y += 200;
  }

  (card.lines ?? []).forEach((line, i) => {
    let size = i === 0 ? 64 : 50;
    ctx.fillStyle = i === 0 ? WHITE : MUTED;
    ctx.font = i === 0 ? `700 64px ${FONT}` : `500 50px ${FONT}`;
    if (card.key === 'achievements' || card.key === 'places') {
      size = 54;
      ctx.fillStyle = WHITE;
      ctx.font = `600 54px ${FONT}`;
    }
    const next = wrap(ctx, line, y + 10, 70, 2, draw);
    bottom = next - 70 + descent(size);
    y = next + 16;
  });
  return bottom;
}

/**
 * Paints the card on a canvas context. The site address sits at the bottom; when the content would reach it,
 * the photo gets shorter so there is always clear space between the last line (the stars, on the best place) and it.
 */
export function paintCard(ctx: CanvasRenderingContext2D, card: RecapCard, footer: string,
                          logo: CanvasImageSource | null, photo: HTMLImageElement | null): void {
  ctx.fillStyle = '#000000';
  ctx.fillRect(0, 0, W, H);
  ctx.textBaseline = 'alphabetic';

  if (logo) ctx.drawImage(logo, PAD, PAD, 290, 48);

  ctx.fillStyle = WHITE;
  ctx.font = `700 84px ${FONT}`;
  let y = wrap(ctx, card.heading, 330, 96, 2) + 40;

  if (photo) {
    const overflow = drawBody(ctx, card, y + PHOTO_MAX + PHOTO_GAP, false) - CONTENT_LIMIT;
    const bh = Math.max(PHOTO_MIN, Math.min(PHOTO_MAX, PHOTO_MAX - Math.max(0, overflow)));
    const bw = W - 2 * PAD;
    const scale = Math.max(bw / photo.width, bh / photo.height);
    const sw = bw / scale;
    const sh = bh / scale;
    ctx.save();
    roundedClip(ctx, PAD, y, bw, bh, 40);
    ctx.drawImage(photo, (photo.width - sw) / 2, (photo.height - sh) / 2, sw, sh, PAD, y, bw, bh);
    ctx.restore();
    y += bh + PHOTO_GAP;
  }

  drawBody(ctx, card, y, true);

  ctx.fillStyle = MUTED;
  ctx.font = `500 ${FOOTER_SIZE}px ${FONT}`;
  ctx.fillText(footer, PAD, FOOTER_Y);
}

export async function drawCard(card: RecapCard, footer: string): Promise<Blob> {
  const canvas = document.createElement('canvas');
  canvas.width = W;
  canvas.height = H;
  const ctx = canvas.getContext('2d')!;
  const logo = await loadImage('/logo/wordmark-white.svg');
  const photo = card.photo ? await loadImage(card.photo) : null;
  paintCard(ctx, card, footer, logo, photo);

  return new Promise((resolve, reject) =>
    canvas.toBlob((b) => (b ? resolve(b) : reject(new Error('Não foi possível criar a imagem.'))), 'image/png'));
}
