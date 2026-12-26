import { useQueryClient } from '@tanstack/react-query';
import { useCallback, useEffect, useRef, useState } from 'react';
import { cancelUpload, isInterruption, snapshotKeys, uploadSnapshot } from '@/entities/snapshot';
import { isApiError } from '@/shared/api';
import { V } from '@/shared/config/messages';
import { snapshotError } from './errors';

export type UploadState =
  | { phase: 'idle' }
  | { phase: 'uploading' | 'interrupted'; fileName: string; sentBytes: number; sizeBytes: number }
  | { phase: 'tooLarge'; fileName: string; sizeBytes: number; maxBytes: number }
  | { phase: 'refused'; fileName: string; reason: string };

/** The one upload of the page. Leaving the page stops it; the same file chosen again continues it (ADR 0078). */
export function useUpload(projectId: number, maxBytes: number | undefined, onAdded: () => void) {
  const client = useQueryClient();
  const [state, setState] = useState<UploadState>({ phase: 'idle' });
  const running = useRef<AbortController | null>(null);
  const uploadId = useRef<string | null>(null);

  useEffect(() => () => running.current?.abort(), []);

  const start = useCallback(
    async (file: File) => {
      running.current?.abort();
      const { name: fileName, size: sizeBytes } = file;
      if (maxBytes !== undefined && sizeBytes > maxBytes) {
        setState({ phase: 'tooLarge', fileName, sizeBytes, maxBytes });
        return;
      }
      if (sizeBytes === 0) {
        setState({ phase: 'refused', fileName, reason: V.V12 });
        return;
      }
      const controller = new AbortController();
      running.current = controller;
      let sentBytes = 0;
      setState({ phase: 'uploading', fileName, sentBytes, sizeBytes });
      try {
        await uploadSnapshot(projectId, file, {
          signal: controller.signal,
          onProgress: (upload) => {
            uploadId.current = upload.id;
            sentBytes = upload.offset;
            setState({ phase: 'uploading', fileName, sentBytes, sizeBytes });
          },
        });
        uploadId.current = null;
        await client.invalidateQueries({ queryKey: snapshotKeys.list(projectId) });
        if (controller.signal.aborted) return;
        setState({ phase: 'idle' });
        onAdded();
      } catch (error) {
        if (controller.signal.aborted) return;
        if (isInterruption(error)) {
          setState({ phase: 'interrupted', fileName, sentBytes, sizeBytes });
          return;
        }
        uploadId.current = null;
        const limit = isApiError(error) ? error.problem.maxBytes : undefined;
        setState(
          typeof limit === 'number'
            ? { phase: 'tooLarge', fileName, sizeBytes, maxBytes: limit }
            : { phase: 'refused', fileName, reason: snapshotError(error, fileName) },
        );
      }
    },
    [client, maxBytes, onAdded, projectId],
  );

  const cancel = useCallback(() => {
    running.current?.abort();
    setState({ phase: 'idle' });
    // The server removes a forgotten upload by itself after a day, so a failure here needs no message.
    if (uploadId.current) cancelUpload(projectId, uploadId.current).catch(() => undefined);
    uploadId.current = null;
  }, [projectId]);

  return { state, start, cancel };
}
