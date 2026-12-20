// Test helpers: a fake server behind fetch, sample data and the online/offline switch.
import { vi } from 'vitest';
import { Place } from '../app/core/models';

export interface Call {
  method: string;
  url: string;
  headers: Record<string, string>;
  body: unknown;
}

type Handler = (call: Call) => Response | Promise<Response>;

export const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), { status, headers: { 'content-type': 'application/json' } });

export const empty = (status = 204) => new Response(null, { status });

/**
 * Replaces fetch with a fake server. /api/csrf always answers a token; every other request goes to {@code handler}.
 * Returns the list of calls (without the CSRF ones) to assert on.
 */
export function fakeServer(handler: Handler = () => empty()): Call[] {
  const calls: Call[] = [];
  let token = 0;
  vi.stubGlobal('fetch', vi.fn(async (url: string, init: RequestInit = {}) => {
    if (url === '/api/csrf') return json({ token: `token-${++token}` });
    const call: Call = {
      method: init.method ?? 'GET',
      url,
      headers: (init.headers ?? {}) as Record<string, string>,
      body: typeof init.body === 'string' ? JSON.parse(init.body) : init.body,
    };
    calls.push(call);
    return handler(call);
  }));
  return calls;
}

export function setOnline(online: boolean): void {
  Object.defineProperty(navigator, 'onLine', { configurable: true, get: () => online });
}

export function place(overrides: Partial<Place> = {}): Place {
  return {
    id: 'p1', name: 'Cantina', type: 'RESTAURANT', latitude: -29.37, longitude: -50.87, address: null,
    city: 'Gramado', rating: 5, comment: null, visitedOn: '2026-01-10', updatedAt: '2026-01-10T10:00:00Z',
    mine: true, photos: [], ...overrides,
  };
}

/** Lets pending promises and IndexedDB callbacks run. */
export const flush = () => new Promise((resolve) => setTimeout(resolve, 0));
