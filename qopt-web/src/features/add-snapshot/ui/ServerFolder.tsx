import { useState } from 'react';
import { useAddSnapshot } from '@/entities/snapshot';
import type { SnapshotFolder } from '@/shared/api';
import { formatFileSize } from '@/shared/lib/format';
import { Button } from '@/shared/ui';
import { snapshotError } from '../model/errors';
import styles from './AddSnapshot.module.css';
import { CopyLink } from './CopyLink';

interface ServerFolderProps {
  projectId: number;
  folder: SnapshotFolder;
  /** The folder is the second way, next to an upload. */
  second: boolean;
  onAdded: () => void;
}

/** The folder of the server for files that are too large to upload, and the dumps that wait in it. */
export function ServerFolder({ projectId, folder, second, onAdded }: ServerFolderProps) {
  const add = useAddSnapshot(projectId);
  const [error, setError] = useState<string | null>(null);
  return (
    <div className={styles.folder}>
      <div className={styles.folderPath}>
        <span className={styles.muted}>{second ? 'Or copy' : 'Copy'} the file to this server folder</span>
        <code className={styles.code}>{folder.path}</code>
        <CopyLink text={folder.path} label="Copy the folder path" />
      </div>
      {folder.files.map((file) => (
        <div key={file.fileName} className={styles.found}>
          <code className={styles.foundName}>{file.fileName}</code>
          <span className={styles.foundSize}>{formatFileSize(file.sizeBytes)}</span>
          <Button
            size="large"
            aria-label={`Add ${file.fileName}`}
            loading={add.isPending && add.variables === file.fileName}
            disabled={add.isPending}
            onClick={() => {
              setError(null);
              add.mutate(file.fileName, {
                onSuccess: onAdded,
                onError: (e) => setError(snapshotError(e, file.fileName)),
              });
            }}
          >
            Add
          </Button>
        </div>
      ))}
      {error ? (
        <p role="alert" className={styles.folderError}>
          {error}
        </p>
      ) : null}
    </div>
  );
}
