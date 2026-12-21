import { useMemo } from 'react';
import { Link, useNavigate } from 'react-router';
import { useProjectId } from '@/entities/project';
import { VerdictChip, verdicts } from '@/entities/suggestion';
import { useVerifications, VerificationStatusChip, verificationStatuses } from '@/entities/verification';
import type { ChipTone } from '@/shared/ui';
import type { Verdict, VerificationSummary } from '@/shared/api';
import { E } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { formatDate } from '@/shared/lib/format';
import { useDelayedFlag } from '@/shared/lib/hooks';
import {
  ButtonLink,
  EmptyState,
  InlineError,
  PageHeader,
  SkeletonRows,
  Table,
  tableStyles,
} from '@/shared/ui';
import styles from './VerificationsPage.module.css';

const VERDICT_ORDER: Verdict[] = ['IMPROVES', 'INCONCLUSIVE', 'NEUTRAL', 'DEGRADES'];

interface Tally {
  key: string;
  label: string;
  tone: ChipTone;
  count: number;
}

/** Finished verifications by verdict, then those that failed or are still running (ADR 0061). */
function tally(list: VerificationSummary[]): Tally[] {
  const out: Tally[] = VERDICT_ORDER.map((v) => ({
    key: v,
    label: verdicts[v].label,
    tone: verdicts[v].tone,
    count: list.filter((x) => x.verdict === v).length,
  }));
  const failed = list.filter((x) => x.status === 'FAILED' || x.status === 'REFUSED').length;
  out.push({ key: 'FAILED', label: verificationStatuses.FAILED.label, tone: 'danger', count: failed });
  const running = list.filter((x) => x.status === 'RUNNING' || x.status === 'QUEUED').length;
  out.push({ key: 'RUNNING', label: verificationStatuses.RUNNING.label, tone: 'info', count: running });
  return out.filter((t) => t.count > 0 || t.key === 'IMPROVES');
}

/** SCR-11 Verifications: running rows open SCR-08, finished rows SCR-09. */
export function VerificationsPage() {
  const projectId = useProjectId();
  const navigate = useNavigate();
  const list = useVerifications(projectId);
  const skeleton = useDelayedFlag(list.isPending);
  const tiles = useMemo(() => tally(list.data ?? []), [list.data]);

  return (
    <>
      <PageHeader
        title="Verifications"
        info="Replays of suggestions on a database copy, newest first."
        actions={
          <ButtonLink to={paths.report(projectId)} icon="file-chart-column">
            Project report
          </ButtonLink>
        }
      />
      {list.data && list.data.length > 0 ? (
        <ul className={styles.tiles} aria-label="Verifications by result">
          {tiles.map((t) => (
            <li key={t.key} className={styles.tile}>
              <span
                className={styles.count}
                style={{ background: `var(--color-${t.tone}-bg)`, color: `var(--color-${t.tone}-text)` }}
              >
                {t.count}
              </span>
              <span className={styles.label}>{t.label}</span>
            </li>
          ))}
        </ul>
      ) : null}
      {list.isError ? (
        <InlineError noun="verifications" onRetry={() => void list.refetch()} retrying={list.isFetching} />
      ) : list.isPending ? (
        skeleton ? (
          <SkeletonRows label="Loading verifications" />
        ) : null
      ) : list.data.length === 0 ? (
        <EmptyState
          message={E.E07}
          action={
            <ButtonLink to={paths.suggestions(projectId)} variant="primary">
              Go to suggestions
            </ButtonLink>
          }
        />
      ) : (
        <Table caption="Verifications" stack>
          <thead className={styles.head}>
            <tr>
              <th scope="col">Suggestion</th>
              <th scope="col">Verdict</th>
              <th scope="col" className={tableStyles.num}>
                Requested
              </th>
            </tr>
          </thead>
          <tbody>
            {list.data.map((v) => {
              const href = paths.verification(projectId, v.id);
              return (
                <tr key={v.id} className={tableStyles.clickable} onClick={() => void navigate(href)}>
                  <td>
                    <Link className={tableStyles.rowLink} to={href} onClick={(e) => e.stopPropagation()}>
                      {v.suggestionTitle}
                    </Link>
                  </td>
                  <td data-label="Verdict">
                    {v.verdict ? (
                      <VerdictChip verdict={v.verdict} />
                    ) : (
                      <VerificationStatusChip status={v.status} />
                    )}
                  </td>
                  <td className={`${tableStyles.num} ${styles.requested}`} data-label="Requested">
                    {[v.requestedBy, formatDate(v.requestedAt)].filter(Boolean).join(' · ')}
                  </td>
                </tr>
              );
            })}
          </tbody>
        </Table>
      )}
    </>
  );
}
