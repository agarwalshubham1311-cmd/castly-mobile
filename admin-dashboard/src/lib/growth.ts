import type { MetricCell } from './operations.ts';
export interface GrowthPoint {
  day: string;
  value: number | null;
  availability: 'AVAILABLE' | 'SUPPRESSED' | 'NO_RETAINED_FACTS';
}
// Aggregate current-role cells only when every child is visible. Never reconstruct a hidden role.
export function registrationGrowth(
  cells: readonly MetricCell[],
  from: string,
  until: string,
): GrowthPoint[] {
  const first = Date.parse(from + 'T00:00:00Z'),
    last = Date.parse(until + 'T00:00:00Z');
  if (
    !Number.isFinite(first) ||
    !Number.isFinite(last) ||
    first > last ||
    (last - first) / 86400000 > 365
  )
    throw new RangeError('Bounded ordered UTC cohort dates required');
  const groups = new Map<string, MetricCell[]>();
  for (const cell of cells)
    if (cell.kind === 'account') groups.set(cell.day, [...(groups.get(cell.day) ?? []), cell]);
  const points: GrowthPoint[] = [];
  for (let time = first; time <= last; time += 86400000) {
    const day = new Date(time).toISOString().slice(0, 10),
      rows = groups.get(day) ?? [];
    if (!rows.length) {
      points.push({ day, value: null, availability: 'NO_RETAINED_FACTS' });
      continue;
    }
    if (
      rows.some(
        (row) =>
          row.suppressed ||
          row.value == null ||
          !Number.isSafeInteger(Number(row.value)) ||
          Number(row.value) < 5,
      )
    ) {
      points.push({ day, value: null, availability: 'SUPPRESSED' });
      continue;
    }
    const total = rows.reduce((sum, row) => sum + Number(row.value), 0);
    if (!Number.isSafeInteger(total))
      throw new RangeError('Registration chart exceeds exact numeric range');
    points.push({ day, value: total, availability: 'AVAILABLE' });
  }
  return points;
}
