import { z } from 'zod';
import { V } from '@/shared/config/messages';
import { emailField } from '@/shared/lib/validation';

export const signInSchema = z.object({
  email: emailField(),
  password: z.string().min(1, V.V03),
});

export type SignInValues = z.infer<typeof signInSchema>;
