import { useCallback, useEffect, useRef, useState } from 'react';
import { useProjectId } from '@/entities/project';
import { can, useCurrentUser } from '@/entities/session';
import { useSnapshots } from '@/entities/snapshot';
import { ChooseFile, DropZone, MakeFile, ServerFolder, UploadCard, useUpload } from '@/features/add-snapshot';
import type { SnapshotList } from '@/shared/api';
import { E, I, S } from '@/shared/config/messages';
import { useDelayedFlag } from '@/shared/lib/hooks';
import { announce, Banner, InlineError, PageHeader, SkeletonRows } from '@/shared/ui';
import { settingsCrumbs } from './crumbs';
import styles from './SnapshotsPage.module.css';
import { SnapshotsTable } from './SnapshotsTable';

/** SCR-12 Project settings > Database copies: upload a pg_dump file, or add one from the server folder (ADR 0078). */
export function SnapshotsPage() {
  const projectId = useProjectId();
  const snapshots = useSnapshots(projectId);
  const skeleton = useDelayedFlag(snapshots.isPending);
  return (
    <>
      <PageHeader title="Database copies" breadcrumbs={settingsCrumbs(projectId, 'Database copies')} />
      {snapshots.isError ? (
        <InlineError
          noun="database copies"
          onRetry={() => void snapshots.refetch()}
          retrying={snapshots.isFetching}
        />
      ) : snapshots.isPending ? (
        skeleton ? (
          <SkeletonRows rows={2} label="Loading database copies" />
        ) : null
      ) : (
        <Copies key={projectId} projectId={projectId} list={snapshots.data} />
      )}
    </>
  );
}

function Copies({ projectId, list }: { projectId: number; list: SnapshotList }) {
  const mayAdd = can(useCurrentUser(), 'addSnapshot');
  const { items, folder, upload } = list;
  const [added, setAdded] = useState(false);
  const onAdded = useCallback(() => {
    setAdded(true);
    announce(S.S08);
  }, []);
  const { state, start, cancel } = useUpload(projectId, upload?.maxBytes, onAdded);
  const onFile = (file: File) => {
    setAdded(false);
    void start(file);
  };

  // The control that had the focus is gone after each of these steps, so the focus goes to the new content.
  const page = useRef<HTMLDivElement>(null);
  const step = `${state.phase} ${items.length}`;
  const shown = useRef(step);
  useEffect(() => {
    if (shown.current === step) return;
    shown.current = step;
    page.current?.focus();
  }, [step]);

  const busy = state.phase === 'uploading' || state.phase === 'interrupted';
  const table =
    items.length > 0 ? (
      <SnapshotsTable
        projectId={projectId}
        items={items}
        mayDelete={mayAdd}
        onDeleted={() => setAdded(false)}
      />
    ) : null;
  const serverFolder = folder ? (
    <>
      {upload ? null : <Banner tone="info">{I.I20}</Banner>}
      <ServerFolder projectId={projectId} folder={folder} second={upload !== undefined} onAdded={onAdded} />
    </>
  ) : null;

  let content;
  if (state.phase !== 'idle') {
    content = (
      <>
        <UploadCard state={state} folder={folder} onFile={onFile} onCancel={cancel} />
        {busy ? null : table}
      </>
    );
  } else if (table) {
    content = (
      <>
        {mayAdd && upload ? (
          <div className={styles.upload}>
            <ChooseFile icon="upload" onFile={onFile}>
              Upload copy
            </ChooseFile>
          </div>
        ) : null}
        {table}
        {serverFolder}
        {added ? <p className={styles.added}>{S.S08}</p> : null}
      </>
    );
  } else if (mayAdd) {
    content = (
      <>
        {upload ? <DropZone maxBytes={upload.maxBytes} onFile={onFile} /> : null}
        {serverFolder}
        {upload || folder ? <MakeFile /> : <Banner tone="info">{I.I10}</Banner>}
      </>
    );
  } else {
    content = (
      <div className={styles.noCopy}>
        <h2>{E.E08}</h2>
        <p>Ask an administrator or a DBA to upload one.</p>
      </div>
    );
  }
  return (
    <div ref={page} tabIndex={-1} className={styles.page}>
      {content}
    </div>
  );
}
