import test from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
function rendered(scenario: string) {
  const result = spawnSync(
    process.execPath,
    [
      '--import',
      'tsx',
      fileURLToPath(new URL('./fixtures/phase7-render.tsx', import.meta.url)),
      scenario,
    ],
    { cwd: fileURLToPath(new URL('..', import.meta.url)), encoding: 'utf8', timeout: 10000 },
  );
  assert.equal(result.status, 0, result.stderr);
  return result.stdout;
}
test('financial component preserves unavailable consideration rather than displaying invented zero', () => {
  const html = rendered('financial');
  assert.match(html, /UNAVAILABLE/);
  assert.match(html, /—/);
  assert.doesNotMatch(html, /<td>0<\/td>/);
  assert.match(html, /Unknown is not zero/);
  assert.match(html, /No retained source lifecycle observations/);
});
test('health component whitelists safe fields and does not turn unknown age into zero', () => {
  const html = rendered('health');
  assert.doesNotMatch(html, /fixture-private-token-never-render/);
  assert.match(html, /Age unavailable/);
  assert.doesNotMatch(html, /0 seconds/);
  assert.match(html, /Process-local observations/);
  assert.match(html, /No retained failure observations/);
});
test('timing component bounds rendered rows and does not fabricate completion for open records', () => {
  const html = rendered('timing');
  assert.match(html, /Timing page 1 of 2/);
  assert.match(html, /Synthetic unknown completion 49/);
  assert.doesNotMatch(html, /Synthetic unknown completion 50/);
  assert.match(html, /Open cases have no invented completion timestamp/);
  assert.match(html, /aria-label="Recorded timing cohorts"/);
  assert.match(html, /tabindex="0"/);
});

test('recovery status does not infer consistency from missing runs or expose execution controls', () => {
  const html = rendered('recovery');
  assert.match(html, /MANUAL_DISABLED_BY_DEFAULT/);
  assert.match(html, /does not establish projection consistency/);
  assert.doesNotMatch(html, /<button/);
});
test('archive status preserves unavailable facts and disabled production execution', () => {
  const html = rendered('archive');
  assert.match(html, /UNAVAILABLE/);
  assert.match(html, /Audit archive observations unavailable/);
  assert.match(html, /No cleanup or archival success is inferred/);
  assert.match(html, /<dt>Worker enabled<\/dt><dd>No<\/dd>/);
  assert.doesNotMatch(html, /<button/);
});
test('appeal backlog shows capture coverage and unknown completed-day observations without inventing zero', () => {
  const html = rendered('timing');
  assert.match(html, /Recorded overdue appeal trends/);
  assert.match(html, /coverage began 2026-01-02T12:00:00Z/);
  assert.match(html, /UNAVAILABLE/);
  assert.match(html, /Missing completed-day coverage is unavailable, never zero/);
  assert.match(html, /aria-label="Completed-day overdue appeal observations"/);
  assert.doesNotMatch(html, /<td>0<\/td>/);
});

test('archive status retains earlier unresolved artifacts when a later artifact verifies', () => {
  const html = rendered('archive-unresolved');
  assert.match(html, /Code: VERIFIED/);
  assert.match(html, /Unresolved archive artifacts: 2/);
  assert.match(html, /does not clear earlier unresolved artifacts/);
  assert.match(html, /Source retirement BLOCKED/);
});
