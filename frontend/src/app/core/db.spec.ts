import { beforeEach, describe, expect, it } from 'vitest';
import * as db from './db';
import { place } from '../../testing/helpers';

const photo = (id: string, placeId = 'p1') => ({ id, placeId, blob: new Blob([id]) });
const ops = async () => (await db.fullQueue()).map(({ seq, ...op }) => op);

describe('db (offline store)', () => {
  beforeEach(() => db.clearAll());

  it('keeps a small cache by key', async () => {
    expect(await db.cacheGet('feed')).toBeUndefined();
    await db.cachePut('feed', [1, 2]);
    expect(await db.cacheGet('feed')).toEqual([1, 2]);
  });

  it('saves a place and queues it once, plus each new and removed photo', async () => {
    await db.savePlaceLocal(place(), [photo('f1')], ['old']);
    await db.savePlaceLocal(place({ name: 'Cantina 2' }), [photo('f2')]);
    expect((await db.myPlace('p1'))?.name).toBe('Cantina 2');
    expect(await ops()).toEqual([
      { type: 'savePlace', placeId: 'p1' },
      { type: 'uploadPhoto', photoId: 'f1', placeId: 'p1' },
      { type: 'deletePhoto', photoId: 'old', placeId: 'p1' },
      { type: 'uploadPhoto', photoId: 'f2', placeId: 'p1' },
    ]);
    expect((await db.placePhotos('p1')).map((p) => p.id).sort()).toEqual(['f1', 'f2']);
    expect(await db.pendingIds()).toEqual(new Set(['p1']));
    expect((await db.firstOp())?.type).toBe('savePlace');
  });

  it('removes a photo not yet sent, with its upload', async () => {
    await db.savePlaceLocal(place(), [photo('f1'), photo('f2')]);
    await db.removePendingPhoto('f1');
    expect(await db.localPhoto('f1')).toBeUndefined();
    expect(await ops()).toEqual([{ type: 'savePlace', placeId: 'p1' }, { type: 'uploadPhoto', photoId: 'f2', placeId: 'p1' }]);
  });

  it('deletes a place with its photos and pending work, and queues the deletion', async () => {
    await db.savePlaceLocal(place(), [photo('f1')]);
    await db.savePlaceLocal(place({ id: 'p2' }));
    await db.deletePlaceLocal('p1');
    expect(await db.myPlace('p1')).toBeUndefined();
    expect(await db.placePhotos('p1')).toEqual([]);
    expect(await ops()).toEqual([{ type: 'savePlace', placeId: 'p2' }, { type: 'deletePlace', placeId: 'p1' }]);
  });

  it('records an uploaded photo on the place once and drops the local copy', async () => {
    await db.savePlaceLocal(place(), [photo('f1')]);
    await db.photoUploaded('f1', 'p1');
    await db.photoUploaded('f1', 'p1');
    expect((await db.myPlace('p1'))?.photos).toEqual(['f1']);
    expect(await db.localPhoto('f1')).toBeUndefined();
    await db.photoUploaded('f9', 'gone'); // place deleted meanwhile: nothing to do
  });

  it('mirrors the server list but keeps places with changes not yet sent', async () => {
    await db.put('places', place({ id: 'gone' }));
    await db.put('places', place({ id: 'kept' }));
    await db.savePlaceLocal(place({ id: 'editing', name: 'Local' }));
    await db.replaceMyPlaces([place({ id: 'new' }), place({ id: 'editing', name: 'Server' }), place({ id: 'kept', name: 'Novo' })]);
    const all = await db.myPlaces();
    expect(all.map((p) => p.id).sort()).toEqual(['editing', 'kept', 'new']);
    expect((await db.myPlace('editing'))?.name).toBe('Local');
    expect((await db.myPlace('kept'))?.name).toBe('Novo');
  });

  it('empties everything', async () => {
    await db.savePlaceLocal(place(), [photo('f1')]);
    await db.cachePut('me', { id: 'u' });
    await db.removeOp((await db.firstOp())!.seq!);
    await db.clearAll();
    expect(await db.myPlaces()).toEqual([]);
    expect(await db.fullQueue()).toEqual([]);
    expect(await db.cacheGet('me')).toBeUndefined();
    expect(await db.firstOp()).toBeNull();
  });
});
