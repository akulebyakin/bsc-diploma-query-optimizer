import { useMemo, useState } from 'react';
import { Link } from 'react-router';
import { ProblemStatusChip, ProblemTypeChip, problemTypes, useProblems } from '@/entities/problem';
import { useProject, useProjectId } from '@/entities/project';
import {
  suggestionKinds,
  suggestionStatuses,
  SuggestionStatusChip,
  useSuggestions,
  VerdictChip,
  verdicts,
} from '@/entities/suggestion';
import { useVerifications, VerificationStatusChip, verificationStatuses } from '@/entities/verification';
import { MAX_PAGE_SIZE } from '@/shared/api';
import { paths } from '@/shared/config/routes';
import { formatDateTime, formatSpeedup } from '@/shared/lib/format';
import {
  Button,
  InlineError,
  PageHeader,
  SegmentedControl,
  SkeletonRows,
  Table,
  tableStyles,
} from '@/shared/ui';
import { buildReport, periodLabels, reportCsv, type ReportPeriod } from './model/report';
import styles from './ReportPage.module.css';

const periodOptions = (['24h', '7d', '30d'] as const).map((value) => ({ value, label: periodLabels[value] }));

const labelsOf = (labels: Record<string, { label: string }>): Record<string, string> =>
  Object.fromEntries(Object.entries(labels).map(([k, v]) => [k, v.label]));
const typeLabels = labelsOf(problemTypes);
const statusLabels = labelsOf(suggestionStatuses);
const outcomeLabels = { ...labelsOf(verificationStatuses), ...labelsOf(verdicts) };
const labelIn = (labels: Record<string, string>) => (key: string) => labels[key] ?? key;

function Counts({
  title,
  counts,
  label,
}: {
  title: string;
  counts: Record<string, number>;
  label: (k: string) => string;
}) {
  const total = Object.values(counts).reduce((a, b) => a + b, 0);
  return (
    <div className={styles.count}>
      <dt>{title}</dt>
      <dd>
        <span className={styles.total}>{total}</span>
        {total ? (
          <span className={styles.split}>
            {Object.entries(counts)
              .map(([k, n]) => `${label(k)} ${n}`)
              .join(' · ')}
          </span>
        ) : null}
      </dd>
    </div>
  );
}

function download(name: string, text: string) {
  const url = URL.createObjectURL(new Blob([text], { type: 'text/csv;charset=utf-8' }));
  const a = document.createElement('a');
  a.href = url;
  a.download = name;
  a.click();
  URL.revokeObjectURL(url);
}

