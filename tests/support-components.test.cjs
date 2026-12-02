const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const Module = require('node:module');
const ts = require('typescript');
const React = require('react');
const { create, act } = require('react-test-renderer');
globalThis.IS_REACT_ACT_ENVIRONMENT = true;
let actor = 'owner-a', replies = [], privacyRequests = [], resolveHistory;
let loadMessages = async () => ({ items: [], has_more: false });
const services = { support: {
  detail: async () => ({ id: 'case', status: 'IN_PROGRESS', created_at: '2026-11-30' }),
  messages: (...args) => loadMessages(...args), read: async () => {},
  privacy: async () => [],
  requestPrivacy: async (...args) => { privacyRequests.push(args); },
  reply: async (...args) => { replies.push(args); throw new Error('Connection interrupted; retry safely'); },
} };
const original = Module._load;
Module._load = function (name, parent, main) {
  if (name === 'react-native') return { View: 'View' };
  if (name === 'expo-router') return { useLocalSearchParams: () => ({ id: 'case' }), router: { back() {}, push() {} } };
  if (name === 'expo-crypto') return { randomUUID: require('node:crypto').randomUUID };
  if (name.endsWith('/AuthProvider')) return { useAuth: () => ({ session: { user: { id: actor } } }) };
  if (name === '../backend') return { services };
  if (name.endsWith('/components/ui')) return Object.fromEntries(['Screen','Heading','Label','Field','PrimaryButton'].map(key => [key, props => React.createElement(key, props, props.children)]));
  return original.call(this, name, parent, main);
};
for (const ext of ['.ts', '.tsx']) require.extensions[ext] = (module, file) => module._compile(ts.transpileModule(fs.readFileSync(file, 'utf8'), { compilerOptions: { module: ts.ModuleKind.CommonJS, jsx: ts.JsxEmit.React, esModuleInterop: true, target: ts.ScriptTarget.ES2022 } }).outputText, file);
const Support = require('../src/support/SupportScreen.tsx').default;
const text = tree => JSON.stringify(tree.toJSON());
const button = (tree, title) => tree.root.findAllByType('PrimaryButton').find(node => node.props.title === title);
test('support retains reply intent across failed retries and clears private drafts on account change', async () => {
  actor = 'owner-a'; replies = []; let tree;
  await act(async () => { tree = create(React.createElement(Support)); });
  await act(() => tree.root.findByType('Field').props.onChangeText('Private previous owner draft'));
  await act(async () => button(tree, 'Send support reply').props.onPress());
  await act(async () => button(tree, 'Send support reply').props.onPress());
  assert.equal(replies.length, 2); assert.equal(replies[0][3], replies[1][3]);
  assert.match(text(tree), /Check your connection and retry/);
  loadMessages = () => new Promise(resolve => { resolveHistory = resolve; });
  await act(() => button(tree, 'Refresh support').props.onPress());
  actor = 'owner-b'; loadMessages = async () => ({ items: [], has_more: false });
  await act(async () => tree.update(React.createElement(Support)));
  await act(async () => resolveHistory({ items: [{ id: 'old', author: 'support', body: 'Old account private reply', created_at: '2026-11-30' }], has_more: false }));
  assert.doesNotMatch(text(tree), /Private previous owner draft|Old account private reply/);
  assert.equal(tree.root.findByType('Field').props.value, '');
  await act(() => tree.unmount());
});
test('support privacy requests use the current owner and do not disclose staff notes', async () => {
  actor = 'owner-b'; privacyRequests = []; let tree;
  await act(async () => { tree = create(React.createElement(Support)); });
  await act(async () => button(tree, 'Request case content removal').props.onPress());
  assert.equal(privacyRequests.length, 1); assert.equal(privacyRequests[0][0], actor);
  assert.equal(privacyRequests[0][2], 'REDACT_CASE_CONTENT'); assert.ok(privacyRequests[0][3]);
  assert.doesNotMatch(text(tree), /sender_id|actor_id|source_evidence/);
  await act(() => tree.unmount());
});
