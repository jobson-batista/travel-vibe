import { api } from './api';
import * as db from './db';
import { TYPES } from './format';
import { Recap } from './models';

/** One shareable card: the same content is shown on the screen and drawn into the image. */
export interface RecapCard {
  key: 'year' | 'places' | 'best' | 'company' | 'achievements';
  heading: string;
  stats?: { value: string; label: string }[];
  lines?: string[];
  /** Photo of the best place, when it has one. */
  photo?: string | null;
}

const MAX_ACHIEVEMENTS = 6;

/** The year the app offers: the current one, or the one just ended while it is still January. */
export function recapYear(now = new Date()): number {
  return now.getMonth() === 0 ? now.getFullYear() - 1 : now.getFullYear();
}

export const plural = (n: number, one: string, many: string) => `${n} ${n === 1 ? one : many}`;
const word = (n: number, one: string, many: string) => (n === 1 ? one : many);

/** Only what the data says: no distance, no ranking against other people. */
export function recapCards(r: Recap): RecapCard[] {
  const cards: RecapCard[] = [{
    key: 'year',
    heading: `Seu ${r.year} na estrada`,
    stats: [
      { value: String(r.places), label: word(r.places, 'lugar', 'lugares') },
      { value: String(r.cities), label: word(r.cities, 'cidade', 'cidades') },
      { value: String(r.trips), label: word(r.trips, 'viagem', 'viagens') },
    ],
  }];
  if (r.topCities.length || r.favoriteType) {
    const lines = r.topCities.map((c) => `${c.name}, ${plural(c.places, 'lugar', 'lugares')}`);
    if (r.favoriteType) {
      lines.push(`Tipo favorito: ${TYPES[r.favoriteType.type].toLowerCase()}, ${plural(r.favoriteType.places, 'lugar', 'lugares')}`);
    }
    cards.push({ key: 'places', heading: 'Onde você mais parou', lines });
  }
  if (r.bestPlace) {
    const b = r.bestPlace;
    cards.push({
      key: 'best', heading: 'O melhor do ano',
      lines: [b.name, b.city ? `${TYPES[b.type]} em ${b.city}` : TYPES[b.type], '★'.repeat(b.rating) + '☆'.repeat(5 - b.rating)],
      photo: b.photoId ? `/api/photos/${b.photoId}` : null,
    });
  }
  if (r.travelFriend) {
    cards.push({
      key: 'company', heading: 'Companhia de estrada',
      lines: [r.travelFriend.name, `${plural(r.travelFriend.trips, 'viagem', 'viagens')} juntos em ${r.year}`],
    });
  }
  if (r.achievements.length) {
    const shown = r.achievements.slice(0, MAX_ACHIEVEMENTS).map((a) => a.title);
    const more = r.achievements.length - shown.length;
    cards.push({
      key: 'achievements', heading: `Conquistas de ${r.year}`,
      lines: more > 0 ? [...shown, `e mais ${more}`] : shown,
    });
  }
  return cards;
}

/** The server's copy when online; the last copy on the device otherwise. Null when there is neither. */
export async function loadRecap(year: number): Promise<{ recap: Recap; offline: boolean } | null> {
  const key = `recap-${year}`;
  if (navigator.onLine) {
    try {
      const recap = await api.get<Recap>(`/api/me/recap?year=${year}`);
      await db.cachePut(key, recap);
      return { recap, offline: false };
    } catch { /* fall back to the copy on the device */ }
  }
  const cached = await db.cacheGet<Recap>(key);
  return cached ? { recap: cached, offline: true } : null;
}

/**
 * Hands the image to the phone's share sheet, or downloads it where sharing files is not supported.
 * Nothing is posted anywhere by the app: the user picks where it goes.
 */
export async function shareImage(blob: Blob, filename: string, title: string): Promise<'shared' | 'downloaded' | 'cancelled'> {
  const file = new File([blob], filename, { type: blob.type || 'image/png' });
  if (navigator.canShare?.({ files: [file] })) {
    try {
      await navigator.share({ files: [file], title });
      return 'shared';
    } catch (e) {
      if ((e as Error).name === 'AbortError') return 'cancelled';
    }
  }
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = filename;
  a.click();
  setTimeout(() => URL.revokeObjectURL(url), 10_000);
  return 'downloaded';
}
