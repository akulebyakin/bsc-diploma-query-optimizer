import { z } from 'zod';
import { V } from '@/shared/config/messages';

const max500 = (value: string, ctx: z.RefinementCtx) => {
  if (value.length > 500) ctx.addIssue({ code: 'custom', message: V.V11(value.length) });
};

/** Accept: optional note up to 500 characters (V-11). */
export const acceptSchema = z.object({ note: z.string().trim().superRefine(max500) });

/** Reject: required reason, 10 to 500 characters (V-10, V-11). */
export const rejectSchema = z.object({
  reason: z
    .string()
    .trim()
    .superRefine((value, ctx) => {
      if (value.length < 10) ctx.addIssue({ code: 'custom', message: V.V10 });
      else max500(value, ctx);
    }),
});
