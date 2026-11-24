import { z } from 'zod';
import { V } from '@/shared/config/messages';
import { emailField } from '@/shared/lib/validation';

/** SCR-13 "Add user": V-01, V-02 (e-mail), V-13 (full name), V-14 (roles), V-15 (temporary password). */
export const addUserSchema = z.object({
  email: emailField(V.V01_USER),
  fullName: z.string().trim().min(1, V.V13).max(200, V.V13),
  roles: z.array(z.enum(['DEVELOPER', 'TECH_LEAD', 'DBA', 'ADMINISTRATOR'])).min(1, V.V14),
  temporaryPassword: z.string().min(12, V.V15),
});

export type AddUserValues = z.infer<typeof addUserSchema>;
