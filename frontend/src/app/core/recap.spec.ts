import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { forgetToken } from './api';
import * as db from './db';
import { Recap } from './models';
import { loadRecap, recapCards, recapYear, shareImage } from './recap';
import { fakeServer, json, setOnline } from '../../testing/helpers';

function recap(o: Partial<Recap> = {}): Recap {
  return { year: 2026, ready: true, minPlaces: 3, places: 12, cities: 1, trips: 2, photos: 30,
    topCities: [{ name: 'Gramado', places: 7 }, { name: 'Canela', places: 1 }],
    favoriteType: { type: 'CAFE', places: 5 },
    bestPlace: { id: 'p1', name: 'Cantina', city: 'Gramado', type: 'RESTAURANT', rating: 4, photoId: 'f1' },
    travelFriend: { name: 'Ana', username: 'ana', avatarId: null, trips: 1 },
    achievements: [{ code: 'FIRST_PLACE', title: 'Primeira parada' }], ...o };
}

describe('recap', () => {
  beforeEach(async () => {
    forgetToken();
    setOnline(true);
    await db.clearAll();
  });
  afterEach(() => vi.unstubAllGlobals());

  it('offers the year just ended during January', () => {
    expect(recapYear(new Date(2027, 0, 31))).toBe(2026);
    expect(recapYear(new Date(2027, 1, 1))).toBe(2027);
    expect(recapYear(new Date(2026, 11, 21))).toBe(2026);
  });

  it('builds the cards from real numbers only, with singular and plural', () => {
    const cards = recapCards(recap());
    expect(cards.map((c) => c.key)).toEqual(['year', 'places', 'best', 'company', 'achievements']);
    expect(cards[0]).toEqual({ key: 'year', heading: 'Seu 2026 na estrada', stats: [
      { value: '12', label: 'lugares' }, { value: '1', label: 'cidade' }, { value: '2', label: 'viagens' }] });
    expect(cards[1].lines).toEqual(['Gramado, 7 lugares', 'Canela, 1 lugar', 'Tipo favorito: café, 5 lugares']);
    expect(cards[2]).toMatchObject({ lines: ['Cantina', 'Restaurante em Gramado', '★★★★☆'], photo: '/api/photos/f1' });
    expect(cards[3].lines).toEqual(['Ana', '1 viagem juntos em 2026']);
    expect(JSON.stringify(cards)).not.toMatch(/km/);
  });

  it('leaves out what is missing and shortens a long list of achievements', () => {
    const many = Array.from({ length: 8 }, (_, i) => ({ code: `A${i}`, title: `T${i}` }));
    const cards = recapCards(recap({ topCities: [], favoriteType: null, travelFriend: null, achievements: many,
      bestPlace: { id: 'p', name: 'X', city: null, type: 'BAR', rating: 5, photoId: null } }));
    expect(cards.map((c) => c.key)).toEqual(['year', 'best', 'achievements']);
    expect(cards[1]).toMatchObject({ lines: ['X', 'Bar', '★★★★★'], photo: null });
    expect(cards[2].lines).toEqual(['T0', 'T1', 'T2', 'T3', 'T4', 'T5', 'e mais 2']);
    expect(recapCards(recap({ places: 1, cities: 0, trips: 1, topCities: [], favoriteType: null, bestPlace: null,
      travelFriend: null, achievements: [] }))[0].stats!.map((s) => s.label)).toEqual(['lugar', 'cidades', 'viagem']);
  });

  it('keeps the last copy for offline and says so', async () => {
    const calls = fakeServer(() => json(recap()));
    expect(await loadRecap(2026)).toEqual({ recap: recap(), offline: false });
    expect(calls[0].url).toBe('/api/me/recap?year=2026');

    fakeServer(() => json({ error: 'x' }, 500));
    expect((await loadRecap(2026))?.offline).toBe(true);
    setOnline(false);
    expect((await loadRecap(2026))?.recap.places).toBe(12);
    expect(await loadRecap(2025)).toBeNull();
  });

  it('shares through the phone, or downloads where it cannot', async () => {
    const blob = new Blob(['png'], { type: 'image/png' });
    const share = vi.fn(() => Promise.resolve());
    vi.stubGlobal('navigator', { ...navigator, canShare: () => true, share });
    expect(await shareImage(blob, 'a.png', 'Título')).toBe('shared');
    expect(share).toHaveBeenCalledWith({ files: [expect.any(File)], title: 'Título' });

    share.mockImplementationOnce(() => Promise.reject(Object.assign(new Error('x'), { name: 'AbortError' })));
    expect(await shareImage(blob, 'a.png', 'T')).toBe('cancelled');

    const click = vi.spyOn(HTMLAnchorElement.prototype, 'click').mockImplementation(() => {});
    URL.createObjectURL = vi.fn(() => 'blob:x');
    URL.revokeObjectURL = vi.fn();
    share.mockImplementationOnce(() => Promise.reject(new Error('not allowed')));
    expect(await shareImage(blob, 'a.png', 'T')).toBe('downloaded');
    vi.stubGlobal('navigator', { ...navigator, canShare: undefined });
    expect(await shareImage(blob, 'b.png', 'T')).toBe('downloaded');
    expect(click).toHaveBeenCalledTimes(2);
    click.mockRestore();
  });
});
