import { test } from 'node:test';
import assert from 'node:assert/strict';
import { createApiTransport } from '../src/backend/api.ts';
import { createSupportServices } from '../src/support/api.ts';
const token = (sub: string) => `e30.${btoa(JSON.stringify({ sub }))}.fixture`;
test('support replies and privacy commands remain actor-bound HTTP-only contracts', async () => {
  const calls: { url: string; method?: string; body: unknown }[] = [];
  let subject = 'owner';
  const api = createSupportServices(createApiTransport('https://api.example.test', async () => token(subject), async (input, options) => {
    calls.push({ url: String(input), method: options?.method, body: options?.body ? JSON.parse(String(options.body)) : null });
    return new Response(JSON.stringify({ id: 'reply' }), { headers: { 'Content-Type': 'application/json' } });
  }));
  await api.reply('owner', 'case', 'Sensitive case reply', 'stable-key');
  await api.requestPrivacy('owner', 'case', 'REDACT_CASE_CONTENT', 'privacy-key');
  assert.equal(calls[0].url, 'https://api.example.test/api/v1/support/cases/case/messages');
  assert.deepEqual(calls[0].body, { body: 'Sensitive case reply', request_key: 'stable-key' });
  assert.deepEqual(calls[1].body, { kind: 'REDACT_CASE_CONTENT', request_key: 'privacy-key' });
  subject = 'different-account';
  await assert.rejects(() => api.reply('owner', 'case', 'Old account draft', 'old-key'));
  await assert.rejects(() => api.privacy('owner', 'case'));
  assert.equal(calls.length, 2, 'Account changes must abort before any private HTTP request');
});
test('support history uses bounded tuple cursors and escaped case identifiers', async () => {
  let url = '';
  const api = createSupportServices(createApiTransport('https://api.example.test', async () => token('owner'), async input => {
    url = String(input); return new Response(JSON.stringify({ items: [] }), { headers: { 'Content-Type': 'application/json' } });
  }));
  await api.messages('owner', 'case/private', { at: '2026-11-30T12:00:00Z', id: 'cursor' });
  const target = new URL(url);
  assert.equal(target.pathname, '/api/v1/support/cases/case%2Fprivate/messages');
  assert.equal(target.searchParams.get('before_at'), '2026-11-30T12:00:00Z');
  assert.equal(target.searchParams.get('before_id'), 'cursor');
});
