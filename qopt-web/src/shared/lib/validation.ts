import { z } from 'zod';
import { V } from '@/shared/config/messages';

/** E-mail rule of V-01/V-02 (name@domain.tld, at most 254 characters), shared by SCR-01 and SCR-13. */
export function emailField(required: string = V.V01) {
  return z
    .string()
    .trim()
    .min(1, { error: required, abort: true })
    .max(254, V.V02)
    .regex(/^[^@\s]+@[^@\s]+\.[^@\s]+$/, V.V02);
}
