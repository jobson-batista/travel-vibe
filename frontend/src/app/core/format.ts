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

export function localToday(): string {
  const d = new Date();
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

/** First letter or digit of a display name, so a name starting with a symbol still gets a readable initial. */
export function initial(name: string | null | undefined): string {
  return ((name || '').match(/[\p{L}\p{N}]/u)?.[0] || '?').toLocaleUpperCase('pt-BR');
}

export const plural = (n: number, one: string, many: string) => (n === 1 ? `1 ${one}` : `${n} ${many}`);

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
