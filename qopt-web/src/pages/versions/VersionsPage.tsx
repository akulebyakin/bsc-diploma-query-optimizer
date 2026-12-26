import { useEffect } from 'react';
import { useSearchParams } from 'react-router';
import { useProjectId, useVersionComparison, useVersions, type VersionSource } from '@/entities/project';
import type { VersionComparison } from '@/shared/api';
import { VERSIONS } from '@/shared/config/messages';
import { cx } from '@/shared/lib/cx';
import { useDevice } from '@/shared/lib/device';
import { useDelayedFlag } from '@/shared/lib/hooks';
import { Chip, EmptyState, InfoTip, InlineError, PageHeader, SelectField, SkeletonRows } from '@/shared/ui';
import { choose, summaryOf } from './comparison';
import { Legend, WorkList, WorkTable } from './Works';
import styles from './VersionsPage.module.css';

const SOURCES: { value: VersionSource; label: string }[] = [
  { value: 'TESTS', label: 'Tests' },
  { value: 'APPLICATION', label: 'In use' },
];

/** "Versions": what became slower or faster between two versions of the application (ADR 0090). */
export function VersionsPage() {
  const projectId = useProjectId();
  const [params, setParams] = useSearchParams();
  const device = useDevice();
  const phone = device.widthClass === 'mobile' || device.widthClass === 'watch';
  const versions = useVersions(projectId);
  const { source, options, before, after } = choose(versions.data ?? [], {
    before: params.get('before'),
    after: params.get('after'),
    source: SOURCES.find((s) => s.value === params.get('source'))?.value ?? null,
  });
  const comparison = useVersionComparison(projectId, { before, after, source });
  const failed = versions.isError ? versions : comparison.isError ? comparison : null;
  const skeleton = useDelayedFlag(versions.isPending || (comparison.isPending && before !== null));

  useEffect(() => {
    document.title = 'Versions - Query Optimizer';
  }, []);

  const pick = (choice: { before?: string | null; after?: string | null; source?: VersionSource }) => {
    const next = new URLSearchParams();
    for (const [key, value] of Object.entries({ before, after, source, ...choice }))
      if (value !== null) next.set(key, value);
    setParams(next, { replace: true });
  };
  const versionOptions = options.map((v) => ({ value: v, label: v }));
  const nothingYet = versions.data?.length === 0;

  const selects =
    versions.data && !nothingYet ? (
      <div
        className={cx(styles.selects, phone && styles.phoneSelects)}
        role="group"
        aria-label="What to compare"
      >
        {before !== null && after !== null ? (
          <>
            <SelectField
              label="Before"
              value={before}
              options={versionOptions}
              // the version chosen on the other side changes places with this one
              onChange={(e) =>
                pick({ before: e.target.value, after: e.target.value === after ? before : after })
              }
            />
            <SelectField
              label="After"
              value={after}
              options={versionOptions}
              onChange={(e) =>
                pick({ after: e.target.value, before: e.target.value === before ? after : before })
              }
            />
          </>
        ) : null}
        <SelectField
          label="Runs"
          value={source}
          options={SOURCES}
          onChange={(e) => pick({ source: e.target.value as VersionSource, before: null, after: null })}
        />
      </div>
    ) : undefined;

  return (
    <>
      <PageHeader title="Versions" actions={phone ? undefined : selects} />
      {phone ? selects : null}
      {failed ? (
        <InlineError noun="versions" onRetry={() => void failed.refetch()} retrying={failed.isFetching} />
      ) : !versions.data ? (
        skeleton ? (
          <SkeletonRows rows={5} label="Loading versions" />
        ) : null
      ) : nothingYet ? (
        <section className={styles.empty} aria-labelledby="versions-empty">
          <h2 id="versions-empty">{VERSIONS.EMPTY_TITLE}</h2>
          <p>{VERSIONS.EMPTY_TEXT}</p>
        </section>
      ) : before === null || after === null ? (
        <EmptyState message={after === null ? VERSIONS.NO_RUNS : VERSIONS.ONE_VERSION(after)} />
      ) : !comparison.data ? (
        skeleton ? (
          <SkeletonRows rows={5} label="Loading the comparison" />
        ) : null
      ) : comparison.data.works.length === 0 ? (
        <EmptyState message={VERSIONS.NO_WORK} />
      ) : (
        <div className={styles.result} aria-busy={comparison.isFetching || undefined}>
          <Overall comparison={comparison.data} />
          {phone ? (
            <>
              <Legend works={comparison.data.works} />
              <WorkList comparison={comparison.data} />
            </>
          ) : (
            <>
              <WorkTable comparison={comparison.data} />
              <Legend works={comparison.data.works} />
            </>
          )}
        </div>
      )}
    </>
  );
}

/** The answer in one line, and how much the numbers prove. */
function Overall({ comparison }: { comparison: VersionComparison }) {
  const { title, rest, slower } = summaryOf(comparison);
  const tests = comparison.evidence === 'TWO_TEST_RUNS';
  return (
    <section className={styles.overall} aria-label="Overall">
      <div className={styles.overallText}>
        <h2 className={cx(styles.overallTitle, slower && styles.slower)}>{title}</h2>
        {rest ? <p>{rest}</p> : null}
      </div>
      <span className={styles.evidence}>
        <Chip label={tests ? 'Two test runs' : 'Measured in use'} tone="info" icon="clock" />
        <InfoTip label="What this proves">
          {tests ? VERSIONS.TWO_TEST_RUNS : VERSIONS.MEASURED_IN_USE}
        </InfoTip>
      </span>
    </section>
  );
}
