import test from 'node:test';
import assert from 'node:assert/strict';
import { registrationGrowth } from '../src/lib/growth.ts';
import type { MetricCell } from '../src/lib/operations.ts';
const cell = (
  status: string,
  value: number | null,
  suppressed = false,
  day = '2026-12-02',
): MetricCell => ({
  day,
  kind: 'account',
  status,
  value,
  suppressed,
  updated_at: '2026-12-02T12:00:00Z',
});
test('retained registration chart combines only visible account cells in the declared UTC cohort', () => {
  const points = registrationGrowth(
    [
      cell('client', 5),
      cell('talent', 10),
      { ...cell('published', 500), kind: 'talent' },
      cell('client', 100, false, '2026-12-01'),
    ],
    '2026-12-02',
    '2026-12-03',
  );
  assert.deepEqual(points, [
    { day: '2026-12-02', value: 15, availability: 'AVAILABLE' },
    { day: '2026-12-03', value: null, availability: 'NO_RETAINED_FACTS' },
  ]);
});
test('a hidden role or retained zero bucket cannot be reconstructed as a visible daily total', () => {
  for (const hidden of [
    cell('talent', null, true),
    cell('talent', 4, true),
    cell('talent', 0, true),
    cell('talent', null),
  ]) {
    assert.deepEqual(
      registrationGrowth([cell('client', 100), hidden], '2026-12-02', '2026-12-02'),
      [{ day: '2026-12-02', value: null, availability: 'SUPPRESSED' }],
    );
  }
});
test('UTC growth windows remain bounded and cannot silently draw an invalid or inverted cohort', () => {
  assert.throws(() => registrationGrowth([], 'invalid', '2026-12-02'), RangeError);
  assert.throws(() => registrationGrowth([], '2026-12-03', '2026-12-02'), RangeError);
  assert.throws(() => registrationGrowth([], '2025-01-01', '2026-12-02'), RangeError);
  assert.equal(registrationGrowth([], '2024-02-28', '2024-03-01').length, 3);
});
