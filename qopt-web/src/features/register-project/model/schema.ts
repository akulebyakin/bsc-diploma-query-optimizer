import { z } from 'zod';
import { V } from '@/shared/config/messages';

export const PROJECT_NAME_MAX = 100;

/** SCR-03 name rule: required, not only spaces (V-04); at most 100 characters, typing not blocked (V-05). */
export const projectNameSchema = z.object({
  name: z
    .string()
    .trim()
    .min(1, { error: V.V04, abort: true })
    .superRefine((value, ctx) => {
      if (value.length > PROJECT_NAME_MAX) ctx.addIssue({ code: 'custom', message: V.V05(value.length) });
    }),
});

export type ProjectNameValues = z.input<typeof projectNameSchema>;
