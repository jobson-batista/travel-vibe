import { RecapCard } from './recap';

/** Draws a recap card as a 1080×1350 PNG, on the phone (no server, no outside service). Black and white only. */
const W = 1080;
const H = 1350;
const PAD = 96;
const FONT = 'system-ui, -apple-system, "Segoe UI", Roboto, sans-serif';
const WHITE = '#ffffff';
const MUTED = '#8e8e93';

function loadImage(src: string): Promise<HTMLImageElement | null> {
  return new Promise((resolve) => {
    const img = new Image();
    img.onload = () => resolve(img);
    img.onerror = () => resolve(null);
    img.src = src;
  });
}

/** Writes text in lines that fit the width; returns the y after the last line. */
function wrap(ctx: CanvasRenderingContext2D, text: string, y: number, lineHeight: number, maxLines = 3): number {
  const words = text.split(/\s+/);
  let line = '';
  let lines = 0;
  for (const w of words) {
    const test = line ? `${line} ${w}` : w;
    if (ctx.measureText(test).width > W - 2 * PAD && line) {
      ctx.fillText(line, PAD, y);
      y += lineHeight;
      line = w;
      if (++lines === maxLines - 1) break;
    } else {
      line = test;
    }
  }
  if (line) {
    ctx.fillText(line, PAD, y);
    y += lineHeight;
  }
  return y;
}

function roundedClip(ctx: CanvasRenderingContext2D, x: number, y: number, w: number, h: number, r: number): void {
  ctx.beginPath();
  ctx.roundRect(x, y, w, h, r);
  ctx.clip();
}

export async function drawCard(card: RecapCard, footer: string): Promise<Blob> {
  const canvas = document.createElement('canvas');
  canvas.width = W;
  canvas.height = H;
  const ctx = canvas.getContext('2d')!;
  ctx.fillStyle = '#000000';
  ctx.fillRect(0, 0, W, H);
  ctx.textBaseline = 'alphabetic';

  const logo = await loadImage('/logo/wordmark-white.svg');
  if (logo) ctx.drawImage(logo, PAD, PAD, 290, 48);

  ctx.fillStyle = WHITE;
  ctx.font = `700 84px ${FONT}`;
  let y = wrap(ctx, card.heading, 330, 96, 2) + 40;

  if (card.photo) {
    const photo = await loadImage(card.photo);
    if (photo) {
      const bw = W - 2 * PAD;
      const bh = 470;
      const scale = Math.max(bw / photo.width, bh / photo.height);
      const sw = bw / scale;
      const sh = bh / scale;
      ctx.save();
      roundedClip(ctx, PAD, y, bw, bh, 40);
      ctx.drawImage(photo, (photo.width - sw) / 2, (photo.height - sh) / 2, sw, sh, PAD, y, bw, bh);
      ctx.restore();
      y += bh + 90;
    }
  }

  for (const s of card.stats ?? []) {
    ctx.fillStyle = WHITE;
    ctx.font = `800 150px ${FONT}`;
    ctx.fillText(s.value, PAD, y + 120);
    const numberWidth = ctx.measureText(s.value).width;
    ctx.fillStyle = MUTED;
    ctx.font = `600 52px ${FONT}`;
    ctx.fillText(s.label, PAD + numberWidth + 28, y + 120);
    y += 200;
  }

  (card.lines ?? []).forEach((line, i) => {
    ctx.fillStyle = i === 0 ? WHITE : MUTED;
    ctx.font = i === 0 ? `700 64px ${FONT}` : `500 50px ${FONT}`;
    if (card.key === 'achievements' || card.key === 'places') {
      ctx.fillStyle = WHITE;
      ctx.font = `600 54px ${FONT}`;
    }
    y = wrap(ctx, line, y + 10, 70, 2) + 16;
  });

  ctx.fillStyle = MUTED;
  ctx.font = `500 36px ${FONT}`;
  ctx.fillText(footer, PAD, H - PAD);

  return new Promise((resolve, reject) =>
    canvas.toBlob((b) => (b ? resolve(b) : reject(new Error('Não foi possível criar a imagem.'))), 'image/png'));
}
