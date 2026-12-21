// Labels and formatting shared by the screens (PT-BR text, English identifiers).
import { PlaceType } from './models';

export const TYPES: Record<PlaceType, string> = {
  RESTAURANT: 'Restaurante', BAR: 'Bar', CAFE: 'Café', HOTEL: 'Hotel', MUSEUM: 'Museu',
  BEACH: 'Praia', PARK: 'Parque', ATTRACTION: 'Atração', SHOPPING: 'Compras', OTHER: 'Outro',
};
export const TYPE_ENTRIES = Object.entries(TYPES) as [PlaceType, string][];
export const RATING_LABELS = ['', 'Ruim', 'Fraco', 'Ok', 'Bom', 'Excelente'];
const MONTHS = ['jan', 'fev', 'mar', 'abr', 'mai', 'jun', 'jul', 'ago', 'set', 'out', 'nov', 'dez'];
export const MAX_PHOTOS = 5;

export function formatDate(iso: string): string {
  const [y, m, d] = iso.split('-');
  return `${Number(d)} ${MONTHS[Number(m) - 1]} ${y}`;
}

/** Date and time of a moment, short and in local time: "hoje às 14:35", "ontem às 9:05", "12 jan às 18:20". */
export function formatDateTime(iso: string, now = new Date()): string {
  const d = new Date(iso);
  if (Number.isNaN(d.getTime())) return '';
  const time = `${d.getHours()}:${String(d.getMinutes()).padStart(2, '0')}`;
  const day = (x: Date) => new Date(x.getFullYear(), x.getMonth(), x.getDate()).getTime();
  const days = Math.round((day(now) - day(d)) / 86400000);
  if (days === 0) return `hoje às ${time}`;
  if (days === 1) return `ontem às ${time}`;
  const date = `${d.getDate()} ${MONTHS[d.getMonth()]}`;
  return d.getFullYear() === now.getFullYear() ? `${date} às ${time}` : `${date} ${d.getFullYear()} às ${time}`;
}

/** A moment after a verb: "hoje às 14:35", "ontem às 9:05", "em 12 jan às 18:20". */
export function formatMoment(iso: string, now = new Date()): string {
  const text = formatDateTime(iso, now);
  return !text || /^(hoje|ontem) /.test(text) ? text : `em ${text}`;
}

/** Full date and time, for the tooltip: "20/12/2026 14:35". */
export const fullDateTime = (iso: string) =>
  new Date(iso).toLocaleString('pt-BR', { dateStyle: 'short', timeStyle: 'short' });

export function localToday(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/** First letter or digit of a display name, so a name starting with a symbol still gets a readable initial. */
export function initial(name: string | null | undefined): string {
  return ((name || '').match(/[\p{L}\p{N}]/u)?.[0] || '?').toLocaleUpperCase('pt-BR');
}

export const plural = (n: number, one: string, many: string) => (n === 1 ? `1 ${one}` : `${n} ${many}`);

/**
 * Crops the centre square of a photo and shrinks it to {@code size} px, as JPEG. Drawing on a canvas also drops the
 * file's metadata (EXIF, including where it was taken).
 */
export function squareAvatar(file: File, size = 512): Promise<Blob> {
  return new Promise((resolve, reject) => {
    const img = new Image();
    const url = URL.createObjectURL(file);
    img.onload = () => {
      const side = Math.min(img.naturalWidth, img.naturalHeight);
      const out = Math.min(size, side);
      const canvas = document.createElement('canvas');
      canvas.width = canvas.height = out;
      canvas.getContext('2d')!.drawImage(img, (img.naturalWidth - side) / 2, (img.naturalHeight - side) / 2,
        side, side, 0, 0, out, out);
      URL.revokeObjectURL(url);
      canvas.toBlob((b) => (b ? resolve(b) : reject(new Error('Falha ao processar a foto.'))), 'image/jpeg', 0.85);
    };
    img.onerror = () => {
      URL.revokeObjectURL(url);
      reject(new Error('Não foi possível ler essa imagem.'));
    };
    img.src = url;
  });
}

/** Shrinks a photo on the phone to ~1600 px on the longest side, as JPEG. */
export function shrinkPhoto(file: File, maxSide = 1600): Promise<Blob> {
  return new Promise((resolve, reject) => {
    const img = new Image();
    const url = URL.createObjectURL(file);
    img.onload = () => {
      const scale = Math.min(1, maxSide / Math.max(img.naturalWidth, img.naturalHeight));
      const canvas = document.createElement('canvas');
      canvas.width = Math.round(img.naturalWidth * scale);
      canvas.height = Math.round(img.naturalHeight * scale);
      canvas.getContext('2d')!.drawImage(img, 0, 0, canvas.width, canvas.height);
      URL.revokeObjectURL(url);
      canvas.toBlob((b) => (b ? resolve(b) : reject(new Error('Falha ao processar a foto.'))), 'image/jpeg', 0.8);
    };
    img.onerror = () => {
      URL.revokeObjectURL(url);
      reject(new Error('Não foi possível ler essa imagem.'));
    };
    img.src = url;
  });
}
