const numberFormat = new Intl.NumberFormat('en-US');
const queriesFormat = new Intl.NumberFormat('en-US', { maximumFractionDigits: 1 });
const compactFormat = new Intl.NumberFormat('en-US', { notation: 'compact', maximumFractionDigits: 1 });
const dateTime = new Intl.DateTimeFormat('en-GB', {
  day: 'numeric',
  month: 'short',
  year: 'numeric',
  hour: '2-digit',
  minute: '2-digit',
});
const dayOnly = new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'short' });
const dateOnly = new Intl.DateTimeFormat('en-GB', { day: 'numeric', month: 'short', year: 'numeric' });
const timeOnly = new Intl.DateTimeFormat('en-GB', { hour: '2-digit', minute: '2-digit' });
const timeWithSeconds = new Intl.DateTimeFormat('en-GB', {
  hour: '2-digit',
  minute: '2-digit',
  second: '2-digit',
});

/** 1840 -> "1,840" (spec examples use a comma as thousands separator). */
export const formatCount = (n: number): string => numberFormat.format(n);
/** 100000 -> "100k", 1250000 -> "1.3m": the short number of a list row. */
export const formatCompact = (n: number): string => compactFormat.format(n).toLowerCase();
/** 0.62 -> "62%" */
export const formatShare = (share: number): string => `${Math.round(share * 100)}%`;
/** A share in words where a word is enough: 0.51 -> "Half", 0.97 -> "Almost all", 0.62 -> "62%". */
export function describeShare(share: number): string {
  if (share >= 0.95) return 'Almost all';
  const words: [number, string][] = [
    [1 / 4, 'A quarter'],
    [1 / 3, 'A third'],
    [1 / 2, 'Half'],
    [2 / 3, 'Two thirds'],
    [3 / 4, 'Three quarters'],
  ];
  return words.find(([value]) => Math.abs(share - value) <= 0.02)?.[1] ?? formatShare(share);
}
/** 14.234 -> "14.2", 1.7 -> "1.70", 0.113 -> "0.113": three figures for the short times of one request. */
export const formatDuration = (ms: number): string => ms.toFixed(ms < 1 ? 3 : ms < 10 ? 2 : 1);
/** 14.234 -> "14.2 ms" */
/** 412.3 -> "412 ms", 4.13 -> "4.1 ms", 4 -> "4 ms": whole numbers, one decimal under 10 ms. */
export const formatWholeMs = (value: number): string =>
  `${value >= 9.95 ? formatCount(Math.round(value)) : Number(value.toFixed(value > 0 && value < 0.1 ? 2 : 1))} ms`;

/** 6138 -> "6.1 s": the time of a held connection. */
export const formatSeconds = (ms: number): string => `${(ms / 1000).toFixed(1)} s`;
/** Time a connection was kept: the collector does not report less than 0.1 s. */
export const formatHeld = (ms: number): string => (ms < 100 ? 'under 0.1 s' : formatSeconds(ms));
export const formatMs = (ms: number): string => `${formatDuration(ms)} ms`;
/** 4.58 -> "4.6x"; near 1 two decimals, so that a small change does not read as none: 1.04 -> "1.04x" */
const times = (factor: number): string => `${factor.toFixed(factor < 1.1 ? 2 : 1)}x`;
/** 4.58 -> "4.6x faster"; below 1 -> "1.3x slower" */
export const formatSpeedup = (speedup: number): string =>
  speedup >= 1 ? `${times(speedup)} faster` : `${times(1 / speedup)} slower`;
/** Queries per request, an average over replayed requests: 2 -> "2", 4.25 -> "4.3", 3.3333 -> "3.3" */
export const formatQueries = (n: number): string => queriesFormat.format(n);
/** "23 Nov 2026, 10:12" */
export const formatDateTime = (iso: string): string => dateTime.format(new Date(iso));
export const formatDate = (iso: string): string => dateOnly.format(new Date(iso));
export const formatTime = (iso: string): string => timeOnly.format(new Date(iso));
/** "today 14:05", otherwise "26 Nov" */
export function formatDay(iso: string, now: Date = new Date()): string {
  const date = new Date(iso);
  return date.toDateString() === now.toDateString() ? `today ${timeOnly.format(date)}` : dayOnly.format(date);
}
/** "10:12:05" (live figures change within a minute) */
export const formatTimeWithSeconds = (iso: string): string => timeWithSeconds.format(new Date(iso));
/** 1.2e9 bytes -> "1.1 GB" */
export function formatBytes(bytes: number): string {
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  let value = bytes;
  let unit = 0;
  while (value >= 1024 && unit < units.length - 1) {
    value /= 1024;
    unit += 1;
  }
  return `${value.toFixed(unit === 0 ? 0 : 1)} ${units[unit] ?? 'B'}`;
}
/** Size of a file as people name it: 1288490189 -> "1.2 GB", 2147483648 -> "2 GB", 671088640 -> "640 MB" */
export function formatFileSize(bytes: number): string {
  const mb = bytes / 1024 ** 2;
  if (bytes < 1024 ** 2) return formatBytes(bytes).replace('.0 ', ' ');
  if (Math.round(mb) < 1024) return `${Math.round(mb)} MB`;
  return `${(mb / 1024).toFixed(1).replace(/\.0$/, '')} GB`;
}
/** 42 -> "0:42", 135 -> "2:15" */
export function formatElapsed(seconds: number): string {
  const s = Math.max(0, Math.floor(seconds));
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`;
}
/** 1..n booleans -> "4-6, 8-10" positions (1-based) of the true entries. */
export function describeRanges(flags: readonly boolean[]): string {
  const parts: string[] = [];
  let start = -1;
  flags.forEach((flag, i) => {
    if (flag && start < 0) start = i;
    if ((!flag || i === flags.length - 1) && start >= 0) {
      const end = flag ? i : i - 1;
      parts.push(start === end ? `${start + 1}` : `${start + 1}-${end + 1}`);
      start = -1;
    }
  });
  return parts.join(', ');
}
/** Time since an instant, short: "just now", "5 min ago", "3 h ago", "2 d ago" (connection status, ADR 0060). */
export function formatAgo(iso: string, now: number = Date.now()): string {
  const minutes = Math.floor((now - new Date(iso).getTime()) / 60_000);
  if (minutes < 1) return 'just now';
  if (minutes < 60) return `${minutes} min ago`;
  if (minutes < 60 * 24) return `${Math.floor(minutes / 60)} h ago`;
  return `${Math.floor(minutes / (60 * 24))} d ago`;
}
