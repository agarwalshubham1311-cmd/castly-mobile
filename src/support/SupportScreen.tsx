import React, { useEffect, useRef, useState } from 'react';
import { View } from 'react-native';
import { router, useLocalSearchParams } from 'expo-router';
import * as Crypto from 'expo-crypto';
import { useAuth } from '../auth/AuthProvider';
import { services } from '../backend';
import { readableError } from '../backend/errors';
import { Screen, Heading, Label, Field, PrimaryButton } from '../components/ui';
import { c } from '../theme';
import type { SupportCase, SupportHistory, SupportMessage, SupportPrivacyRequest } from './api';
export default function SupportScreen() {
  const { id } = useLocalSearchParams<{ id?: string }>();
  const { session } = useAuth();
  return <SupportContent key={`${session?.user.id}/${id || 'directory'}`} id={id} />;
}
function SupportContent({ id }: { id?: string }) {
  const auth = useAuth(), actor = auth.session?.user.id;
  const [cases, setCases] = useState<SupportCase[]>([]), [after, setAfter] = useState<string | null>(null);
  const [current, setCurrent] = useState<SupportCase | null>(null), [messages, setMessages] = useState<SupportMessage[]>([]);
  const [privacy, setPrivacy] = useState<SupportPrivacyRequest[]>([]);
  const privacyIntents = useRef<Partial<Record<SupportPrivacyRequest['kind'], string>>>({});
  const [history, setHistory] = useState<SupportHistory | null>(null);
  const [body, setBody] = useState(''), [error, setError] = useState(''), [busy, setBusy] = useState(true);
  const [revision, setRevision] = useState(0);
  const intent = useRef<{ text: string; key: string } | null>(null);
  useEffect(() => {
    let active = true;
    if (!actor || !services) return;
    const load = id ? Promise.all([services.support.detail(actor, id), services.support.messages(actor, id), services.support.privacy(actor, id)]).then(([detail, page, requests]) => {
      if (active) { setCurrent(detail); setPrivacy(requests); setHistory(page); setMessages(page.items); }
      return active ? services!.support.read(actor, id) : undefined;
    }) : services.support.cases(actor).then(page => { if (active) { setCases(page.items); setAfter(page.next_after); } });
    void load.catch(e => { if (active) setError(readableError(e)); }).finally(() => { if (active) setBusy(false); });
    return () => { active = false; };
  }, [actor, id, revision]);
  async function run(action: () => Promise<void>) { setBusy(true); setError(''); try { await action(); } catch (e) { setError(readableError(e)); } finally { setBusy(false); } }
  return <Screen title="Support cases">
    <Heading>{id ? 'Case conversation' : 'Your support cases'}</Heading>
    <Label>Participant-visible replies stay in this case. Confidential staff notes and investigation evidence are separate.</Label>
    <PrimaryButton secondary title="Back" onPress={() => router.back()} />
    {!actor && <Label>Sign in to view your support cases.</Label>}
    {busy && <Label accessibilityRole="status">Loading support…</Label>}
    {!!error && <Label accessibilityRole="alert">{error}</Label>}
    <PrimaryButton secondary title="Refresh support" disabled={busy} onPress={() => { setBusy(true); setError(''); setRevision(v => v + 1); }} />
    {!id ? <>
      {!cases.length && !busy && !error && <Label>No support cases are currently linked to your account.</Label>}
      {cases.map(item => <View key={item.id} style={{ backgroundColor: c.white, borderRadius: 16, padding: 16, gap: 8 }}>
        <Label>{item.status}{item.unread ? ' · Unread reply' : ''}</Label>
        <Label>Opened {new Date(item.created_at).toLocaleDateString()}</Label>
        <PrimaryButton secondary title="Open support case" onPress={() => router.push(`/support/${item.id}` as '/support/[id]')} />
      </View>)}
      {after && <PrimaryButton secondary title="More support cases" disabled={busy} onPress={() => void run(async () => { const page = await services!.support.cases(actor!, after); setCases(previous => [...previous, ...page.items]); setAfter(page.next_after); })} />}
    </> : <>
      {current && <Label>Case status: {current.status}</Label>}
      {history?.has_more && <PrimaryButton secondary title="Older support replies" disabled={busy} onPress={() => void run(async () => {
        const page = await services!.support.messages(actor!, id, { at: history.next_before_at!, id: history.next_before_id! });
        setHistory(page); setMessages(previous => [...previous, ...page.items.filter(item => !previous.some(p => p.id === item.id))]);
      })} />}
      {[...messages].reverse().map(message => <View key={message.id} style={{ backgroundColor: message.author === 'you' ? c.lavender : c.white, borderRadius: 16, padding: 16, gap: 8 }}>
        <Label>{message.author === 'you' ? 'You' : 'Castly support'} · {new Date(message.created_at).toLocaleString()}</Label>
        <Label>{message.body}</Label>
      </View>)}
      {!messages.length && !busy && !error && <Label>No replies yet.</Label>}
      <Field label="Reply to support" placeholder="Write a reply for this case" value={body} onChangeText={setBody} multiline maxLength={4000} />
      <PrimaryButton title="Send support reply" disabled={busy || !body.trim() || !current || ['RESOLVED', 'CLOSED'].includes(current.status)} onPress={() => void run(async () => {
        if (intent.current?.text !== body) intent.current = { text: body, key: Crypto.randomUUID() };
        await services!.support.reply(actor!, id, body, intent.current.key); intent.current = null; setBody(''); setRevision(v => v + 1);
      })} />
      {current && ['RESOLVED', 'CLOSED'].includes(current.status) && <Label>This case is resolved. Support must reopen it before new replies can be sent.</Label>}
      {current && <>
        <Heading>Case privacy</Heading>
        <Label>Ask for an access review or removal of this case’s reply and note content. An independent reviewer checks the request. Legal holds, appeals and required source retention remain applicable. Decision and message metadata are retained separately.</Label>
        {(['ACCESS_REVIEW', 'REDACT_CASE_CONTENT'] as const).map(kind => <PrimaryButton key={kind} secondary title={kind === 'ACCESS_REVIEW' ? 'Request case access review' : 'Request case content removal'} disabled={busy || privacy.some(item => item.kind === kind && item.approved !== false && !item.completed_at)} onPress={() => void run(async () => {
          const key = privacyIntents.current[kind] ?? Crypto.randomUUID(); privacyIntents.current[kind] = key;
          await services!.support.requestPrivacy(actor!, id, kind, key); delete privacyIntents.current[kind]; setPrivacy(await services!.support.privacy(actor!, id));
        })} />)}
        {privacy.map(item => <Label key={item.id}>{item.kind === 'ACCESS_REVIEW' ? 'Access review' : 'Content removal'} · {item.completed_at ? 'Completed' : item.approved === null ? 'Awaiting independent review' : item.approved ? 'Approved; retention checks still apply' : 'Declined'}</Label>)}
      </>}
    </>}
  </Screen>;
}
