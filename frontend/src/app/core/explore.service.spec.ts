import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { forgetToken } from './api';
import * as db from './db';
import { ExploreService, PRICE_LABELS, currentPosition, distanceKm, formatDistance, googleMapsUrl, normalize, wazeUrl } from './explore.service';
import { SessionService } from './session.service';
import { UiService } from './ui.service';
import { empty, fakeServer, json, place, setOnline } from '../../testing/helpers';

describe('explore helpers', () => {
  afterEach(() => vi.unstubAllGlobals());

  it('measures distances on the globe', () => {
    expect(distanceKm(0, 0, 0, 0)).toBe(0);
    expect(distanceKm(0, 0, 1, 0)).toBeCloseTo(111.19, 1);
    // Gramado → Canela, about 7 km
    expect(distanceKm(-29.3789, -50.8742, -29.3655, -50.8156)).toBeGreaterThan(5);
    expect(distanceKm(-29.3789, -50.8742, -29.3655, -50.8156)).toBeLessThan(7);
  });

  it('writes distances the way people say them', () => {
    expect(formatDistance(0.123)).toBe('120 m');
    expect(formatDistance(1.25)).toBe('1,3 km');
    expect(formatDistance(9.94)).toBe('9,9 km');
    expect(formatDistance(42.6)).toBe('43 km');
  });

  it('compares cities without accents, case or spaces', () => {
    expect(normalize('  São Paulo ')).toBe('sao paulo');
    expect(normalize('GRAMADO')).toBe(normalize('gramado'));
    expect(normalize(null)).toBe('');
    expect(normalize(undefined)).toBe('');
  });

  it('builds the map links and price labels', () => {
    const p = place({ latitude: -8.05, longitude: -34.9 });
    expect(googleMapsUrl(p)).toBe('https://www.google.com/maps/dir/?api=1&destination=-8.05,-34.9');
    expect(wazeUrl(p)).toBe('https://waze.com/ul?ll=-8.05,-34.9&navigate=yes');
    expect(PRICE_LABELS[4]).toBe('$$$$');
  });

  describe('currentPosition', () => {
    const geo = (impl: (ok: PositionCallback, fail: PositionErrorCallback) => void) =>
      Object.defineProperty(navigator, 'geolocation', { configurable: true, value: { getCurrentPosition: impl } });
    afterEach(() => { delete (navigator as unknown as Record<string, unknown>)['geolocation']; });

    it('gives the position', async () => {
      const pos = { coords: { latitude: 1, longitude: 2 } } as GeolocationPosition;
      geo((ok) => ok(pos));
      expect(await currentPosition()).toBe(pos);
    });

    it('explains a denied permission and other failures', async () => {
      geo((_, fail) => fail({ code: 1 } as GeolocationPositionError));
      await expect(currentPosition()).rejects.toThrow('Permissão de localização negada');
      geo((_, fail) => fail({ code: 3 } as GeolocationPositionError));
      await expect(currentPosition()).rejects.toThrow('Não foi possível obter sua localização');
    });

    it('says when the device has no location', async () => {
      await expect(currentPosition()).rejects.toThrow('Este aparelho não oferece localização.');
    });
  });
});

describe('ExploreService', () => {
  const session = { expire: vi.fn() };
  const ui = { showToast: vi.fn() };
  let service: ExploreService;

  beforeEach(async () => {
    forgetToken();
    setOnline(true);
    vi.clearAllMocks();
    await db.clearAll();
    TestBed.configureTestingModule({ providers: [
      { provide: SessionService, useValue: session }, { provide: UiService, useValue: ui }] });
    service = TestBed.inject(ExploreService);
  });
  afterEach(() => vi.unstubAllGlobals());

  it('loads friends places and keeps a copy for offline', async () => {
    fakeServer(() => json([place({ id: 'f', mine: false })]));
    expect(await service.friendPlaces()).toEqual({ items: [place({ id: 'f', mine: false })], stale: false });
    setOnline(false);
    expect(await service.friendPlaces()).toEqual({ items: [place({ id: 'f', mine: false })], stale: true });
  });

  it('falls back to the copy when the server fails, and ends an expired session', async () => {
    fakeServer(() => json({}, 500));
    expect(await service.saved()).toEqual({ items: [], stale: true });
    fakeServer(() => json({}, 401));
    await service.saved();
    expect(session.expire).toHaveBeenCalled();
  });

  it('joins my places (marked as mine) with my friends places', async () => {
    await db.put('places', place({ id: 'm', mine: false }));
    fakeServer(() => json([place({ id: 'f', mine: false })]));
    const r = await service.everything();
    expect(r.items.map((p) => [p.id, p.mine])).toEqual([['m', true], ['f', false]]);
  });

  it('saves to "Quero ir" and updates every copy on the device', async () => {
    const p = place({ id: 'f', mine: false, saved: false });
    await db.cachePut('friendPlaces', [p, place({ id: 'other' })]);
    await db.cachePut('saved', [place({ id: 'old', saved: true })]);
    const calls = fakeServer(() => empty());
    expect(await service.toggleSaved(p)).toBe(true);
    expect(calls[0]).toMatchObject({ method: 'PUT', url: '/api/saved/f' });
    expect((await db.cacheGet<{ id: string; saved?: boolean }[]>('friendPlaces'))?.map((x) => x.saved)).toEqual([true, undefined]);
    expect((await db.cacheGet<{ id: string }[]>('saved'))?.map((x) => x.id)).toEqual(['f', 'old']);
    expect(ui.showToast).toHaveBeenCalledWith('Salvo em "Quero ir".', 'ok');
  });

  it('removes from "Quero ir"', async () => {
    const p = place({ id: 'f', saved: true });
    await db.cachePut('feed', [p]);
    const calls = fakeServer(() => empty());
    expect(await service.toggleSaved(p)).toBe(false);
    expect(calls[0].method).toBe('DELETE');
    expect(await db.cacheGet('saved')).toEqual([]);
    expect((await db.cacheGet<{ saved: boolean }[]>('feed'))?.[0].saved).toBe(false);
  });

  it('explains why it could not save', async () => {
    vi.stubGlobal('fetch', vi.fn(() => Promise.reject(new TypeError('offline'))));
    expect(await service.toggleSaved(place())).toBeNull();
    expect(ui.showToast).toHaveBeenCalledWith('Sem conexão. Salvar em "Quero ir" precisa de internet.', 'error');
    fakeServer(() => json({ error: 'Lugar não encontrado.' }, 404));
    expect(await service.toggleSaved(place())).toBeNull();
    expect(ui.showToast).toHaveBeenLastCalledWith('Lugar não encontrado.', 'error');
    fakeServer(() => json({}, 401));
    expect(await service.toggleSaved(place())).toBeNull();
    expect(session.expire).toHaveBeenCalled();
  });
});
