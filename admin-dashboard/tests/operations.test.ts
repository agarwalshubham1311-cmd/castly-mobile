import { test } from 'node:test';
import assert from 'node:assert/strict';
import { allowedBackend, cleanQuery, PERMISSION_NAV } from '../src/lib/security.ts';
import { utcRange, directories } from '../src/lib/operations.ts';
const id = '00000000-0000-0000-0000-000000000001';
test('operations BFF allows only explicit read, case, trust and export contracts', () => {
  for (const kind of Object.keys(directories)) {
    assert.equal(allowedBackend('GET', `operations/directory/${kind}`), true);
    assert.equal(allowedBackend('GET', `operations/directory/${kind}/${id}`), true);
    for (const verb of ['POST', 'PATCH', 'DELETE'])
      assert.equal(allowedBackend(verb, `operations/directory/${kind}/${id}`), false);
  }
  for (const [verb, path] of [
    ['GET', 'operations/health'],
    ['GET', 'operations/cases'],
    ['GET', `operations/cases/${id}`],
    ['POST', 'operations/cases'],
    ['PATCH', `operations/cases/${id}`],
    ['POST', `operations/cases/${id}/notes`],
    ['GET', `operations/review/dispute/${id}`],
    ['POST', `operations/review/report/${id}/decision`],
    ['POST', `operations/review/dispute/${id}/evidence/${id}/preview`],
    ['GET', 'analytics/marketplace'],
    ['GET', 'analytics/finance'],
    ['POST', 'analytics/finance/export'],
    ['GET', 'analytics/exports/history'],
  ])
    assert.equal(allowedBackend(verb, path), true, `${verb} ${path}`);
  for (const path of [
    'operations/sql',
    'operations/send',
    'operations/replay',
    'operations/directory/message',
    'operations/directory/booking/../users',
    'analytics/tokens',
    'analytics/finance/export/history',
    'operations/review/report/' + id + '/evidence/' + id + '/preview',
  ])
    for (const verb of ['GET', 'POST'])
      assert.equal(allowedBackend(verb, path), false, `${verb} ${path}`);
});
test('finance, reports and operations navigation stay purpose scoped', () => {
  assert.equal(
    PERMISSION_NAV.find((v) => v.href === '/analytics/finance')?.permission,
    'finance.read',
  );
  assert.equal(PERMISSION_NAV.find((v) => v.href === '/reports')?.permission, 'reports.export');
  assert.equal(
    PERMISSION_NAV.find((v) => v.href === '/operations/dispute')?.permission,
    'bookings.manage',
  );
});
test('UTC presets are deterministic across month and daylight boundaries', () => {
  assert.deepEqual(utcRange(7, new Date('2026-03-01T00:00:00Z')), {
    from: '2026-02-23',
    until: '2026-03-01',
  });
  assert.deepEqual(utcRange(1, new Date('2026-11-01T23:00:00-08:00')), {
    from: '2026-11-02',
    until: '2026-11-02',
  });
});
test('query filters cannot pass export bodies, URL overrides or arbitrary dates', () => {
  assert.doesNotThrow(() =>
    cleanQuery(
      new URLSearchParams({
        reference: id,
        status: 'accepted',
        category: 'Editorial',
        scheduled: '2026-11-27',
      }),
    ),
  );
  for (const key of ['sql', 'url', 'bucket', 'token', 'permission'])
    assert.throws(() => cleanQuery(new URLSearchParams({ [key]: 'x' })));
});

test('bounded workload is a read-only fixed proxy route', () => {
  assert.equal(allowedBackend('GET', 'operations/workload'), true);
  assert.equal(allowedBackend('POST', 'operations/workload'), false);
  assert.equal(allowedBackend('GET', 'operations/workload/raw'), false);
});
