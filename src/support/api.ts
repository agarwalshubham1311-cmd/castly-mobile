import type { createApiTransport } from '../backend/api';
export interface SupportCase { id: string; status: string; created_at: string; updated_at: string; unread?: boolean }
export interface SupportMessage { id: string; case_id: string; author: 'you' | 'support' | 'owner'; body: string; created_at: string; redacted: boolean }
export interface SupportHistory { items: SupportMessage[]; has_more: boolean; next_before_at: string | null; next_before_id: string | null }
export interface SupportPrivacyRequest { id: string; kind: 'REDACT_CASE_CONTENT' | 'ACCESS_REVIEW'; created_at: string; approved: boolean | null; completed_at: string | null }
export function createSupportServices(request: ReturnType<typeof createApiTransport>) {
  const scope = (actor: string) => ({ expectedSubject: actor });
  return {
    configuration: (actor: string) => request<{ enabled: boolean }>('support/configuration', 'GET', undefined, scope(actor)),
    cases: (actor: string, after?: string) => request<{ items: SupportCase[]; next_after: string | null }>(`support/cases${after ? '?after=' + encodeURIComponent(after) : ''}`, 'GET', undefined, scope(actor)),
    detail: (actor: string, id: string) => request<SupportCase>(`support/cases/${encodeURIComponent(id)}`, 'GET', undefined, scope(actor)),
    messages: (actor: string, id: string, before?: { at: string; id: string }) => request<SupportHistory>(`support/cases/${encodeURIComponent(id)}/messages${before ? '?' + new URLSearchParams({ before_at: before.at, before_id: before.id }) : ''}`, 'GET', undefined, scope(actor)),
    reply: (actor: string, id: string, body: string, key: string) => request<{ id: string }>(`support/cases/${encodeURIComponent(id)}/messages`, 'POST', { body, request_key: key }, scope(actor)),
    privacy: (actor: string, id: string) => request<SupportPrivacyRequest[]>(`support/cases/${encodeURIComponent(id)}/privacy`, 'GET', undefined, scope(actor)),
    requestPrivacy: (actor: string, id: string, kind: SupportPrivacyRequest['kind'], key: string) => request<{ id: string }>(`support/cases/${encodeURIComponent(id)}/privacy`, 'POST', { kind, request_key: key }, scope(actor)),
    read: (actor: string, id: string) => request<void>(`support/cases/${encodeURIComponent(id)}/read`, 'POST', undefined, scope(actor)),
  };
}
