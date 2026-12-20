import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { api, ApiError, forgetToken } from './api';
import { empty, fakeServer, json } from '../../testing/helpers';

describe('api', () => {
  beforeEach(() => forgetToken());
  afterEach(() => vi.unstubAllGlobals());

  it('reads JSON with GET and sends no CSRF token', async () => {
    const calls = fakeServer(() => json({ ok: 1 }));
    expect(await api.get('/api/me')).toEqual({ ok: 1 });
    expect(calls[0].headers['X-XSRF-TOKEN']).toBeUndefined();
    expect(fetch).not.toHaveBeenCalledWith('/api/csrf', expect.anything());
  });

  it('sends JSON and the CSRF token on changes, fetching the token once', async () => {
    const calls = fakeServer(() => json({ id: 'x' }, 201));
    await api.post('/api/trips', { name: 'A' });
    await api.put('/api/trips/1', { name: 'B' });
    expect(calls[0]).toMatchObject({ method: 'POST', body: { name: 'A' },
      headers: { 'X-XSRF-TOKEN': 'token-1', 'Content-Type': 'application/json' } });
    expect(calls[1].headers['X-XSRF-TOKEN']).toBe('token-1');
    expect(await api.post('/api/x')).toEqual({ id: 'x' }); // empty body becomes {}
    expect(calls[2].body).toEqual({});
  });

  it('sends files as they are, letting the browser set the content type', async () => {
    const calls = fakeServer(() => empty(201));
    const form = new FormData();
    await api.put('/api/me/avatar', form);
    expect(calls[0].body).toBe(form);
    expect(calls[0].headers['Content-Type']).toBeUndefined();
  });

  it('retries once with a new token when the old one is refused', async () => {
    let first = true;
    const calls = fakeServer(() => (first ? ((first = false), json({}, 403)) : json({ done: true })));
    expect(await api.delete('/api/places/1')).toEqual({ done: true });
    expect(calls.map((c) => c.headers['X-XSRF-TOKEN'])).toEqual(['token-1', 'token-2']);
  });

  it('gives up after the second 403', async () => {
    const calls = fakeServer(() => json({ error: 'Proibido.' }, 403));
    await expect(api.delete('/api/places/1')).rejects.toMatchObject({ status: 403, message: 'Proibido.' });
    expect(calls).toHaveLength(2);
  });

  it('uses the server message, or a default one when the body is not JSON', async () => {
    fakeServer(() => json({ error: 'Escreva o comentário.' }, 400));
    await expect(api.get('/a')).rejects.toMatchObject({ status: 400, message: 'Escreva o comentário.', offline: false });
    fakeServer(() => new Response('<html>', { status: 502 }));
    await expect(api.get('/a')).rejects.toMatchObject({ status: 502, message: 'Algo deu errado. Tente de novo.' });
    fakeServer(() => json({}, 500));
    await expect(api.get('/a')).rejects.toMatchObject({ message: 'Algo deu errado. Tente de novo.' });
  });

  it('marks a network failure as offline', async () => {
    vi.stubGlobal('fetch', vi.fn(() => Promise.reject(new TypeError('Failed to fetch'))));
    const e = await api.get('/a').catch((x) => x);
    expect(e).toBeInstanceOf(ApiError);
    expect(e).toMatchObject({ status: 0, offline: true });
    await expect(api.post('/a', {})).rejects.toMatchObject({ offline: true }); // the token request fails too
  });

  it('reports a server that does not hand out a token', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => json({}, 503)));
    await expect(api.post('/a', {})).rejects.toMatchObject({ status: 503, message: 'Não foi possível falar com o servidor.' });
  });

  it('returns null for an empty or non-JSON success', async () => {
    fakeServer(() => empty(204));
    expect(await api.delete('/a')).toBeNull();
    fakeServer(() => new Response('ok', { status: 200, headers: { 'content-type': 'text/plain' } }));
    expect(await api.get('/a')).toBeNull();
    fakeServer(() => new Response('ok', { status: 200 }));
    expect(await api.get('/a')).toBeNull();
  });
});
