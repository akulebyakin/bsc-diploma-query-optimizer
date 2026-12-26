import type { SnapshotFolder } from '@/shared/api';
import { ERR } from '@/shared/config/messages';
import { cx } from '@/shared/lib/cx';
import { formatFileSize } from '@/shared/lib/format';
import { Button } from '@/shared/ui';
import type { UploadState } from '../model/use-upload';
import styles from './AddSnapshot.module.css';
import { ChooseFile } from './ChooseFile';

interface UploadCardProps {
  state: Exclude<UploadState, { phase: 'idle' }>;
  folder: SnapshotFolder | undefined;
  onFile: (file: File) => void;
  onCancel: () => void;
}

/** What happens to the chosen file: progress, an interruption, or why it was refused. */
export function UploadCard({ state, folder, onFile, onCancel }: UploadCardProps) {
  if (state.phase === 'tooLarge') {
    return (
      <>
        <div role="alert" className={styles.alert}>
          <div className={styles.alertText}>
            <strong>
              {ERR.ERR22(state.fileName, formatFileSize(state.sizeBytes), formatFileSize(state.maxBytes))}
            </strong>
            <span>Choose another file, or do one of these:</span>
          </div>
          <ChooseFile onFile={onFile}>Choose another file</ChooseFile>
        </div>
        <dl className={styles.ways}>
          <div>
            <dt>Leave out data of log tables</dt>
            <dd>
              <code>pg_dump -Fc --exclude-table-data=audit_log ...</code>
            </dd>
          </div>
          {folder ? (
            <div>
              <dt>Copy the file to the server folder</dt>
              <dd>
                <code>{folder.path}</code>
              </dd>
            </div>
          ) : null}
        </dl>
      </>
    );
  }
  if (state.phase === 'refused') {
    return (
      <div role="alert" className={styles.alert}>
        <div className={styles.alertText}>
          <strong>{state.fileName}</strong>
          <span>{state.reason}</span>
        </div>
        <ChooseFile onFile={onFile}>Choose another file</ChooseFile>
      </div>
    );
  }
  const interrupted = state.phase === 'interrupted';
  const percent = Math.floor((state.sentBytes / state.sizeBytes) * 100);
  return (
    <div className={styles.upload}>
      <div className={styles.uploadHead}>
        <code className={styles.uploadName}>{state.fileName}</code>
        <span className={styles.sent}>
          {formatFileSize(state.sentBytes)} of {formatFileSize(state.sizeBytes)}
        </span>
      </div>
      <div
        role="progressbar"
        aria-label="Upload"
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={percent}
        className={styles.track}
      >
        <div className={cx(styles.bar, interrupted && styles.barStopped)} style={{ width: `${percent}%` }} />
      </div>
      <div className={styles.uploadFoot}>
        <span className={styles.uploadNote} role="status">
          {interrupted ? (
            <>
              <span className={styles.stopped}>Upload interrupted.</span> Choose the same file to continue.
            </>
          ) : percent === 100 ? (
            'Checking the file'
          ) : (
            'You can leave this page open and work in another tab.'
          )}
        </span>
        <Button size="large" onClick={onCancel}>
          Cancel
        </Button>
        {interrupted ? <ChooseFile onFile={onFile}>Choose file</ChooseFile> : null}
      </div>
    </div>
  );
}
