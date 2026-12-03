'use client';
import { useState } from 'react';
import type { RegistrationCohortReport } from '@/lib/operations';
export function ActivationFunnel({ report }: { report: RegistrationCohortReport }) {
  const [selected, setSelected] = useState('');
  const point =
    report.series.find((item) => item.day === selected) ??
    report.series.find((item) => item.metrics.activation_within_30_days?.status === 'AVAILABLE') ??
    report.series.at(-1);
  if (!point)
    return (
      <section>
        <h3>Consented activation funnel</h3>
        <p>
          No eligible prospective registration cohort is available. Registration or authentication
          refresh is never substituted for qualifying activity.
        </p>
      </section>
    );
  const enrolled = point.metrics.consented_registrants,
    activation = point.metrics.activation_within_30_days;
  const rate =
    activation?.status === 'AVAILABLE' &&
    typeof activation.value === 'number' &&
    Number.isFinite(activation.value) &&
    activation.value >= 0 &&
    activation.value <= 100
      ? activation.value
      : null;
  return (
    <section>
      <h3>Consented activation funnel</h3>
      <label>
        Registration cohort UTC day
        <select value={point.day} onChange={(event) => setSelected(event.target.value)}>
          {report.series.map((item) => (
            <option key={item.day}>{item.day}</option>
          ))}
        </select>
      </label>
      <p>
        Observation day: {point.observed_utc_day}. Each funnel uses its own consenting registration
        cohort. The registration stage is normalized to 100%; conversion is the recorded percentage,
        not an inferred count of activated accounts.
      </p>
      <ol>
        <li>
          <strong>Eligible consenting registrations:</strong> {enrolled?.value ?? '—'} ·{' '}
          {enrolled?.status ?? 'UNAVAILABLE'}
          {enrolled?.status === 'AVAILABLE' && (
            <div className="metric-bar" style={{ width: '100%' }} aria-hidden="true" />
          )}
        </li>
        <li>
          <strong>Qualifying action on registration days 0–30:</strong>{' '}
          {rate == null ? '—' : `${rate}%`} · {activation?.status ?? 'UNAVAILABLE'}
          <p>
            {activation?.reason ??
              activation?.definition ??
              'Complete eligible source coverage is unavailable.'}
          </p>
          {rate != null && (
            <div className="metric-bar" style={{ width: `${rate}%` }} aria-hidden="true" />
          )}
        </li>
      </ol>
      <p>
        Immature, suppressed or uncovered outcomes have no conversion bar. Rates are never computed
        from registrations, JWT refresh, delivery jobs or a different reporting cohort.
      </p>
    </section>
  );
}
