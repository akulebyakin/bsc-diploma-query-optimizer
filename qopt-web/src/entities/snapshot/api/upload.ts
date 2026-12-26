import { api, isApiError, type Snapshot, type SnapshotUpload } from '@/shared/api';

/** Pauses before the same part is sent again; after the last one the upload counts as interrupted. */
const RETRY_AFTER_MS = [1_000, 3_000, 8_000];

export interface UploadOptions {
  signal: AbortSignal;
  /** Called when the server knows the upload and after every part. */
  onProgress: (upload: SnapshotUpload) => void;
}

const uploadsPath = (projectId: number) => `/projects/${projectId}/snapshot-uploads`;

function pause(ms: number, signal: AbortSignal): Promise<void> {
  return new Promise((resolve, reject) => {
    const onAbort = () => {
      window.clearTimeout(timer);
      reject(new DOMException('The upload was stopped', 'AbortError'));
    };
    const timer = window.setTimeout(() => {
      signal.removeEventListener('abort', onAbort);
      resolve();
    }, ms);
    signal.addEventListener('abort', onAbort, { once: true });
  });
}

/** A failure that says nothing about the file: no connection, a server that restarts, a part sent twice. */
export function isInterruption(error: unknown): boolean {
  return (
    isApiError(error) &&
    (error.status === 0 || error.status >= 500 || error.code === 'SNAPSHOT_UPLOAD_OFFSET')
  );
}

/**
 * Sends a file in parts (ADR 0078). The server names the next byte, so the same file chosen again continues where the
 * last upload stopped, also after the page was closed.
 */
export async function uploadSnapshot(
  projectId: number,
  file: File,
  { signal, onProgress }: UploadOptions,
): Promise<Snapshot> {
  let upload = await api.post<SnapshotUpload>(
    uploadsPath(projectId),
    { fileName: file.name, sizeBytes: file.size, lastModified: file.lastModified },
    { signal },
  );
  onProgress(upload);
  const path = `${uploadsPath(projectId)}/${upload.id}`;
  let failures = 0;
  while (upload.offset < file.size) {
    const { offset, partBytes } = upload;
    try {
      upload = await api.put<SnapshotUpload>(path, file.slice(offset, offset + partBytes), {
        query: { offset },
        signal,
      });
      failures = 0;
    } catch (error) {
      const wait = RETRY_AFTER_MS[failures];
      if (!isInterruption(error) || wait === undefined) throw error;
      failures += 1;
      await pause(wait, signal);
      // After a broken part the server may hold some of it: it answers the wrong offset with the right one.
      const next = isApiError(error) ? error.problem.offset : undefined;
      if (typeof next === 'number') upload = { ...upload, offset: next };
    }
    onProgress(upload);
  }
  return api.post<Snapshot>(`${path}/complete`, undefined, { signal });
}

export function cancelUpload(projectId: number, uploadId: string): Promise<void> {
  return api.delete(`${uploadsPath(projectId)}/${uploadId}`);
}
