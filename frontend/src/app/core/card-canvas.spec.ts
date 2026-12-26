import { describe, expect, it } from 'vitest';
import { CONTENT_LIMIT, FOOTER_Y, PHOTO_MAX, PHOTO_MIN, paintCard } from './card-canvas';
import { RecapCard } from './recap';

const FOOTER = 'tv.jobson.dev.br';

/** A canvas context that records what is written, with a rough text width (jsdom has no canvas). */
function fakeContext() {
  const texts: { text: string; y: number; size: number }[] = [];
  const images: { height: number }[] = [];
  const ctx = {
    fillStyle: '', font: '', textBaseline: '',
    fillRect() {}, save() {}, restore() {}, beginPath() {}, roundRect() {}, clip() {},
    measureText(t: string) { return { width: t.length * size(ctx.font) * 0.55 }; },
    fillText(text: string, _x: number, y: number) { texts.push({ text, y, size: size(ctx.font) }); },
    drawImage(...args: number[]) { images.push({ height: args.length === 9 ? args[8] : args[4] }); },
  };
  return { ctx: ctx as unknown as CanvasRenderingContext2D, texts, images };
}
const size = (font: string) => Number(/(\d+)px/.exec(font)?.[1] ?? 0);

const photo = { width: 4032, height: 3024 } as HTMLImageElement;

function paint(card: RecapCard, withPhoto = false) {
  const f = fakeContext();
  paintCard(f.ctx, card, FOOTER, null, withPhoto ? photo : null);
  const footer = f.texts.find((t) => t.text === FOOTER)!;
  const content = f.texts.filter((t) => t !== footer);
  // Lowest point of the content: baseline plus the part of the letters below it.
  const bottom = Math.max(...content.map((t) => t.y + t.size * 0.25));
  return { ...f, footer, content, bottom };
}

function best(name: string, subtitle: string): RecapCard {
  return { key: 'best', heading: 'O melhor do ano', lines: [name, subtitle, '★★★★★'], photo: '/api/photos/f1' };
}

describe('card image', () => {
  it('keeps clear space between the stars and the site address on the best place', () => {
    const r = paint(best('Norte Bolos', 'Restaurante em Bezerros'), true);
    expect(r.footer.y).toBe(FOOTER_Y);
    expect(r.content.at(-1)!.text).toBe('★★★★★');
    expect(r.bottom).toBeLessThanOrEqual(CONTENT_LIMIT);
    // At least the address's own size between the stars and the top of the address.
    expect(r.footer.y - r.footer.size - r.bottom).toBeGreaterThanOrEqual(r.footer.size);
    expect(r.images[0].height).toBeLessThan(PHOTO_MAX);
    expect(r.images[0].height).toBeGreaterThanOrEqual(PHOTO_MIN);
  });

  it('shortens the photo further when the name and the city take two lines each', () => {
    const r = paint(best('Pastelaria e Lanchonete do Seu Zé da Rodovia', 'Restaurante em São José do Belmonte de Pernambuco'), true);
    expect(r.content).toHaveLength(6); // heading, name and city on two lines each, stars
    expect(r.bottom).toBeLessThanOrEqual(CONTENT_LIMIT);
    expect(r.images[0].height).toBeGreaterThanOrEqual(PHOTO_MIN);
  });

  it('keeps the photo at full height on the best place without a photo', () => {
    const r = paint({ ...best('Norte Bolos', 'Restaurante em Bezerros'), photo: null });
    expect(r.images).toHaveLength(0);
    expect(r.bottom).toBeLessThanOrEqual(CONTENT_LIMIT);
  });

  it('keeps the other cards above the site address', () => {
    const cards: RecapCard[] = [
      { key: 'year', heading: 'Seu 2026 na estrada', stats: [
        { value: '128', label: 'lugares' }, { value: '34', label: 'cidades' }, { value: '12', label: 'viagens' }] },
      { key: 'places', heading: 'Onde você mais parou', lines: [
        'Recife, 40 lugares', 'Caruaru, 12 lugares', 'São José do Belmonte, 3 lugares', 'Tipo favorito: restaurante, 30 lugares'] },
      { key: 'company', heading: 'Companhia de estrada', lines: ['Ana Beatriz', '12 viagens juntos em 2026'] },
      { key: 'achievements', heading: 'Conquistas de 2026', lines: [
        'Primeira parada', 'Pé na estrada', 'Vinte e cinco cidades', 'Caçador de café', 'Pé na areia', 'Fui por indicação', 'e mais 4'] },
    ];
    for (const card of cards) {
      expect(paint(card).bottom, card.key).toBeLessThanOrEqual(CONTENT_LIMIT);
    }
  });
});
