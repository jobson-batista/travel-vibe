import { api } from './api';
import { ReceivedThanks, ThanksState } from './models';

const NONE: ThanksState = { canThank: false, thanked: false };

/** Offline or on error, the button just does not show. */
export async function thanksState(placeId: string): Promise<ThanksState> {
  if (!navigator.onLine) return NONE;
  try {
    return await api.get<ThanksState>(`/api/places/${placeId}/thanks`);
  } catch {
    return NONE;
  }
}

export const sendThanks = (placeId: string) => api.post<void>(`/api/places/${placeId}/thanks`, {});

/** The thanks the user received; empty offline or on error (the section just hides). */
export async function receivedThanks(): Promise<ReceivedThanks[]> {
  if (!navigator.onLine) return [];
  try {
    return await api.get<ReceivedThanks[]>('/api/me/thanks');
  } catch {
    return [];
  }
}

export const markThanksSeen = () => api.put<void>('/api/me/thanks/seen', {}).catch(() => undefined);

/** What the friend did with the tip, as the owner reads it. */
export function reasonText(r: ReceivedThanks['reason']): string {
  return r === 'REFERRAL' ? 'Foi por indicação sua.' : r === 'RECOMMENDED' ? 'Recomendou a outra pessoa.' : 'Guardou no "Quero ir".';
}
