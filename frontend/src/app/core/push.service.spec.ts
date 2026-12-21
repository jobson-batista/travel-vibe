import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { forgetToken } from './api';
import { Me } from './models';
import { forgetPushSubscription } from './push';
import { PushService } from './push.service';
import { SessionService } from './session.service';
import { empty, fakeServer, json, setOnline } from '../../testing/helpers';

const ana: Me = { id: 'u1', name: 'Ana', username: 'ana', email: 'ana@x.com' };
const KEY_BYTES = Uint8Array.from({ length: 65 }, (_, i) => (i === 0 ? 4 : i));
const toB64Url = (b: Uint8Array) => btoa(String.fromCharCode(...b)).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
const KEY = toB64Url(KEY_BYTES);
const ENDPOINT = 'https://fcm.googleapis.com/fcm/send/abc';

class FakeSubscription {
  readonly options: { applicationServerKey: ArrayBuffer };
  readonly unsubscribe = vi.fn(async () => { manager.sub = null; return true; });
  constructor(readonly endpoint: string, key: Uint8Array) {
    this.options = { applicationServerKey: key.slice().buffer };
  }
  toJSON() { return { endpoint: this.endpoint, keys: { p256dh: 'P256', auth: 'AUTH' } }; }
}

const manager = {
  sub: null as FakeSubscription | null,
  subscribe: vi.fn(async (o: { applicationServerKey: Uint8Array }) =>
    (manager.sub = new FakeSubscription(ENDPOINT, o.applicationServerKey))),
  getSubscription: async () => manager.sub,
};
const notification = { permission: 'default' as NotificationPermission, requestPermission: vi.fn() };
const userAgent = vi.spyOn(navigator, 'userAgent', 'get');

function installPush(): void {
  const reg = { pushManager: manager };
  Object.defineProperty(navigator, 'serviceWorker', { configurable: true,
    value: { getRegistration: async () => reg, ready: Promise.resolve(reg) } });
  vi.stubGlobal('PushManager', class {});
  vi.stubGlobal('Notification', notification);
}

describe('PushService', () => {
  const me = signal<Me | null>(null);
  let push: PushService;

  beforeEach(() => {
    forgetToken();
    setOnline(true);
    manager.sub = null;
    manager.subscribe.mockClear();
    notification.permission = 'default';
    notification.requestPermission.mockImplementation(async () => (notification.permission = 'granted'));
    userAgent.mockReturnValue('Mozilla/5.0 (Linux; Android 15) Chrome/140');
    installPush();
    me.set(null);
    TestBed.configureTestingModule({ providers: [{ provide: SessionService, useValue: { me } }] });
    push = TestBed.inject(PushService);
  });
  afterEach(() => {
    vi.unstubAllGlobals();
    delete (navigator as { serviceWorker?: unknown }).serviceWorker;
  });

  it('turns on: asks permission, subscribes with the server key and saves the device', async () => {
    const calls = fakeServer((c) => (c.url === '/api/push/key' ? json({ publicKey: KEY }) : empty()));
    await push.refresh();
    expect(push.state()).toBe('off');
    expect(await push.enable()).toBeNull();
    expect(push.state()).toBe('on');
    expect(notification.requestPermission).toHaveBeenCalled();
    expect([...manager.subscribe.mock.calls[0][0].applicationServerKey]).toEqual([...KEY_BYTES]);
    expect(calls.at(-1)).toMatchObject({ method: 'PUT', url: '/api/push/subscription',
      body: { endpoint: ENDPOINT, keys: { p256dh: 'P256', auth: 'AUTH' } } });
  });

  it('undoes the subscription when the server refuses it, and respects a refused permission', async () => {
    fakeServer((c) => (c.url === '/api/push/key' ? json({ publicKey: KEY })
      : json({ error: 'Este navegador não pode receber notificações do app.' }, 400)));
    await push.refresh();
    expect(await push.enable()).toBe('Este navegador não pode receber notificações do app.');
    expect(push.state()).toBe('off');
    expect(manager.sub).toBeNull();

    notification.requestPermission.mockImplementation(async () => (notification.permission = 'denied'));
    expect(await push.enable()).toBeNull();
    expect(push.state()).toBe('denied');
  });

  it('turns off on the server and in the browser', async () => {
    const calls = fakeServer((c) => (c.url === '/api/push/key' ? json({ publicKey: KEY }) : empty()));
    await push.refresh();
    await push.enable();
    expect(await push.disable()).toBeNull();
    expect(push.state()).toBe('off');
    expect(manager.sub).toBeNull();
    expect(calls.at(-1)).toMatchObject({ method: 'POST', url: '/api/push/unsubscribe', body: { endpoint: ENDPOINT } });
  });

  it('keeps it on when turning off fails', async () => {
    fakeServer((c) => (c.url === '/api/push/key' ? json({ publicKey: KEY })
      : c.method === 'PUT' ? empty() : json({ error: 'Falhou.' }, 500)));
    await push.refresh();
    await push.enable();
    expect(await push.disable()).toBe('Falhou.');
    expect(push.state()).toBe('on');
  });

  it('after a sign-in, links an existing subscription to the account; a new server key replaces it', async () => {
    notification.permission = 'granted';
    manager.sub = new FakeSubscription(ENDPOINT, KEY_BYTES);
    const calls = fakeServer((c) => (c.url === '/api/push/key' ? json({ publicKey: KEY }) : empty()));
    me.set(ana);
    TestBed.tick();
    await vi.waitFor(() => expect(push.state()).toBe('on'));
    expect(calls.at(-1)).toMatchObject({ method: 'PUT', url: '/api/push/subscription' });

    const old = new FakeSubscription(ENDPOINT, new Uint8Array(65));
    manager.sub = old;
    await push.refresh();
    expect(old.unsubscribe).toHaveBeenCalled();
    expect(push.state()).toBe('off');
  });

  it('says when the server or the browser cannot do it', async () => {
    fakeServer(() => json({ publicKey: null }));
    await push.refresh();
    expect(push.state()).toBe('unavailable');
    expect(await push.enable()).toBeNull();

    notification.permission = 'denied';
    await push.refresh();
    expect(push.state()).toBe('denied');

    vi.unstubAllGlobals();
    await push.refresh();
    expect(push.state()).toBe('unsupported');
    userAgent.mockReturnValue('Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X)');
    await push.refresh();
    expect(push.state()).toBe('install');
  });

  it('offline, shows what the device knows', async () => {
    fakeServer(() => { throw new TypeError('offline'); });
    notification.permission = 'granted';
    manager.sub = new FakeSubscription(ENDPOINT, KEY_BYTES);
    await push.refresh();
    expect(push.state()).toBe('on');
    manager.sub = null;
    await push.refresh();
    expect(push.state()).toBe('off');
    expect(await push.enable()).toBe('Sem conexão. Tente de novo quando estiver online.');
  });

  it('on sign-out the device stops notifying the account', async () => {
    const calls = fakeServer(() => empty());
    await forgetPushSubscription(); // nothing to undo
    expect(calls).toHaveLength(0);
    const sub = new FakeSubscription(ENDPOINT, KEY_BYTES);
    manager.sub = sub;
    await forgetPushSubscription();
    expect(calls).toMatchObject([{ method: 'POST', url: '/api/push/unsubscribe', body: { endpoint: ENDPOINT } }]);
    expect(sub.unsubscribe).toHaveBeenCalled();
  });
});
