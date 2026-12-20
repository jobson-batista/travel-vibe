// Local storage (IndexedDB): mirror of my places, photos not yet uploaded,
// queue of operations to sync and a small cache (user, feed, friends). Never credentials.
import { LocalPhoto, Place, QueueOp } from './models';

const NAME = 'travel-vibe';
// Version 2 renamed every store to English; the old stores are dropped (the data is on the server).
const VERSION = 2;
const STORES = ['places', 'photos', 'queue', 'cache'] as const;
type StoreName = (typeof STORES)[number];
type Stores = Record<StoreName, IDBObjectStore>;
let connection: Promise<IDBDatabase> | undefined;

function open(): Promise<IDBDatabase> {
  connection ??= new Promise((resolve, reject) => {
    const r = indexedDB.open(NAME, VERSION);
    r.onupgradeneeded = () => {
      const d = r.result;
      [...d.objectStoreNames].forEach((n) => d.deleteObjectStore(n));
      d.createObjectStore('places', { keyPath: 'id' });
      d.createObjectStore('photos', { keyPath: 'id' }).createIndex('placeId', 'placeId');
      d.createObjectStore('queue', { keyPath: 'seq', autoIncrement: true });
      d.createObjectStore('cache', { keyPath: 'key' });
    };
    r.onsuccess = () => resolve(r.result);
    r.onerror = () => reject(r.error);
  });
  return connection;
}

const promise = <T>(req: IDBRequest<T>) => new Promise<T>((resolve, reject) => {
  req.onsuccess = () => resolve(req.result);
  req.onerror = () => reject(req.error);
});

const complete = (tx: IDBTransaction) => new Promise<void>((resolve, reject) => {
  tx.oncomplete = () => resolve();
  tx.onerror = () => reject(tx.error);
  tx.onabort = () => reject(tx.error);
});

async function transaction<T>(stores: StoreName | StoreName[], mode: IDBTransactionMode,
                              body: (s: Stores) => Promise<T> | T): Promise<T> {
  const d = await open();
  const names = ([] as StoreName[]).concat(stores);
  const tx = d.transaction(names, mode);
  const s = Object.fromEntries(names.map((n) => [n, tx.objectStore(n)])) as Stores;
  const result = await body(s);
  await complete(tx);
  return result;
}

export const all = <T>(store: StoreName) => transaction(store, 'readonly', (s) => promise(s[store].getAll() as IDBRequest<T[]>));
export const get = <T>(store: StoreName, key: IDBValidKey) =>
  transaction(store, 'readonly', (s) => promise(s[store].get(key) as IDBRequest<T | undefined>));
export const put = (store: StoreName, value: unknown) => transaction(store, 'readwrite', (s) => promise(s[store].put(value)));

export async function cacheGet<T>(key: string): Promise<T | undefined> {
  const v = await get<{ key: string; value: T }>('cache', key);
  return v ? v.value : undefined;
}

export const cachePut = (key: string, value: unknown) => put('cache', { key, value });

export const clearAll = () => transaction([...STORES], 'readwrite', (s) => Promise.all(STORES.map((n) => promise(s[n].clear()))));

export const placePhotos = (placeId: string) =>
  transaction('photos', 'readonly', (s) => promise(s.photos.index('placeId').getAll(placeId) as IDBRequest<LocalPhoto[]>));

export const myPlaces = () => all<Place>('places');
export const myPlace = (id: string) => get<Place>('places', id);
export const localPhoto = (id: string) => get<LocalPhoto>('photos', id);
export const fullQueue = () => all<QueueOp>('queue');

export function firstOp(): Promise<QueueOp | null> {
  return transaction('queue', 'readonly', async (s) => {
    const cursor = await promise(s.queue.openCursor());
    return cursor ? (cursor.value as QueueOp) : null;
  });
}

export const removeOp = (seq: number) => transaction('queue', 'readwrite', (s) => promise(s.queue.delete(seq)));

/** Ids of places with an operation not yet sent. */
export async function pendingIds(): Promise<Set<string>> {
  return new Set((await fullQueue()).map((op) => op.placeId));
}

/** Saves the place locally and queues the upload (place, new photos, removed photos) in one transaction. */
export function savePlaceLocal(place: Place, newPhotos: LocalPhoto[] = [], deletedPhotos: string[] = []) {
  return transaction(['places', 'photos', 'queue'], 'readwrite', async (s) => {
    s.places.put(place);
    const queue = (await promise(s.queue.getAll())) as QueueOp[];
    if (!queue.some((op) => op.type === 'savePlace' && op.placeId === place.id)) {
      s.queue.add({ type: 'savePlace', placeId: place.id });
    }
    for (const p of newPhotos) {
      s.photos.put(p);
      s.queue.add({ type: 'uploadPhoto', photoId: p.id, placeId: place.id });
    }
    for (const photoId of deletedPhotos) {
      s.queue.add({ type: 'deletePhoto', photoId, placeId: place.id });
    }
  });
}

/** Removes a photo not yet uploaded (and its upload operation). */
export function removePendingPhoto(photoId: string) {
  return transaction(['photos', 'queue'], 'readwrite', async (s) => {
    s.photos.delete(photoId);
    const queue = (await promise(s.queue.getAll())) as QueueOp[];
    queue.filter((op) => 'photoId' in op && op.photoId === photoId).forEach((op) => s.queue.delete(op.seq!));
  });
}

/** Deletes the place locally (photos and pending operations too) and queues the deletion on the server. */
export function deletePlaceLocal(placeId: string) {
  return transaction(['places', 'photos', 'queue'], 'readwrite', async (s) => {
    s.places.delete(placeId);
    const photoKeys = await promise(s.photos.index('placeId').getAllKeys(placeId));
    photoKeys.forEach((k) => s.photos.delete(k));
    const queue = (await promise(s.queue.getAll())) as QueueOp[];
    queue.filter((op) => op.placeId === placeId).forEach((op) => s.queue.delete(op.seq!));
    s.queue.add({ type: 'deletePlace', placeId });
  });
}

/** After the upload: deletes the local copy of the photo and records its id on the place. */
export function photoUploaded(photoId: string, placeId: string) {
  return transaction(['places', 'photos'], 'readwrite', async (s) => {
    s.photos.delete(photoId);
    const place = (await promise(s.places.get(placeId))) as Place | undefined;
    if (place && !place.photos.includes(photoId)) {
      place.photos.push(photoId);
      s.places.put(place);
    }
  });
}

/** Replaces the local mirror with the server list, keeping places that have changes not yet sent. */
export function replaceMyPlaces(list: Place[]) {
  return transaction(['places', 'queue'], 'readwrite', async (s) => {
    const queue = (await promise(s.queue.getAll())) as QueueOp[];
    const pending = new Set(queue.map((op) => op.placeId));
    const fromServer = new Set(list.map((x) => x.id));
    const local = (await promise(s.places.getAllKeys())) as string[];
    local.filter((id) => !fromServer.has(id) && !pending.has(id)).forEach((id) => s.places.delete(id));
    list.filter((x) => !pending.has(x.id)).forEach((x) => s.places.put(x));
  });
}
