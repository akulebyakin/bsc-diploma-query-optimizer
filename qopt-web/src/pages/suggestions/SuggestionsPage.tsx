import { cx } from '@/shared/lib/cx';
import { useMemo, useState } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router';
import { problemTypes, useProblems } from '@/entities/problem';
import { useProjectId } from '@/entities/project';
import { can, useCurrentUser } from '@/entities/session';
import {
  SuggestionStatusChip,
  suggestionKinds,
  suggestionStatuses,
  useSuggestions,
  verdicts,
} from '@/entities/suggestion';
import { AssistantPanel, ExplainSuggestionButton, useAssistantAvailable } from '@/features/ask-assistant';
import type { SuggestionKind, SuggestionStatus, SuggestionSummary, Verdict } from '@/shared/api';
import { E } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { formatDate } from '@/shared/lib/format';
import { useDelayedFlag } from '@/shared/lib/hooks';
import {
  Button,
  ButtonLink,
  EmptyState,
  FilterSelect,
  InlineError,
  Meter,
  PageHeader,
  SkeletonRows,
  Table,
  tableStyles,
  toneColor,
} from '@/shared/ui';
import styles from './SuggestionsPage.module.css';

/** The order of the status pipeline (ADR 0061): from proposed to decided. */
const STAGES: { status: SuggestionStatus; color: string }[] = [
  { status: 'UNVERIFIED', color: 'var(--color-chart-other)' },
  { status: 'VERIFIED', color: 'var(--color-action-primary)' },
  { status: 'ACCEPTED', color: 'var(--color-success-strong)' },
  { status: 'REJECTED', color: 'var(--color-danger-strong)' },
];

/** Speedups up to 5× fill the bar; the mark at a fifth of it is 1.0× (no change). */
const SCALE = 5;

/** Fastest tested first, untested last (ADR 0061). */
const bySpeedup = (a: SuggestionSummary, b: SuggestionSummary) => (b.speedup ?? -1) - (a.speedup ?? -1);

/**
 * SCR-10 Suggestions: the tech lead's queue of decisions (SC3.1). The status bar on top is also the status filter;
 * tested rows open the result with the decision panel, others open the problem.
 */
