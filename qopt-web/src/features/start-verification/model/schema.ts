import { z } from 'zod';
import { V } from '@/shared/config/messages';

/**
 * SCR-07: workload, database copy, runs; runs a whole number from 10 to 50 (V-07, V-08); a database copy (V-09).
 * `scenarioVersionId` is a stored scenario version or '' for the default settings (ADR 0042).
 */
export const verifySchema = z.object({
  workloadId: z.string().min(1, 'Select a workload.'),
  snapshotId: z
    .string()
    .min(1, V.V09)
    .transform((v) => Number(v)),
  repetitions: z
    .string()
    .trim()
    .min(1, { error: V.V07, abort: true })
    .regex(/^\d+$/, { error: V.V08, abort: true })
    .transform((v) => Number(v))
    .refine((n) => n >= 10 && n <= 50, V.V08),
  scenarioVersionId: z
    .string()
    .optional()
    .transform((v) => (v ? Number(v) : null)),
});

export type VerifyInput = z.input<typeof verifySchema>;
export type VerifyOutput = z.output<typeof verifySchema>;
