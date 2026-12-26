import { afterEach, describe, expect, it, vi } from 'vitest';
import {
  describeRanges,
  formatAgo,
  formatBytes,
  formatCount,
  formatDay,
  formatElapsed,
  formatFileSize,
  formatMs,
  formatQueries,
  formatShare,
  formatSpeedup,
} from './format';
import { logger } from './logger';

describe('format helpers (spec examples)', () => {
  it('formats counts, shares and durations', () => {
    expect(formatCount(1840)).toBe('1,840');
    expect(formatShare(0.62)).toBe('62%');
    expect(formatMs(14.234)).toBe('14.2 ms');
    expect(formatMs(1.7)).toBe('1.70 ms');
    expect(formatMs(0.113)).toBe('0.113 ms');
  });

  it('shows the time of today and the day of anything older', () => {
    const now = new Date(2026, 10, 26, 18, 0);
    expect(formatDay(new Date(2026, 10, 26, 14, 5).toISOString(), now)).toBe('today 14:05');
    expect(formatDay(new Date(2026, 10, 25, 14, 5).toISOString(), now)).toBe('25 Nov');
  });

  it('names the size of a file without needless decimals', () => {
    expect(formatFileSize(500)).toBe('500 B');
    expect(formatFileSize(640 * 1024 ** 2)).toBe('640 MB');
    expect(formatFileSize(1.2 * 1024 ** 3)).toBe('1.2 GB');
    expect(formatFileSize(2 * 1024 ** 3)).toBe('2 GB');
  });

  it('shows queries per request with at most one decimal', () => {
    expect(formatQueries(2)).toBe('2');
    expect(formatQueries(4.25)).toBe('4.3');
    expect(formatQueries(10 / 3)).toBe('3.3');
  });

  it('names a speedup as faster and a slowdown as slower', () => {
    expect(formatSpeedup(4.58)).toBe('4.6x faster');
    expect(formatSpeedup(1)).toBe('1.00x faster');
    expect(formatSpeedup(0.96)).toBe('1.04x slower');
    expect(formatSpeedup(0.75)).toBe('1.3x slower');
  });

  it.each([
    [512, '512 B'],
    [1024, '1.0 KB'],
    [858_993_459, '819.2 MB'],
    [1.2e9, '1.1 GB'],
    [5 * 1024 ** 5, '5120.0 TB'],
  ])('formats %d bytes as %s', (bytes, text) => {
    expect(formatBytes(bytes)).toBe(text);
  });

  it.each([
    [0, '0:00'],
    [42, '0:42'],
    [135.9, '2:15'],
    [-5, '0:00'],
  ])('formats %d seconds as %s', (seconds, text) => {
    expect(formatElapsed(seconds)).toBe(text);
  });

  it('says how long ago something happened in short words', () => {
    const now = Date.parse('2026-12-21T12:00:00Z');
    expect(formatAgo('2026-12-21T11:59:30Z', now)).toBe('just now');
    expect(formatAgo('2026-12-21T11:35:00Z', now)).toBe('25 min ago');
    expect(formatAgo('2026-12-21T09:00:00Z', now)).toBe('3 h ago');
    expect(formatAgo('2026-12-19T12:00:00Z', now)).toBe('2 d ago');
  });

  it('describes the positions of repeated queries as ranges', () => {
    const flags = Array.from({ length: 21 }, (_, i) =>
      [3, 4, 5, 7, 8, 9, 11, 12, 14, 15, 16, 18, 19, 20].includes(i),
    );
    expect(describeRanges(flags)).toBe('4-6, 8-10, 12-13, 15-17, 19-21');
    expect(describeRanges([true, false, true])).toBe('1, 3');
    expect(describeRanges([false, false])).toBe('');
  });
});

describe('logger', () => {
  afterEach(() => vi.restoreAllMocks());

  it('writes every level to the console with the prefix and passes entries to listeners', () => {
    const warn = vi.spyOn(console, 'warn').mockImplementation(() => undefined);
    const info = vi.spyOn(console, 'info').mockImplementation(() => undefined);
    const seen: string[] = [];
    const unsubscribe = logger.subscribe((e) => seen.push(`${e.level}:${e.message}`));
    logger.warn('Slow answer', { ms: 900 });
    logger.info('Started');
    unsubscribe();
    logger.info('After unsubscribe');
    expect(warn).toHaveBeenCalledWith('[qopt] Slow answer', { ms: 900 });
    expect(info).toHaveBeenCalledWith('[qopt] Started');
    expect(seen).toEqual(['warn:Slow answer', 'info:Started']);
  });

  it('passes debug entries to listeners', () => {
    vi.spyOn(console, 'debug').mockImplementation(() => undefined);
    const seen: string[] = [];
    const unsubscribe = logger.subscribe((e) => seen.push(e.level));
    logger.debug('Detail');
    unsubscribe();
    expect(seen).toEqual(['debug']);
  });
});
