import { zodResolver } from '@hookform/resolvers/zod';
import { useState } from 'react';
import { useForm } from 'react-hook-form';
import { useNavigate } from 'react-router';
import { useRegisterProject } from '@/entities/project';
import { isApiError, type RegisteredProject } from '@/shared/api';
import { C, ERR, V } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { Banner, Button, ConfirmDialog, Dialog, TextField } from '@/shared/ui';
import { PROJECT_NAME_MAX, projectNameSchema, type ProjectNameValues } from '../model/schema';
import { AccessKeyPanel } from './AccessKeyPanel';
import styles from './RegisterProjectDialog.module.css';

interface Props {
  open: boolean;
  onClose: () => void;
}

/** SCR-03 Register project: state "form", then state "access key" (SC1.3, SC1.4). */
export function RegisterProjectDialog({ open, onClose }: Props) {
  const navigate = useNavigate();
  const registerProject = useRegisterProject();
  const [registered, setRegistered] = useState<RegisteredProject | null>(null);
  const [copied, setCopied] = useState(false);
  const [confirmClose, setConfirmClose] = useState(false);
  const [failure, setFailure] = useState<string | null>(null);
  const {
    register,
    handleSubmit,
    watch,
    setError,
    reset,
    formState: { errors },
  } = useForm<ProjectNameValues>({
    resolver: zodResolver(projectNameSchema),
    mode: 'onTouched',
    defaultValues: { name: '' },
  });
  const length = watch('name').length;

  function finish() {
    reset();
    setRegistered(null);
    setCopied(false);
    setConfirmClose(false);
    setFailure(null);
    registerProject.reset();
    onClose();
  }

  function requestClose() {
    if (registered && !copied) setConfirmClose(true);
    else finish();
  }

  const onSubmit = handleSubmit((values) => {
    setFailure(null);
    registerProject.mutate(values.name.trim(), {
      onSuccess: setRegistered,
      onError: (error) => {
        if (isApiError(error) && error.code === 'PROJECT_NAME_TAKEN') {
          setError('name', { message: ERR.ERR03(values.name.trim()) }, { shouldFocus: true });
        } else if (isApiError(error) && error.status === 422) {
          const code = error.fieldError('name');
          setError(
            'name',
            { message: code === 'TOO_LONG' ? V.V05(values.name.trim().length) : V.V04 },
            { shouldFocus: true },
          );
        } else if (isApiError(error) && error.status === 0) {
          setFailure(ERR.ERR13);
        } else if (isApiError(error) && error.status === 403) {
          setFailure(ERR.ERR17);
        } else {
          setFailure(
            ERR.ERR19(isApiError(error) ? (error.problem.reference ?? 'not available') : 'not available'),
          );
        }
      },
    });
  });

  return (
    <>
      <Dialog
        open={open}
        size={registered ? 'wide' : 'default'}
        title={registered ? 'Project registered' : 'Register project'}
        onClose={requestClose}
        footer={
          registered ? (
            <>
              <Button onClick={requestClose}>Close</Button>
              <Button
                variant="primary"
                onClick={() => {
                  const id = registered.project.id;
                  finish();
                  void navigate(paths.connection(id));
                }}
              >
                Continue to connection steps
              </Button>
            </>
          ) : (
            <>
              <Button onClick={requestClose}>Cancel</Button>
              <Button
                variant="primary"
                type="submit"
                form="register-project"
                loading={registerProject.isPending}
              >
                Register
              </Button>
            </>
          )
        }
      >
        {registered ? (
          <AccessKeyPanel registered={registered} onCopied={() => setCopied(true)} />
        ) : (
          <form id="register-project" className={styles.form} noValidate onSubmit={(e) => void onSubmit(e)}>
            {failure ? <Banner tone="error">{failure}</Banner> : null}
            <TextField
              label="Project name"
              hint="Shown to the members of the project. Up to 100 characters."
              counterMax={PROJECT_NAME_MAX}
              counterValue={length}
              error={errors.name?.message}
              autoComplete="off"
              {...register('name')}
            />
          </form>
        )}
      </Dialog>
      <ConfirmDialog
        open={confirmClose}
        title="Close without copying?"
        text={C.C01.text}
        confirmLabel={C.C01.confirm}
        cancelLabel={C.C01.cancel}
        danger
        onConfirm={finish}
        onCancel={() => setConfirmClose(false)}
      />
    </>
  );
}
