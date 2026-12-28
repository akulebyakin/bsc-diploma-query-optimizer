import { useEffect } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import { Icon } from '@/shared/ui';
import { useVerification } from '../api/verifications';
import styles from './TestProgress.module.css';

const STEPS = [
  'Starting a copy of the database',
  'Preparing it without and with the fix',
  'Running the queries',
  'Comparing the times',
];

/** What the running test does right now, the same block on the problem and in the plan (ADR 0107). */
export function TestProgress({ id }: { id: number }) {
  const client = useQueryClient();
  const v = useVerification(id, 2000).data;
  const over = v !== undefined && v.status !== 'QUEUED' && v.status !== 'RUNNING';
  useEffect(() => {
    if (!over) return;
    void client.invalidateQueries({
      predicate: (q) =>
        ['fix-plan', 'suggestions', 'suggestion', 'verifications', 'problem'].includes(String(q.queryKey[0])),
    });
  }, [client, over]);
  const running = v?.status === 'RUNNING';
  const step = running ? (v.step ?? 1) : 0;
  // step 3 alternates between both variants, so its runs are counted over both (ADR 0103)
  const runs = (v?.repetitions ?? 10) * 2;
  const run = Math.min(v?.run ?? 0, runs);
  const ahead = Math.max(0, (v?.queuePosition ?? 1) - 1);
  const text = running
    ? `${STEPS[step - 1]}${step === 3 && run ? `, ${run} of ${runs}` : ''}`
    : over
      ? 'Reading the result'
      : ahead
        ? `Waiting for ${ahead} other ${ahead === 1 ? 'test' : 'tests'}`
        : 'Starting the test';
  const part = (n: number) => (over || n < step ? 1 : n > step ? 0 : step === 3 ? run / runs : 0.5);
  return (
    <div className={styles.box}>
      <div className={styles.head}>
        <Icon name="loader-circle" />
        <b>{text}</b>
      </div>
      <div
        className={styles.bar}
        role="progressbar"
        aria-label="Test progress"
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={Math.round((STEPS.reduce((sum, _, i) => sum + part(i + 1), 0) / STEPS.length) * 100)}
        aria-valuetext={text}
      >
        {STEPS.map((s, i) => (
          <span key={s}>
            <i style={{ width: `${part(i + 1) * 100}%` }} />
          </span>
        ))}
      </div>
    </div>
  );
}
