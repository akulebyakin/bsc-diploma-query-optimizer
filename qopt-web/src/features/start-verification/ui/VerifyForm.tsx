import { zodResolver } from '@hookform/resolvers/zod';
import { useRef, useState } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { Link, useNavigate } from 'react-router';
import { can, useCurrentUser } from '@/entities/session';
import { useStartVerification, verificationSteps } from '@/entities/verification';
import { isApiError, type VerificationOptions } from '@/shared/api';
import { ERR } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { formatBytes, formatCount, formatDate } from '@/shared/lib/format';
import { Banner, Button, ButtonLink, Card, Icon, NumberStepper, SelectField, ActionBar } from '@/shared/ui';
import { verifySchema, type VerifyInput, type VerifyOutput } from '../model/schema';
import styles from './VerifyForm.module.css';

interface Props {
  suggestionId: number;
  projectId: number;
  problemHref: string;
  options: VerificationOptions;
}

/** SCR-07 form: workload, database copy, runs per variant; "What happens" updates with the runs (SC2.3, SC2.4). */
export function VerifyForm({ suggestionId, projectId, problemHref, options }: Props) {
  const navigate = useNavigate();
  const user = useCurrentUser();
  const start = useStartVerification(suggestionId);
  const banner = useRef<HTMLDivElement>(null);
  const [failure, setFailure] = useState<{ text: string; link?: { to: string; label: string } } | null>(null);
  const {
    register,
    control,
    handleSubmit,
    watch,
    setError,
    formState: { errors },
  } = useForm<VerifyInput, unknown, VerifyOutput>({
    resolver: zodResolver(verifySchema),
    mode: 'onTouched',
    defaultValues: {
      workloadId: options.workloads[0]?.id ?? '',
      snapshotId: options.snapshots.length === 1 ? String(options.snapshots[0]?.id) : '',
      repetitions: String(options.defaultRepetitions),
    },
  });
  const runs = Number.parseInt(watch('repetitions'), 10);
  const steps = verificationSteps(Number.isNaN(runs) ? options.defaultRepetitions : runs);

  if (options.snapshots.length === 0) {
    return (
      <Banner
        tone="error"
        action={
          can(user, 'addSnapshot') ? (
            <ButtonLink to={paths.snapshots(projectId)} variant="primary">
              Add database copy
            </ButtonLink>
          ) : undefined
        }
      >
        {ERR.ERR05}
      </Banner>
    );
  }

  const onSubmit = handleSubmit((values) => {
    setFailure(null);
    start.mutate(values, {
      onSuccess: (v) => void navigate(paths.verification(projectId, v.id)),
      onError: (error) => {
        if (!isApiError(error)) return;
        if (error.code === 'VERIFICATION_RUNNING') {
          const id = error.problem.runningVerificationId;
          setFailure({
            text: ERR.ERR06,
            ...(id
              ? { link: { to: paths.verification(projectId, id), label: 'Open the running verification' } }
              : {}),
          });
        } else if (error.code === 'NO_WORKLOAD')
          setError('workloadId', { message: ERR.ERR07 }, { shouldFocus: true });
        else if (error.code === 'NO_SNAPSHOT') setFailure({ text: ERR.ERR05 });
        else if (error.status === 403) setFailure({ text: ERR.ERR08 });
        else if (error.status === 0) setFailure({ text: ERR.ERR13 });
        else setFailure({ text: ERR.ERR19(error.problem.reference ?? 'not available') });
        window.requestAnimationFrame(() => banner.current?.focus());
      },
    });
  });

  return (
    <div className={styles.layout}>
      <form className={styles.form} noValidate onSubmit={(e) => void onSubmit(e)}>
        {failure ? (
          <Banner ref={banner} tone="error">
            {failure.text} {failure.link ? <Link to={failure.link.to}>{failure.link.label}</Link> : null}
          </Banner>
        ) : null}
        <SelectField
          label="Workload"
          hint="Values are hidden: the replay uses synthetic values of the same shape."
          error={errors.workloadId?.message}
          options={options.workloads.map((w) => ({
            value: w.id,
            label: `${w.label} - ${formatCount(w.requests)} requests`,
          }))}
          {...register('workloadId')}
        />
        <SelectField
          label="Database copy"
          error={errors.snapshotId?.message}
          placeholder="Select a database copy"
          options={options.snapshots.map((s) => ({
            value: String(s.id),
            label: `${s.fileName.replace(/\.dump$/, '')}, ${formatDate(s.registeredAt)} - ${formatBytes(s.sizeBytes)}`,
          }))}
          {...register('snapshotId')}
        />
        <Controller
          control={control}
          name="repetitions"
          render={({ field }) => (
            <NumberStepper
              label="Runs per variant"
              name={field.name}
              value={field.value}
              min={options.minRepetitions}
              max={options.maxRepetitions}
              hint="More runs give a more certain result but take longer."
              error={errors.repetitions?.message}
              onChange={field.onChange}
              onBlur={field.onBlur}
            />
          )}
        />
        <p className={styles.safety}>
          <Icon name="shield-check" />
          The production database is not touched.
        </p>
        <ActionBar className={styles.buttons}>
          <ButtonLink to={problemHref}>Cancel</ButtonLink>
          <Button type="submit" variant="primary" loading={start.isPending}>
            Start verification
          </Button>
        </ActionBar>
      </form>
      <Card title="What happens" className={styles.side}>
        <ol className={styles.steps}>
          {steps.map((s) => (
            <li key={s}>{s}</li>
          ))}
        </ol>
      </Card>
    </div>
  );
}
