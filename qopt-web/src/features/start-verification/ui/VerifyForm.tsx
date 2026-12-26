import { zodResolver } from '@hookform/resolvers/zod';
import { useEffect, useRef, useState } from 'react';
import { Controller, useForm } from 'react-hook-form';
import { Link, useNavigate, useSearchParams } from 'react-router';
import { can, useCurrentUser } from '@/entities/session';
import { useScenarios, useStartVerification, verificationSteps } from '@/entities/verification';
import { isApiError, type ScenarioVersion, type VerificationOptions } from '@/shared/api';
import { ERR } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { formatBytes, formatCount, formatDate } from '@/shared/lib/format';
import { Banner, Button, ButtonLink, Card, Icon, NumberStepper, SelectField, ActionBar } from '@/shared/ui';
import { verifySchema, type VerifyInput, type VerifyOutput } from '../model/schema';
import { ScenarioEditor } from './ScenarioEditor';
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
  const [params] = useSearchParams();
  // An inconclusive result links here with the runs it needs.
  const wantedRuns = Number(params.get('runs'));
  const defaultRuns =
    wantedRuns >= options.minRepetitions && wantedRuns <= options.maxRepetitions
      ? Math.floor(wantedRuns)
      : options.defaultRepetitions;
  const start = useStartVerification(suggestionId);
  const scenarios = useScenarios(suggestionId);
  const [editing, setEditing] = useState(false);
  /** A version just stored; selected once the refreshed list has its option. */
  const [stored, setStored] = useState<number | null>(null);
  const banner = useRef<HTMLDivElement>(null);
  const [failure, setFailure] = useState<{ text: string; link?: { to: string; label: string } } | null>(null);
  const {
    register,
    control,
    handleSubmit,
    watch,
    setValue,
    setError,
    formState: { errors },
  } = useForm<VerifyInput, unknown, VerifyOutput>({
    resolver: zodResolver(verifySchema),
    mode: 'onTouched',
    defaultValues: {
      workloadId: options.workloads[0]?.id ?? '',
      snapshotId: options.snapshots.length === 1 ? String(options.snapshots[0]?.id) : '',
      repetitions: String(defaultRuns),
      scenarioVersionId: '',
    },
  });
  useEffect(() => {
    if (stored !== null && (scenarios.data?.items ?? []).some((v) => v.id === stored)) {
      setValue('scenarioVersionId', String(stored));
      setStored(null);
    }
  }, [stored, scenarios.data, setValue]);

  const versions = scenarios.data?.items ?? [];
  const selected = versions.find((v) => String(v.id) === watch('scenarioVersionId'));
  const scenarioRuns = (selected?.document.measurement as { measuredRuns?: number } | undefined)
    ?.measuredRuns;
  const runs = selected
    ? (scenarioRuns ?? options.defaultRepetitions)
    : Number.parseInt(watch('repetitions'), 10);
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

  const onStored = (version: ScenarioVersion) => {
    setStored(version.id);
    setEditing(false);
  };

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
            label: `${w.label} - ${formatCount(w.requests)} executions`,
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
        <SelectField
          label="Scenario"
          hint="A stored scenario sets the runs, seeds, latency, parameter values and verdict margin."
          options={[
            { value: '', label: 'Default settings' },
            ...versions.map((v) => ({
              value: String(v.id),
              label: `Version ${v.version}${v.name ? `: ${v.name}` : ''}, ${formatDate(v.createdAt)}`,
            })),
          ]}
          {...register('scenarioVersionId')}
        />
        {editing ? (
          <ScenarioEditor
            suggestionId={suggestionId}
            start={selected?.document ?? scenarios.data?.draft ?? null}
            onStored={onStored}
            onClose={() => setEditing(false)}
          />
        ) : can(user, 'verify') ? (
          <div>
            <Button type="button" onClick={() => setEditing(true)}>
              Edit scenario
            </Button>
          </div>
        ) : null}
        {selected ? (
          <p className={styles.note}>
            Runs per variant: {runs} (from version {selected.version})
          </p>
        ) : (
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
        )}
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
