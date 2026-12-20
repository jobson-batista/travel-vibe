// Runs before every test file: an in-memory IndexedDB (jsdom has none), so the offline store is tested for real.
import 'fake-indexeddb/auto';

// Browsers keep a Blob as a Blob inside IndexedDB; Node's structuredClone does not know jsdom's Blob and turns it
// into a plain object. This clone keeps Blobs (immutable, so sharing them is safe) and copies everything else.
const nativeClone = globalThis.structuredClone;
function cloneKeepingBlobs<T>(value: T): T {
  if (value instanceof Blob) return value;
  if (Array.isArray(value)) return value.map(cloneKeepingBlobs) as T;
  if (value && typeof value === 'object' && Object.getPrototypeOf(value) === Object.prototype) {
    return Object.fromEntries(Object.entries(value).map(([k, v]) => [k, cloneKeepingBlobs(v)])) as T;
  }
  return nativeClone(value);
}
globalThis.structuredClone = cloneKeepingBlobs as typeof structuredClone;
