import type { ProblemSummary } from '@/shared/api';
import { formatCount, formatDay, formatTime } from '@/shared/lib/format';

/** Executions of the problems' statements per part of the period: the sum of the rows' series (ADR 0062). */
export function sumSeries(items: ProblemSummary[]): number[] {
  const length = Math.max(0, ...items.map((p) => p.activity.length));
  const sum = Array.from({ length }, () => 0);
  for (const p of items) p.activity.forEach((v, i) => (sum[i] = (sum[i] ?? 0) + v));
  return sum;
}

/** Labels under the chart: four hours and "now" for 24 h, the start and "today" otherwise. */
export function ticksOf(period: '24h' | '7d' | '30d', now = new Date()): string[] {
  if (period !== '24h') return [period === '7d' ? '7 days ago' : '30 days ago', 'today'];
  const start = now.getHours() + 1;
  const hour = (h: number) => `${String((start + h) % 24).padStart(2, '0')}:00`;
  return [hour(0), hour(6), hour(12), hour(18), 'now'];
}

/**
 * Text of each point of the chart: its hour or day and its queries. The parts end now, not at a full hour
 * (ActivityWindow of the API), so an hour is shown as a range and a day by the date it ends on.
 */
export function pointsOf(values: number[], period: '24h' | '7d' | '30d', now = new Date()): string[] {
  const hour = 60 * 60 * 1000;
  const time = (hoursBack: number) => formatTime(new Date(now.getTime() - hoursBack * hour).toISOString());
  return values.map((value, i) => {
    const back = values.length - 1 - i;
    const day = new Date(now);
    day.setDate(now.getDate() - back);
    const when =
      period === '24h'
        ? `${time(back + 1)}–${time(back)}`
        : back === 0
          ? 'today'
          : formatDay(day.toISOString(), now);
    return `${when} · ${formatCount(value)}`;
  });
}
