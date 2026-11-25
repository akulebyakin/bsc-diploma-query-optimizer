import { zodResolver } from '@hookform/resolvers/zod';
import { useEffect, useRef, useState } from 'react';
import { useForm } from 'react-hook-form';
import { Banner, Button, TextField } from '@/shared/ui';
import { signInSchema, type SignInValues } from '../model/schema';
import styles from './SignInForm.module.css';

interface SignInFormProps {
  /** Checks the account; resolves to the text of the failure banner (ERR-01, ...) or null when signed in. */
  onSubmit: (values: SignInValues) => Promise<string | null>;
}

/**
 * E-mail and password form of the demo stand-in for the Keycloak login page (ADR 0019): V-01..V-03 under the fields
 * (on leaving a field and on submit), the failure in a focused banner. Real sign-in happens on Keycloak's page.
 */
export function SignInForm({ onSubmit }: SignInFormProps) {
  const banner = useRef<HTMLDivElement>(null);
  const [failure, setFailure] = useState<{ text: string; at: number } | null>(null);
  const [pending, setPending] = useState(false);
  const {
    register,
    handleSubmit,
    formState: { errors },
  } = useForm<SignInValues>({
    resolver: zodResolver(signInSchema),
    mode: 'onTouched',
    defaultValues: { email: '', password: '' },
  });

  useEffect(() => {
    if (failure) banner.current?.focus();
  }, [failure]);

  return (
    <form
      className={styles.form}
      noValidate
      onSubmit={handleSubmit(async (values) => {
        setPending(true);
        try {
          const text = await onSubmit(values);
          setFailure(text ? { text, at: Date.now() } : null);
        } finally {
          setPending(false);
        }
      })}
    >
      {failure ? (
        <Banner ref={banner} tone="error">
          {failure.text}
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
      <Button type="submit" variant="primary" size="large" block loading={pending}>
        Sign in
      </Button>
    </form>
  );
}
