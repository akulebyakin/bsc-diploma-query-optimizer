import { useState } from 'react';
import { useAddSnapshot, useSnapshots } from '@/entities/snapshot';
import { isApiError } from '@/shared/api';
import { ERR, V } from '@/shared/config/messages';
import { Button, Dialog, SelectField, TextField, toast } from '@/shared/ui';

function message(error: unknown, fileName: string): string {
  if (!isApiError(error)) return ERR.ERR19('not available');
  switch (error.code) {
    case 'SNAPSHOT_EXISTS':
      return ERR.ERR14(fileName.replace(/\.dump$/, ''), 'an earlier date');
    case 'SNAPSHOT_FORMAT':
      return V.V12;
    case 'SNAPSHOT_NOT_IN_FOLDER':
      return V.V16(fileName);
    case 'SNAPSHOT_VERSION':
      return ERR.ERR15('unknown', '16, 17, 18');
    default:
      return error.status === 0 ? ERR.ERR13 : ERR.ERR19(error.problem.reference ?? 'not available');
  }
}

/** SCR-12 "Add database copy" (DBA): a pg_dump file of the server folder, chosen from the list or typed (ADR 0010). */
export function AddSnapshotDialog({
  projectId,
  open,
  onClose,
}: {
  projectId: number;
  open: boolean;
  onClose: () => void;
}) {
  const add = useAddSnapshot(projectId);
  const files = useSnapshots(projectId).data?.files ?? [];
  const [fileName, setFileName] = useState('');
  const [error, setError] = useState<string | undefined>();
  const close = () => {
    setFileName('');
    setError(undefined);
    add.reset();
    onClose();
  };
  return (
    <Dialog
      open={open}
      title="Add database copy"
      onClose={close}
      footer={
        <>
          <Button onClick={close}>Cancel</Button>
          <Button variant="primary" type="submit" form="add-snapshot" loading={add.isPending}>
            Add database copy
          </Button>
        </>
      }
    >
      <form
        id="add-snapshot"
        noValidate
        onSubmit={(e) => {
          e.preventDefault();
          const name = fileName.trim();
          if (!name) {
            setError(files.length > 0 ? 'Select a file.' : 'Enter the file name.');
            return;
          }
          add.mutate(name, {
            onSuccess: () => {
              toast.success('Database copy added.');
              close();
            },
            onError: (err) => setError(message(err, name)),
          });
        }}
      >
        {files.length > 0 ? (
          <SelectField
            label="File"
            hint="pg_dump custom-format files in the folder for database copies that are not added yet."
            placeholder="Select a file"
            value={fileName}
            error={error}
            onChange={(e) => setFileName(e.target.value)}
            options={files.map((name) => ({ value: name, label: name }))}
          />
        ) : (
          <TextField
            label="File name"
            hint="Name of a pg_dump custom-format file in the folder for database copies on the platform server."
            value={fileName}
            error={error}
            onChange={(e) => setFileName(e.target.value)}
            placeholder="petclinic-copy.dump"
          />
        )}
      </form>
    </Dialog>
  );
}