/** Report of a project for a period (ADR 0045): problems, suggestions and verifications, as CSV or printed. */
export function ReportPage() {
  const projectId = useProjectId();
  const project = useProject(projectId);
  const [period, setPeriod] = useState<ReportPeriod>('7d');
  const problems = useProblems(projectId, period);
  const suggestions = useSuggestions(projectId);
  const verifications = useVerifications(projectId);

  const report = useMemo(
    () =>
      problems.data && suggestions.data && verifications.data
        ? buildReport(period, new Date(), problems.data.items, suggestions.data, verifications.data)
        : null,
    [period, problems.data, suggestions.data, verifications.data],
  );
  const failed = problems.isError || suggestions.isError || verifications.isError;
  const cut =
    (problems.data?.items.length ?? 0) >= MAX_PAGE_SIZE ||
    (suggestions.data?.length ?? 0) >= MAX_PAGE_SIZE ||
    (verifications.data?.length ?? 0) >= MAX_PAGE_SIZE;
  const name = project.data?.name ?? `Project ${projectId}`;

  return (
    <>
      <PageHeader
        title="Project report"
        subtitle={
          report
            ? `${name}, ${formatDateTime(report.from.toISOString())} to ${formatDateTime(report.to.toISOString())}`
            : name
        }
        breadcrumbs={[
          { label: 'Verifications', to: paths.verifications(projectId) },
          { label: 'Project report' },
        ]}
        actions={
          <div className={styles.actions}>
            <Button
              type="button"
              disabled={!report}
              onClick={() =>
                report && download(`qopt-report-project-${projectId}-${period}.csv`, reportCsv(report))
              }
            >
              Download CSV
            </Button>
            <Button type="button" disabled={!report} onClick={() => window.print()}>
              Print
            </Button>
          </div>
        }
      />
      <div className={styles.period}>
        <SegmentedControl
          legend="Period"
          name="report-period"
          value={period}
          options={periodOptions}
          onChange={setPeriod}
        />
      </div>
      {failed ? (
        <InlineError
          noun="report"
          onRetry={() => {
            void problems.refetch();
            void suggestions.refetch();
            void verifications.refetch();
          }}
          retrying={problems.isFetching || suggestions.isFetching || verifications.isFetching}
        />
      ) : !report ? (
        <SkeletonRows label="Loading report" />
      ) : (
        <div className={styles.report}>
          <dl className={styles.counts} aria-label="Totals">
            <Counts title="Problems" counts={report.counts.problemsByType} label={labelIn(typeLabels)} />
            <Counts
              title="Suggestions"
              counts={report.counts.suggestionsByStatus}
              label={labelIn(statusLabels)}
            />
            <Counts
              title="Verifications"
              counts={report.counts.verificationsByOutcome}
              label={labelIn(outcomeLabels)}
            />
          </dl>
          {cut ? (
            <p className={styles.note}>
              A list has {MAX_PAGE_SIZE} items, the most one request returns; older items may be missing.
            </p>
          ) : null}

          <section aria-labelledby="report-problems">
            <h2 id="report-problems">Problems found in the period</h2>
            {report.problems.length ? (
              <Table caption="Problems found in the period">
                <thead>
                  <tr>
                    <th scope="col">Problem</th>
                    <th scope="col">Type</th>
                    <th scope="col">Status</th>
                    <th scope="col">Endpoint</th>
                    <th scope="col">Last detected</th>
                  </tr>
                </thead>
                <tbody>
                  {report.problems.map((p) => (
                    <tr key={p.id}>
                      <td>
                        <Link to={paths.problem(projectId, p.id)}>{p.title}</Link>
                      </td>
                      <td>
                        <ProblemTypeChip type={p.type} />
                      </td>
                      <td>
                        <ProblemStatusChip status={p.status} />
                      </td>
                      <td className={tableStyles.code}>{p.endpoint}</td>
                      <td>{p.lastDetectedAt ? formatDateTime(p.lastDetectedAt) : '-'}</td>
                    </tr>
                  ))}
                </tbody>
              </Table>
            ) : (
              <p className={styles.note}>No problems found in this period.</p>
            )}
          </section>

          <section aria-labelledby="report-suggestions">
            <h2 id="report-suggestions">Suggestions</h2>
            <p className={styles.note}>For the problems above, or tested in the period.</p>
            {report.suggestions.length ? (
              <Table caption="Suggestions">
                <thead>
                  <tr>
                    <th scope="col">Suggestion</th>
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
                  {report.suggestions.map((s) => (
                    <tr key={s.id}>
                      <td>{s.title}</td>
                      <td>{suggestionKinds[s.kind]}</td>
                      <td>
                        <SuggestionStatusChip status={s.status} />
                      </td>
                      <td>{s.verdict ? <VerdictChip verdict={s.verdict} /> : '-'}</td>
                      <td className={tableStyles.num}>
                        {s.speedup != null ? formatSpeedup(s.speedup) : '-'}
                      </td>
                      <td>{s.lastTestedAt ? formatDateTime(s.lastTestedAt) : '-'}</td>
                    </tr>
                  ))}
                </tbody>
              </Table>
            ) : (
              <p className={styles.note}>No suggestions for this period.</p>
            )}
          </section>

          <section aria-labelledby="report-verifications">
            <h2 id="report-verifications">Verifications requested in the period</h2>
            {report.verifications.length ? (
              <Table caption="Verifications requested in the period">
                <thead>
                  <tr>
                    <th scope="col">Suggestion</th>
                    <th scope="col">Status</th>
                    <th scope="col">Verdict</th>
                    <th scope="col">Requested by</th>
                    <th scope="col">Requested</th>
                  </tr>
                </thead>
                <tbody>
                  {report.verifications.map((v) => (
                    <tr key={v.id}>
                      <td>
                        <Link to={paths.verification(projectId, v.id)}>{v.suggestionTitle}</Link>
                      </td>
                      <td>
                        <VerificationStatusChip status={v.status} />
                      </td>
                      <td>{v.verdict ? <VerdictChip verdict={v.verdict} /> : '-'}</td>
                      <td>{v.requestedBy ?? '-'}</td>
                      <td>{formatDateTime(v.requestedAt)}</td>
                    </tr>
                  ))}
                </tbody>
              </Table>
            ) : (
              <p className={styles.note}>No verifications requested in this period.</p>
            )}
          </section>
        </div>
      )}
    </>
  );
}
