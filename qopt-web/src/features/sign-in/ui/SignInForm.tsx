import { zodResolver } from '@hookform/resolvers/zod';
import { useEffect, useRef } from 'react';
import { useForm } from 'react-hook-form';
import { useSignIn } from '@/entities/session';
import type { CurrentUser } from '@/shared/api';
import { isApiError } from '@/shared/api';
import { ERR } from '@/shared/config/messages';
import { Banner, Button, TextField } from '@/shared/ui';
import { signInSchema, type SignInValues } from '../model/schema';
import styles from './SignInForm.module.css';

function errorText(error: unknown): string | null {
  if (!error) return null;
  if (isApiError(error)) {
    if (error.code === 'ACCOUNT_DEACTIVATED') return ERR.ERR02;
    if (error.code === 'INVALID_CREDENTIALS' || error.status === 422) return ERR.ERR01;
    if (error.status === 0) return ERR.ERR13;
  }
  return ERR.ERR19('not available');
}

/** SCR-01 form: V-01..V-03 under the fields (on leaving a field and on submit), ERR-01/ERR-02 in a banner. */
export function SignInForm({ onSignedIn }: { onSignedIn: (user: CurrentUser) => void }) {
  const signIn = useSignIn();
  const banner = useRef<HTMLDivElement>(null);
  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm<SignInValues>({
    resolver: zodResolver(signInSchema),
    mode: 'onTouched',
    defaultValues: { email: '', password: '' },
  });

  const failure = errorText(signIn.error);
  useEffect(() => {
    if (failure) banner.current?.focus();
  }, [failure, signIn.failureCount, signIn.submittedAt]);

  return (
    <form
      className={styles.form}
      noValidate
      onSubmit={handleSubmit((values) => signIn.mutate(values, { onSuccess: onSignedIn }))}
    >
      {failure ? (
        <Banner ref={banner} tone="error">
          {failure}
        </Banner>
      ) : null}
      <TextField
        label="E-mail address"
        type="email"
        autoComplete="username"
        error={errors.email?.message}
        {...register('email')}
      />
      <TextField
        label="Password"
        type="password"
        autoComplete="current-password"
        revealable
        error={errors.password?.message}
        {...register('password')}
      />
      <Button type="submit" variant="primary" size="large" block loading={signIn.isPending}>
        Sign in
      </Button>
    </form>
  );
}
