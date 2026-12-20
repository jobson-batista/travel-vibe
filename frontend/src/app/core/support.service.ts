import { Injectable } from '@angular/core';
import { api } from './api';
import { buildVersion } from './build-info';
import * as db from './db';

export type SupportCategory = 'QUESTION' | 'PROBLEM' | 'SUGGESTION';

export interface SupportDraft {
  category: SupportCategory;
  message: string;
}

export const SUPPORT_MIN_LENGTH = 10;
export const SUPPORT_MAX_LENGTH = 2000;
const DRAFT_KEY = 'support-draft';

/**
 * The "Fale com a gente" form of the Help screen. The draft stays on the device (IndexedDB, cleared on sign-out),
 * so a message written without signal is not lost; it is sent only when the user taps send again.
 */
@Injectable({ providedIn: 'root' })
export class SupportService {
  async loadDraft(): Promise<SupportDraft | undefined> {
    return (await db.cacheGet<SupportDraft | null>(DRAFT_KEY)) ?? undefined;
  }

  async saveDraft(draft: SupportDraft): Promise<void> {
    if (draft.message.trim()) await db.cachePut(DRAFT_KEY, draft);
    else await this.clearDraft();
  }

  clearDraft(): Promise<unknown> {
    return db.cachePut(DRAFT_KEY, null);
  }

  /** Sends the message with the app version; the draft is cleared only when the server saved it. */
  async send(draft: SupportDraft): Promise<void> {
    await api.post('/api/support-messages', {
      category: draft.category,
      message: draft.message.trim(),
      appVersion: buildVersion,
    });
    await this.clearDraft();
  }
}
