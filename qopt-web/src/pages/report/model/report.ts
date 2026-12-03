import type { ProblemSummary, SuggestionSummary, VerificationSummary } from '@/shared/api';

/** The periods of the problem analysis (`listProblems`); the report uses the same (ADR 0045). */
export type ReportPeriod = '24h' | '7d' | '30d';

export const periodLabels: Record<ReportPeriod, string> = {
  '24h': 'Last 24 hours',
  '7d': 'Last 7 days',
  '30d': 'Last 30 days',
};

const periodMs: Record<ReportPeriod, number> = {
  '24h': 24 * 3600_000,
  '7d': 7 * 24 * 3600_000,
  '30d': 30 * 24 * 3600_000,
};

export interface ProjectReport {
  period: ReportPeriod;
  from: Date;
  to: Date;
  problems: ProblemSummary[];
  suggestions: SuggestionSummary[];
  verifications: VerificationSummary[];
  /** Counts by key (problem type, suggestion status, verdict or verification status). */
  counts: {
    problemsByType: Record<string, number>;
    suggestionsByStatus: Record<string, number>;
    verificationsByOutcome: Record<string, number>;
  };
}

const within = (iso: string | null | undefined, from: Date, to: Date) => {
  if (!iso) return false;
  const t = Date.parse(iso);
  return t >= from.getTime() && t <= to.getTime();
};

const countBy = <T>(items: T[], key: (item: T) => string) =>
  items.reduce<Record<string, number>>((acc, item) => {
    const k = key(item);
    acc[k] = (acc[k] ?? 0) + 1;
    return acc;
  }, {});

/**
 * Assembles the report of a project for a period (ADR 0045): the problems the analysis found in the period (the list is
 * already filtered by the API), the suggestions for those problems or tested in the period, the verifications
 * requested in the period.
 */
export function buildReport(
  period: ReportPeriod,
  now: Date,
  problems: ProblemSummary[],
  suggestions: SuggestionSummary[],
  verifications: VerificationSummary[],
): ProjectReport {
  const to = now;
  const from = new Date(now.getTime() - periodMs[period]);
  const problemIds = new Set(problems.map((p) => p.id));
  const reportedSuggestions = suggestions.filter(
    (s) =>
      problemIds.has(s.problemId) ||
      s.problemIds.some((id) => problemIds.has(id)) ||
      within(s.lastTestedAt, from, to),
  );
  const reportedVerifications = verifications
    .filter((v) => within(v.requestedAt, from, to))
    .sort((a, b) => Date.parse(b.requestedAt) - Date.parse(a.requestedAt));
  return {
    period,
    from,
    to,
    problems,
    suggestions: reportedSuggestions,
    verifications: reportedVerifications,
    counts: {
      problemsByType: countBy(problems, (p) => p.type),
      suggestionsByStatus: countBy(reportedSuggestions, (s) => s.status),
      verificationsByOutcome: countBy(reportedVerifications, (v) => v.verdict ?? v.status),
    },
  };
}

const CSV_COLUMNS = [
  'section',
  'id',
  'title',
  'type',
  'status',
  'verdict',
  'speedup',
  'date',
  'related',
] as const;

function cell(value: string | number | null | undefined): string {
  if (value === null || value === undefined) return '';
  const text = String(value);
  // Quote fields with separators, quotes or line breaks (RFC 4180); a leading formula character is neutralised so a
  // spreadsheet does not evaluate a title as a formula.
  const safe = /^[=+\-@]/.test(text) ? `'${text}` : text;
  return /[",\r\n]/.test(safe) ? `"${safe.replace(/"/g, '""')}"` : safe;
}

/** One CSV file with a `section` column: problem, suggestion, verification. */
export function reportCsv(r: ProjectReport): string {
  const rows: (string | number | null | undefined)[][] = [
    ...r.problems.map((p) => [
      'problem',
      p.id,
      p.title,
      p.type,
      p.status,
      null,
      null,
      p.lastDetectedAt,
      p.endpoint,
    ]),
    ...r.suggestions.map((s) => [
      'suggestion',
      s.id,
      s.title,
      s.kind,
      s.status,
      s.verdict,
      s.speedup,
      s.lastTestedAt,
      `problem ${s.problemId}`,
    ]),
    ...r.verifications.map((v) => [
      'verification',
      v.id,
      v.suggestionTitle,
      null,
      v.status,
      v.verdict,
      null,
      v.requestedAt,
      `suggestion ${v.suggestionId}`,
    ]),
  ];
  return [CSV_COLUMNS.join(','), ...rows.map((row) => row.map(cell).join(','))].join('\r\n') + '\r\n';
}
