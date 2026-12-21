import { zodResolver } from '@hookform/resolvers/zod';
import { useForm } from 'react-hook-form';
import { isApiError, type Profile } from '@/shared/api';
import { ERR } from '@/shared/config/messages';
import { Button, TextField, toast } from '@/shared/ui';
import { useUpdateProfile } from '../api/profile';
import { profileSchema, type ProfileValues } from '../model/schema';
import styles from './ProfileNameForm.module.css';

/** Changes the own full name (ADR 0055). Others see it masked ("A. P."), the administrator in clear. */
export function ProfileNameForm({ profile }: { profile: Profile }) {
  const update = useUpdateProfile();
  const {
    register,
    handleSubmit,
    reset,
    setError,
    formState: { errors, isDirty },
  } = useForm<ProfileValues>({
    resolver: zodResolver(profileSchema),
    mode: 'onTouched',
    values: { fullName: profile.fullName },
  });
  return (
    <form
      className={styles.form}
      noValidate
      onSubmit={(e) =>
        void handleSubmit((values) =>
          update.mutate(values, {
            onSuccess: (saved) => {
              reset({ fullName: saved.fullName });
              toast.success('Name saved.');
            },
            onError: (error) => {
              if (isApiError(error) && error.code === 'VALIDATION_FAILED')
                setError('fullName', { message: 'Enter your full name.' }, { shouldFocus: true });
              else
                toast.error(isApiError(error) && error.status === 0 ? ERR.ERR13 : ERR.ERR19('not available'));
            },
          }),
        )(e)
      }
    >
      <TextField
        label="Full name"
        autoComplete="name"
        maxLength={200}
        hint="Others see your initials, for example in verifications."
        error={errors.fullName?.message}
        {...register('fullName')}
      />
      <div className={styles.actions}>
        <Button variant="primary" type="submit" loading={update.isPending} disabled={!isDirty}>
          Save name
        </Button>
      </div>
    </form>
  );
}
