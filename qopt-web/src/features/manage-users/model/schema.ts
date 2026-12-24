import { z } from 'zod';
import { I, V } from '@/shared/config/messages';
import { emailField } from '@/shared/lib/validation';

/** SCR-13 "Add user": V-01, V-02 (e-mail), V-13 (full name), V-14 (roles), V-15 (temporary password). */
export const addUserSchema = z.object({
  email: emailField(V.V01_USER),
  fullName: z.string().trim().min(1, V.V13).max(200, V.V13),
  roles: z.array(z.enum(['DEVELOPER', 'TECH_LEAD', 'DBA', 'ADMINISTRATOR'])).min(1, V.V14),
  // the realm's password policy (ADR 0072); a symbol is anything but a letter or a digit, as in Keycloak
  temporaryPassword: z
    .string()
    .min(7, V.V15)
    .regex(/[A-Za-z]/, V.V15)
    .regex(/[^\p{L}\p{Nd}]/u, V.V15),
});

export type AddUserValues = z.infer<typeof addUserSchema>;

/**
 * SCR-13 "Change roles" (ADR 0038): V-14, and the own account keeps ADMINISTRATOR (I-13), as the server checks
 * (409 OWN_ACCOUNT).
 */
export function changeRolesSchema(ownAccount: boolean) {
  return z.object({
    roles: z
      .array(z.enum(['DEVELOPER', 'TECH_LEAD', 'DBA', 'ADMINISTRATOR']))
      .min(1, V.V14)
      .refine((roles) => !ownAccount || roles.includes('ADMINISTRATOR'), I.I13),
  });
}

export type ChangeRolesValues = z.infer<ReturnType<typeof changeRolesSchema>>;