export function SuggestionsPage() {
  const projectId = useProjectId();
  const navigate = useNavigate();
  const user = useCurrentUser();
  const mayVerify = can(user, 'verify');
  const assistant = useAssistantAvailable();
  const [explained, setExplained] = useState<SuggestionSummary | null>(null);
  const [params, setParams] = useSearchParams();
  const suggestions = useSuggestions(projectId);
  const problems = useProblems(projectId, '30d');
  const skeleton = useDelayedFlag(suggestions.isPending);
  const status = params.get('status') ?? '';
  const kind = params.get('kind') ?? '';
  const verdict = params.get('verdict') ?? '';
  const set = (key: string, value: string) => {
    const next = new URLSearchParams(params);
    if (value) next.set(key, value);
    else next.delete(key);
    setParams(next, { replace: true });
  };
  const typeOf = useMemo(
    () => new Map((problems.data?.items ?? []).map((p) => [p.id, p.type])),
    [problems.data],
  );
  const counts = useMemo(() => {
    const c: Record<SuggestionStatus, number> = { UNVERIFIED: 0, VERIFIED: 0, ACCEPTED: 0, REJECTED: 0 };
    for (const s of suggestions.data ?? []) c[s.status] += 1;
    return c;
  }, [suggestions.data]);
  const visible = useMemo(
    () =>
      (suggestions.data ?? [])
        .filter(
          (s) =>
            (!status || s.status === status) &&
            (!kind || s.kind === kind) &&
            (!verdict || s.verdict === verdict),
        )
        .sort(bySpeedup),
    [suggestions.data, status, kind, verdict],
  );
  const target = (s: SuggestionSummary) =>
    s.lastVerificationId && s.verdict
      ? paths.verification(projectId, s.lastVerificationId)
      : paths.problem(projectId, s.problemId);
  const total = suggestions.data?.length ?? 0;

  return (
    <>
      <PageHeader
        title="Suggestions"
        info="Fixes proposed for the problems, with their test results and decisions."
        actions={
          <div className={styles.filters} role="group" aria-label="Filters">
            <FilterSelect
              label="Kind"
              value={kind}
              options={[
                { value: '', label: 'All' },
                ...(Object.keys(suggestionKinds) as SuggestionKind[]).map((k) => ({
                  value: k,
                  label: suggestionKinds[k],
                })),
              ]}
              onChange={(v) => set('kind', v)}
            />
            <FilterSelect
              label="Verdict"
              value={verdict}
              options={[
                { value: '', label: 'All' },
                ...(Object.keys(verdicts) as Verdict[]).map((k) => ({ value: k, label: verdicts[k].label })),
              ]}
              onChange={(v) => set('verdict', v)}
            />
            {status || kind || verdict ? (
              <Button variant="ghost" onClick={() => setParams(new URLSearchParams(), { replace: true })}>
                Clear filters
              </Button>
            ) : null}
          </div>
        }
      />
      {total > 0 ? (
        <section className={styles.pipeline} aria-label="Suggestions by status">
          <div
            className={styles.pipelineBar}
            role="img"
            aria-label={`${total} suggestions: ${STAGES.map((st) => `${counts[st.status]} ${suggestionStatuses[st.status].label.toLowerCase()}`).join(', ')}`}
          >
            {STAGES.filter((st) => counts[st.status] > 0).map((st) => (
              <span key={st.status} style={{ flex: counts[st.status], background: st.color }} />
            ))}
          </div>
          <div
            className={styles.stages}
            role="group"
            aria-label="Status"
            style={{
              gridTemplateColumns: STAGES.map((st) => `${Math.max(1, counts[st.status])}fr`).join(' '),
            }}
          >
            {STAGES.map((st) => (
              <button
                key={st.status}
                type="button"
                className={styles.stage}
                aria-pressed={status === st.status}
                onClick={() => set('status', status === st.status ? '' : st.status)}
              >
                <span className={styles.stageCount}>{counts[st.status]}</span>
                <span className={styles.stageLabel}>
                  <span className={styles.swatch} style={{ background: st.color }} />
                  {suggestionStatuses[st.status].label}
                </span>
              </button>
            ))}
          </div>
        </section>
      ) : null}
      {suggestions.isError ? (
        <InlineError
          noun="suggestions"
          onRetry={() => void suggestions.refetch()}
          retrying={suggestions.isFetching}
        />
      ) : suggestions.isPending ? (
        skeleton ? (
          <SkeletonRows label="Loading suggestions" />
        ) : null
      ) : suggestions.data.length === 0 ? (
        <EmptyState message={E.E06} />
      ) : visible.length === 0 ? (
        <EmptyState
          message="No suggestions match these filters."
          action={
            <Button onClick={() => setParams(new URLSearchParams(), { replace: true })}>Clear filters</Button>
          }
        />
      ) : (
        <Table caption="Suggestions" stack>
          <thead>
            <tr>
              <th scope="col">Suggestion</th>
              <th scope="col" className={styles.problemCol}>
                Problem
              </th>
              <th scope="col">Status</th>
              <th scope="col" aria-sort="descending" className={styles.sorted}>
                Speedup ↓
              </th>
              <th scope="col" className={tableStyles.num}>
                Last tested
              </th>
            </tr>
          </thead>
          <tbody>
            {visible.map((s) => {
              const type = typeOf.get(s.problemId);
              const v = s.verdict ? verdicts[s.verdict] : null;
              const canVerify = mayVerify && s.status === 'UNVERIFIED' && !s.lastVerificationId;
              return (
                <tr key={s.id} className={tableStyles.clickable} onClick={() => void navigate(target(s))}>
                  <td>
                    <Link className={tableStyles.rowLink} to={target(s)} onClick={(e) => e.stopPropagation()}>
                      {s.title}
                    </Link>
                    <span className={styles.sub}>
                      {suggestionKinds[s.kind]}
                      {/* A click here explains the suggestion, it does not open the row. */}
                      <span onClick={(e) => e.stopPropagation()} role="presentation">
                        <ExplainSuggestionButton
                          projectId={projectId}
                          problemId={s.problemId}
                          suggestionId={s.id}
                          title={s.title}
                          onOpen={() => setExplained(s)}
                        />
                      </span>
                    </span>
                  </td>
                  <td className={cx(styles.problem, styles.problemCol)}>
                    {type ? (
                      <span
                        className={styles.swatch}
                        style={{ background: toneColor(problemTypes[type].tone) }}
                        aria-hidden="true"
                      />
                    ) : null}
                    {s.problemTitle}
                    {s.problemIds.length > 1 ? (
                      <span className={styles.none}>{` and ${s.problemIds.length - 1} more`}</span>
                    ) : null}
                  </td>
                  <td data-label="Status">
                    <SuggestionStatusChip status={s.status} />
                  </td>
                  <td data-label="Speedup">
                    {v && s.speedup ? (
                      <span className={styles.speedup}>
                        <Meter
                          value={s.speedup / SCALE}
                          color={toneColor(v.tone)}
                          width="8.75rem"
                          thick
                          className={styles.speedupBar}
                        />
                        <span
                          className={styles.speedupValue}
                          style={{ color: `var(--color-${v.tone}-text)` }}
                        >
                          {`${s.speedup.toFixed(1)}×`}
                        </span>
                        <span className={styles.verdict} style={{ color: `var(--color-${v.tone}-text)` }}>
                          {v.label}
                        </span>
                      </span>
                    ) : canVerify ? (
                      <ButtonLink
                        to={paths.verify(projectId, s.id)}
                        variant="secondary"
                        className={styles.verify}
                        onClick={(e) => e.stopPropagation()}
                      >
                        Verify
                      </ButtonLink>
                    ) : (
                      <span className={styles.none}>{v ? v.label : 'Not tested'}</span>
                    )}
                  </td>
                  <td className={tableStyles.num} data-label="Last tested">
                    {s.lastTestedAt ? formatDate(s.lastTestedAt) : '–'}
                  </td>
                </tr>
              );
            })}
          </tbody>
        </Table>
      )}
      {explained ? (
        <AssistantPanel
          open
          onClose={() => setExplained(null)}
          projectId={projectId}
          problemId={explained.problemId}
          suggestionId={explained.id}
          maxLength={assistant.maxLength}
        />
      ) : null}
    </>
  );
}
