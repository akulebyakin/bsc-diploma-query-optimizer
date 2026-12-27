import type {
  ApplicationVersion,
  ComparedWork,
  TestedVersions,
  TimeRatio,
  VersionComparison,
  VersionTest,
  VersionTests,
} from '@/shared/api';
import type { VersionSource } from '@/entities/project';
import type { ChipTone, IconName } from '@/shared/ui';

type Kind =
  'different' | 'noisy' | 'slower' | 'faster' | 'same' | 'inconclusive' | 'few' | 'unmeasured' | 'one-sided';

export interface Outcome {
  kind: Kind;
  label: string;
  tone: ChipTone;
  icon: IconName;
  detail: string | null;
}

const KINDS: Record<string, string> = {
  ACTIVITY: 'Activity',
  JOB: 'Scheduled job',
  KAFKA: 'Kafka listener',
  RABBIT: 'RabbitMQ listener',
  JMS: 'JMS listener',
  ASYNC: 'Async method',
};

/** "JOB InvoiceJob.send" is shown as the name and its kind; a request keeps its method (ADR 0084). */
export function workOf(endpoint: string): { name: string; kind: string } {
  const space = endpoint.indexOf(' ');
  const kind = KINDS[endpoint.slice(0, Math.max(space, 0))];
  if (kind) return { name: endpoint.slice(space + 1), kind };
  // "OTHER /route" and "OTHER [unmatched]" are requests with an unusual method, as in EndpointKind
  return /^OTHER [^/[]/.test(endpoint)
    ? { name: endpoint.slice(space + 1), kind: 'Background work' }
    : { name: endpoint, kind: 'Request' };
}

const times = (value: number) => value.toFixed(value < 10 ? 2 : value < 100 ? 1 : 0);
// as precise as its range: "1.1×" next to "1.11 to 1.18" reads as a value outside of it
const factor = (value: number) => `${times(value)}×`;
const range = (from: number, to: number) => `${times(from)} to ${times(to)}`;

/** Verdict of one work in words. Slower and faster both read as "how many times", never as a ratio under one. */
export function outcomeOf(
  work: ComparedWork,
  { before, after, minimumRuns }: Pick<VersionComparison, 'before' | 'after' | 'minimumRuns'>,
): Outcome {
  if (!work.before || !work.after)
    return {
      kind: 'one-sided',
      label: `Only in ${work.before ? before.version : after.version}`,
      tone: 'neutral',
      icon: 'circle-minus',
      detail: null,
    };
  const measured: TimeRatio | undefined = work.response ?? work.database;
  if (!work.verdict || !measured) {
    const runs = Math.min(work.before.runs, work.after.runs);
    return runs < minimumRuns
      ? {
          kind: 'few',
          label: 'Too few runs',
          tone: 'neutral',
          icon: 'circle-alert',
          detail: `${runs} ${runs === 1 ? 'run' : 'runs'}, needs ${minimumRuns}`,
        }
      : { kind: 'unmeasured', label: 'Not measured', tone: 'neutral', icon: 'circle-minus', detail: null };
  }
  const of = (text: string) => (work.response ? text : `${text} · database time`);
  const { detail, ...outcome } = measuredOutcome(OF_VERDICT[work.verdict], measured);
  return { ...outcome, detail: of(detail) };
}

type Measured = 'slower' | 'faster' | 'same' | 'inconclusive';
const OF_VERDICT = {
  DEGRADES: 'slower',
  IMPROVES: 'faster',
  NEUTRAL: 'same',
  INCONCLUSIVE: 'inconclusive',
} as const satisfies Record<TimeRatio['verdict'], Measured>;

function measuredOutcome(
  kind: Measured,
  { ratio, ciLower, ciUpper }: Pick<TimeRatio, 'ratio' | 'ciLower' | 'ciUpper'>,
): Outcome & { detail: string } {
  switch (kind) {
    case 'slower':
      return {
        kind,
        label: 'Slower',
        tone: 'danger',
        icon: 'arrow-down',
        detail: `${factor(ratio)} · ${range(ciLower, ciUpper)}`,
      };
    case 'faster':
      return {
        kind,
        label: 'Faster',
        tone: 'success',
        icon: 'arrow-up',
        detail: `${factor(1 / ratio)} · ${range(1 / ciUpper, 1 / ciLower)}`,
      };
    case 'same':
      return {
        kind,
        label: 'No difference',
        tone: 'neutral',
        icon: 'minus',
        detail: range(ciLower, ciUpper),
      };
    case 'inconclusive':
      return {
        kind,
        label: 'Inconclusive',
        tone: 'warning',
        icon: 'circle-help',
        detail: range(ciLower, ciUpper),
      };
  }
}

const NAMED_FIELDS = 3;

/** Outcome of a test under equal conditions: another result decides, whatever the speed (ADR 0093). */
export function testOutcomeOf({ outcome, time, differentFields }: VersionTest): Outcome {
  switch (outcome) {
    case 'DIFFERENT_RESULT': {
      const more = differentFields.length - NAMED_FIELDS;
      const names = differentFields.slice(0, NAMED_FIELDS).join(', ') + (more > 0 ? ` and ${more} more` : '');
      return {
        kind: 'different',
        label: 'Different result',
        tone: 'danger',
        icon: 'triangle-alert',
        detail: `${differentFields.length === 1 ? 'Field' : 'Fields'}: ${names}`,
      };
    }
    case 'TOO_NOISY':
      return {
        kind: 'noisy',
        label: 'Too noisy',
        tone: 'warning',
        icon: 'circle-help',
        detail: 'Repeat the test',
      };
    case 'SLOWER':
      return measuredOutcome('slower', time);
    case 'FASTER':
      return measuredOutcome('faster', time);
    case 'NO_DIFFERENCE':
      return measuredOutcome('same', time);
    case 'INCONCLUSIVE':
      return measuredOutcome('inconclusive', time);
  }
}

const REST: [Kind, string][] = [
  ['different', 'with a different result'],
  ['slower', 'slower'],
  ['faster', 'faster'],
  ['same', 'without a difference'],
  ['inconclusive', 'inconclusive'],
  ['noisy', 'too noisy'],
  ['few', 'with too few runs'],
  ['unmeasured', 'not measured'],
  ['one-sided', 'in one version only'],
];

/** One line for the whole comparison: works are counted, never averaged, and a slower one leads. */
export function summaryOf(comparison: VersionComparison): { title: string; rest: string; slower: boolean } {
  const kinds = comparison.works.map((w) => outcomeOf(w, comparison).kind);
  const count = (kind: Kind) => kinds.filter((k) => k === kind).length;
  const all = kinds.length;
  const lead = (['slower', 'faster', 'same'] as const).find((k) => count(k) > 0);
  const n = lead ? count(lead) : 0;
  const title = !lead
    ? 'No verdict yet'
    : lead === 'same'
      ? n === all
        ? 'No difference'
        : `No difference in ${n} of ${all}`
      : `${n} of ${all} ${n === 1 ? 'is' : 'are'} ${lead}`;
  return { title, rest: restOf(kinds, lead), slower: lead === 'slower' };
}

function restOf(kinds: readonly Kind[], lead?: Kind): string {
  return REST.map(([kind, text]) => ({ kind, text, n: kinds.filter((k) => k === kind).length }))
    .filter(({ kind, n }) => kind !== lead && n > 0)
    .map(({ text, n }) => `${n} ${text}`)
    .join(', ');
}

/** The answer of the tests: one that is worse is enough to stop a release. */
export function testSummaryOf({ tests }: VersionTests): { title: string; rest: string; slower: boolean } {
  const kinds = tests.map((t) => testOutcomeOf(t).kind);
  const worse = kinds.some((k) => k === 'different' || k === 'slower');
  const open = kinds.some((k) => k === 'inconclusive' || k === 'noisy');
  return {
    title: worse ? 'Do not release yet' : open ? 'No clear answer yet' : 'Nothing became worse',
    rest: restOf(kinds),
    slower: worse,
  };
}

/** A row of the table: figures of both versions and what they mean. */
export interface Row {
  key: string;
  work: ComparedWork;
  outcome: Outcome;
  /** Only of a test under equal conditions. */
  test?: VersionTest;
}

export const rowsOf = (comparison: VersionComparison): Row[] =>
  comparison.works.map((work) => ({ key: work.name, work, outcome: outcomeOf(work, comparison) }));

export const testRowsOf = ({ tests }: VersionTests): Row[] =>
  tests.map((test) => ({
    key: `${test.measure} ${test.scenario ?? ''}`,
    work: {
      name: test.measure,
      before: test.before,
      after: test.after,
      statements: changeOf(test.before.statementsPerRun, test.after.statementsPerRun),
    },
    outcome: testOutcomeOf(test),
    test,
  }));

/** Both versions did exactly the same work, so every difference counts. */
const changeOf = (before: number, after: number): NonNullable<ComparedWork['statements']> =>
  after === before ? 'SAME' : after > before ? 'MORE' : 'FEWER';

/** Normal runs, runs of the tests, or a test of both versions under equal conditions. */
export type Runs = VersionSource | 'VERIFIED';

export interface Choice {
  before: string | null;
  after: string | null;
  runs: Runs | null;
}

export interface Chosen {
  runs: Runs;
  /** Versions to choose from on each side. */
  befores: string[];
  afters: string[];
  before: string | null;
  after: string | null;
  /** The tested pair to show or to offer; null without any test. */
  tested: TestedVersions | null;
}

/**
 * What to compare: the choice in the address where it still exists, otherwise what proves most: a test under equal
 * conditions, then runs of the tests, whose work is alike, then normal runs.
 */
export function choose(
  versions: readonly ApplicationVersion[],
  pairs: readonly TestedVersions[],
  picked: Choice,
): Chosen {
  const of = (source: VersionSource) => versions.filter((v) => v.source === source).map((v) => v.version);
  const tested =
    pairs.find((p) => p.before === picked.before && p.after === picked.after) ??
    pairs.find((p) => p.before === picked.before) ??
    pairs.find((p) => p.after === picked.after) ??
    pairs[0] ??
    null;
  const sources: VersionSource[] = ['TESTS', 'APPLICATION'];
  const runs =
    (picked.runs === 'VERIFIED' && !tested ? null : picked.runs) ??
    (tested ? 'VERIFIED' : undefined) ??
    sources.find((s) => of(s).length > 1) ??
    sources.find((s) => of(s).length > 0) ??
    'TESTS';
  if (runs === 'VERIFIED' && tested)
    return {
      runs,
      befores: [...new Set(pairs.map((p) => p.before))],
      afters: pairs.filter((p) => p.before === tested.before).map((p) => p.after),
      before: tested.before,
      after: tested.after,
      tested,
    };
  const options = of(runs === 'VERIFIED' ? 'TESTS' : runs);
  return { runs, befores: options, afters: options, ...lastTwo(options, picked), tested };
}

/** The picked versions where they exist, otherwise the last used version against the one used before it. */
function lastTwo(options: string[], picked: Choice): { before: string | null; after: string | null } {
  const known = (version: string | null) => (version !== null && options.includes(version) ? version : null);
  const pickedBefore = known(picked.before);
  const pickedAfter = known(picked.after);
  const after =
    pickedAfter !== null && pickedAfter !== pickedBefore
      ? pickedAfter
      : (options.find((v) => v !== pickedBefore) ?? null);
  const before =
    pickedBefore ??
    options.slice(options.indexOf(after ?? '') + 1)[0] ??
    options.find((v) => v !== after) ??
    null;
  return { before, after };
}
