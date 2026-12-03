'use client';
import { useId } from 'react';
import { registrationGrowth } from '@/lib/growth';
import type { MetricCell } from '@/lib/operations';
export function RegistrationGrowth({
  cells,
  period,
  label,
}: {
  cells: MetricCell[];
  period: { from: string; until: string };
  label: string;
}) {
  const id = useId(),
    points = registrationGrowth(cells, period.from, period.until);
  const maximum = Math.max(1, ...points.map((point) => point.value ?? 0));
  const segments: string[][] = [];
  let segment: string[] = [];
  const positions = points.map((point, index) => ({
    ...point,
    x: 24 + (points.length === 1 ? 0.5 : index / (points.length - 1)) * 672,
    y: 190 - ((point.value ?? 0) / maximum) * 160,
  }));
  for (const point of positions) {
    if (point.value == null) {
      if (segment.length) segments.push(segment);
      segment = [];
    } else segment.push(`${point.x},${point.y}`);
  }
  if (segment.length) segments.push(segment);
  return (
    <section className="card ops-prose">
      <h2>{label}</h2>
      <p>
        {period.from} through {period.until}, UTC. Retained registrations by creation day and
        current role. Deleted accounts are absent; this is not gross historical acquisition or
        active usage.
      </p>
      <p>
        Visible values range from zero to{' '}
        {maximum === 1 && !positions.some((point) => point.value != null) ? 'unavailable' : maximum}
        . Gaps mean suppressed or no retained source facts, not a fabricated zero. Role-level
        suppression also suppresses the daily total.
      </p>
      {segments.length ? (
        <svg
          viewBox="0 0 720 220"
          role="img"
          aria-labelledby={id + '-title'}
          aria-describedby={id + '-description'}
          style={{ width: '100%', height: 'auto', display: 'block' }}
        >
          <title id={id + '-title'}>{label}</title>
          <desc id={id + '-description'}>
            Daily current retained account totals. Time increases from left to right; larger counts
            are higher. Gaps are not interpolated. The accessible table below contains exact values
            and availability.
          </desc>
          <path
            d="M24 20V190H696"
            stroke="var(--muted)"
            fill="none"
            vectorEffect="non-scaling-stroke"
          />
          {segments.map((run, index) => (
            <polyline
              key={index}
              points={run.join(' ')}
              stroke="var(--accent)"
              strokeWidth="3"
              fill="none"
              vectorEffect="non-scaling-stroke"
            />
          ))}
          {positions
            .filter((point) => point.value != null)
            .map((point) => (
              <circle key={point.day} cx={point.x} cy={point.y} r="3" fill="var(--accent)" />
            ))}
        </svg>
      ) : (
        <p>No unsuppressed retained registration totals are available for this window.</p>
      )}
      <details>
        <summary>Accessible {label.toLowerCase()} data</summary>
        <div className="table-scroll" role="region" aria-label={label + ' data'} tabIndex={0}>
          <table className="ops-table">
            <caption>{label}: exact UTC source cohorts; missing values are not zero.</caption>
            <thead>
              <tr>
                <th scope="col">UTC day</th>
                <th scope="col">Retained accounts</th>
                <th scope="col">Availability</th>
              </tr>
            </thead>
            <tbody>
              {points.map((point) => (
                <tr key={point.day}>
                  <th scope="row">{point.day}</th>
                  <td>{point.value ?? '—'}</td>
                  <td>{point.availability}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </details>
    </section>
  );
}
