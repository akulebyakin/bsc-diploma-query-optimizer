import { z } from 'zod';
import { V } from '@/shared/config/messages';

/** "Won't fix": required reason, 10 to 500 characters (V-23, V-11). */
export const wontFixSchema = z.object({
  reason: z
    .string()
    .trim()
    .superRefine((value, ctx) => {
      if (value.length < 10) ctx.addIssue({ code: 'custom', message: V.V23 });
      else if (value.length > 500) ctx.addIssue({ code: 'custom', message: V.V11(value.length) });
    }),
});
