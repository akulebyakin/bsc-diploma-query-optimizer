import { describe, expect, it } from 'vitest';
import { verifySchema } from './schema';

const issues = (input: Record<string, string>): Record<string, string | undefined> => {
  const r = verifySchema.safeParse(input);
  return r.success ? {} : Object.fromEntries(r.error.issues.map((i) => [String(i.path[0]), i.message]));
};

describe('verifySchema (SCR-07)', () => {
  it('needs the number of runs (V-07) and a database copy (V-09)', () => {
    expect(issues({ workloadId: 'w', snapshotId: '', repetitions: '' })).toEqual({
      repetitions: 'Enter the number of runs.',
      snapshotId: 'Select a database copy.',
    });
  });

  it.each(['9', '51', '10.5', 'ten'])('rejects %s runs (V-08)', (repetitions) => {
    expect(issues({ workloadId: 'w', snapshotId: '1', repetitions }).repetitions).toBe(
      'Enter a whole number from 10 to 50. At least 10 runs are needed for a reliable verdict.',
    );
  });

  it('accepts 10 to 50 runs and converts the values', () => {
    expect(verifySchema.parse({ workloadId: 'w', snapshotId: '1', repetitions: ' 25 ' })).toEqual({
      workloadId: 'w',
      snapshotId: 1,
      repetitions: 25,
      scenarioVersionId: null,
    });
  });

  it('turns a chosen scenario version into its id and the default settings into null (ADR 0042)', () => {
    const base = { workloadId: 'w', snapshotId: '1', repetitions: '10' };
    expect(verifySchema.parse({ ...base, scenarioVersionId: '7' }).scenarioVersionId).toBe(7);
    expect(verifySchema.parse({ ...base, scenarioVersionId: '' }).scenarioVersionId).toBeNull();
  });
});
