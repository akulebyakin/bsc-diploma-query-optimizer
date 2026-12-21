import { z } from 'zod';

/** The own full name: 1 to 200 characters, not only spaces (as ProfileUpdate in the contract). */
export const profileSchema = z.object({
  fullName: z.string().trim().min(1, 'Enter your full name.').max(200, 'Use at most 200 characters.'),
});

export type ProfileValues = z.infer<typeof profileSchema>;
