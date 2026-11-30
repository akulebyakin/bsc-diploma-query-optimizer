import { useMemo } from 'react';
import { Link, useNavigate, useSearchParams } from 'react-router';
import { useProjectId } from '@/entities/project';
import {
  SuggestionStatusChip,
  suggestionKinds,
  suggestionStatuses,
  useSuggestions,
  VerdictChip,
  verdicts,
} from '@/entities/suggestion';
import type { SuggestionKind, SuggestionStatus, SuggestionSummary, Verdict } from '@/shared/api';
import { E } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { formatDate } from '@/shared/lib/format';
import { useDelayedFlag } from '@/shared/lib/hooks';
import {
  Button,
  EmptyState,
  FilterSelect,
  InlineError,
  PageHeader,
  SkeletonRows,
  Table,
  tableStyles,
} from '@/shared/ui';
import styles from './SuggestionsPage.module.css';

/**
 * SCR-10 Suggestions: the tech lead's queue of decisions (SC3.1). Filter Status = Tested lists what waits for a
 * decision; tested rows open the result with the decision panel, others open the problem.
 */
export function SuggestionsPage() {
  const projectId = useProjectId();
  const navigate = useNavigate();
  const [params, setParams] = useSearchParams();
  const suggestions = useSuggestions(projectId);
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
  const visible = useMemo(
    () =>
      (suggestions.data ?? []).filter(
        (s) =>
          (!status || s.status === status) &&
          (!kind || s.kind === kind) &&
          (!verdict || s.verdict === verdict),
      ),
    [suggestions.data, status, kind, verdict],
  );
  const target = (s: SuggestionSummary) =>
    s.lastVerificationId && s.verdict
      ? paths.verification(projectId, s.lastVerificationId)
      : paths.problem(projectId, s.problemId);

  return (
    <>
      <PageHeader
        title="Suggestions"
        subtitle="Fixes proposed for the problems, with their test results and decisions."
      />
      <div className={styles.filters} role="group" aria-label="Filters">
        <FilterSelect
          label="Status"
          value={status}
          options={[
            { value: '', label: 'All' },
            ...(Object.keys(suggestionStatuses) as SuggestionStatus[]).map((k) => ({
              value: k,
              label: suggestionStatuses[k].label,
            })),
          ]}
          onChange={(v) => set('status', v)}
        />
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
        <Table caption="Suggestions">
          <thead>
            <tr>
              <th scope="col">Suggestion</th>
              <th scope="col">Problem</th>
              <th scope="col">Kind</th>
              <th scope="col">Status</th>
              <th scope="col">Verdict</th>
              <th scope="col" className={tableStyles.num}>
                Speedup
              </th>
              <th scope="col">Last tested</th>
            </tr>
          </thead>
          <tbody>
            {visible.map((s) => (
              <tr key={s.id} className={tableStyles.clickable} onClick={() => void navigate(target(s))}>
                <td>
                  <Link className={tableStyles.rowLink} to={target(s)} onClick={(e) => e.stopPropagation()}>
                    {s.title}
                  </Link>
                </td>
                <td>
                  {s.problemTitle}
                  {s.problemIds.length > 1 ? (
                    <span className={styles.none}>{` and ${s.problemIds.length - 1} more`}</span>
                  ) : null}
                </td>
                <td>{suggestionKinds[s.kind]}</td>
                <td>
                  <SuggestionStatusChip status={s.status} />
                </td>
                <td>
                  {s.verdict ? (
                    <VerdictChip verdict={s.verdict} />
                  ) : (
                    <span className={styles.none}>Not tested</span>
                  )}
                </td>
                <td className={tableStyles.num}>{s.speedup ? `${s.speedup.toFixed(1)}x` : '-'}</td>
                <td>{s.lastTestedAt ? formatDate(s.lastTestedAt) : '-'}</td>
              </tr>
            ))}
          </tbody>
        </Table>
      )}
    </>
  );
}
