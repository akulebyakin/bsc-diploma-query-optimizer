import type { ApplicationVersion, ComparedWork, TimeRatio, VersionComparison } from '@/shared/api';
import type { VersionSource } from '@/entities/project';
import type { ChipTone, IconName } from '@/shared/ui';

type Kind = 'slower' | 'faster' | 'same' | 'inconclusive' | 'few' | 'unmeasured' | 'one-sided';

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
  const { ratio, ciLower, ciUpper } = measured;
  const of = (text: string) => (work.response ? text : `${text} · database time`);
  const factor = (value: number) => `${value.toFixed(value < 10 ? 1 : 0)}×`;
  switch (work.verdict) {
    case 'DEGRADES':
      return {
        kind: 'slower',
        label: 'Slower',
        tone: 'danger',
        icon: 'arrow-down',
        detail: of(`${factor(ratio)} · ${range(ciLower, ciUpper)}`),
      };
    case 'IMPROVES':
      return {
        kind: 'faster',
        label: 'Faster',
        tone: 'success',
        icon: 'arrow-up',
        detail: of(`${factor(1 / ratio)} · ${range(1 / ciUpper, 1 / ciLower)}`),
      };
    case 'NEUTRAL':
      return {
        kind: 'same',
        label: 'No difference',
        tone: 'neutral',
        icon: 'minus',
        detail: of(range(ciLower, ciUpper)),
      };
    case 'INCONCLUSIVE':
      return {
        kind: 'inconclusive',
        label: 'Inconclusive',
        tone: 'warning',
        icon: 'circle-help',
        detail: of(range(ciLower, ciUpper)),
      };
  }
}

const REST: [Kind, string][] = [
  ['faster', 'faster'],
  ['same', 'without a difference'],
  ['inconclusive', 'inconclusive'],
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
  const rest = REST.filter(([kind]) => kind !== lead && count(kind) > 0)
    .map(([kind, text]) => `${count(kind)} ${text}`)
    .join(', ');
  return { title, rest, slower: lead === 'slower' };
}

export interface Choice {
  before: string | null;
  after: string | null;
  source: VersionSource | null;
}

/**
 * What to compare: the choice in the address where it still exists, otherwise the last used version against the one
 * used before it. Tests come first, because their runs are alike; the other source is taken when only it has a pair.
 */
export function choose(
  versions: readonly ApplicationVersion[],
  picked: Choice,
): { source: VersionSource; options: string[]; before: string | null; after: string | null } {
  const of = (source: VersionSource) => versions.filter((v) => v.source === source).map((v) => v.version);
  const sources: VersionSource[] = ['TESTS', 'APPLICATION'];
  const source =
    picked.source ??
    sources.find((s) => of(s).length > 1) ??
    sources.find((s) => of(s).length > 0) ??
    'TESTS';
  const options = of(source);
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
  return { source, options, before, after };
}
