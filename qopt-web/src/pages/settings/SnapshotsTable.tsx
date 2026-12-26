import { useEffect, useRef, useState } from 'react';
import { useDeleteSnapshot } from '@/entities/snapshot';
import { snapshotError } from '@/features/add-snapshot';
import type { Snapshot } from '@/shared/api';
import { S } from '@/shared/config/messages';
import { formatDate, formatFileSize } from '@/shared/lib/format';
import { announce, Button, Table, toast } from '@/shared/ui';
import styles from './SnapshotsPage.module.css';

interface SnapshotsTableProps {
  projectId: number;
  items: Snapshot[];
  mayDelete: boolean;
  onDeleted: () => void;
}

export function SnapshotsTable({ projectId, items, mayDelete, onDeleted }: SnapshotsTableProps) {
  const remove = useDeleteSnapshot(projectId);
  const [asked, setAsked] = useState<number | null>(null);
  // "Delete" gives way to the question, so the focus moves to its safe answer.
  const safe = useRef<HTMLButtonElement>(null);
  useEffect(() => {
    if (asked !== null) safe.current?.focus();
  }, [asked]);
  return (
    <Table caption="Database copies" className={styles.table} stack>
      <thead>
        <tr>
          <th scope="col">File</th>
          <th scope="col">PostgreSQL</th>
          <th scope="col">Size</th>
          <th scope="col">Added</th>
          {mayDelete ? (
            <th scope="col">
              <span className="visually-hidden">Actions</span>
            </th>
          ) : null}
        </tr>
      </thead>
      <tbody>
        {items.map((s) => (
          <tr key={s.id}>
            <td className={styles.file}>{s.fileName}</td>
            <td data-label="PostgreSQL">{s.serverVersion}</td>
            <td data-label="Size">{formatFileSize(s.sizeBytes)}</td>
            <td data-label="Added">
              {formatDate(s.registeredAt)}, {s.registeredBy ?? 'System'}
            </td>
            {mayDelete ? (
              <td className={styles.actions}>
                {asked === s.id ? (
                  <span className={styles.confirm} role="group" aria-label={`Delete ${s.fileName}`}>
                    {s.uploaded ? 'Results stay.' : 'Results and the file in the server folder stay.'}
                    <Button size="large" ref={safe} onClick={() => setAsked(null)}>
                      Cancel
                    </Button>
                    <Button
                      size="large"
                      variant="danger"
                      loading={remove.isPending}
                      onClick={() =>
                        remove.mutate(s.id, {
                          onSuccess: () => {
                            announce(S.S09);
                            onDeleted();
                          },
                          onError: (e) => toast.error(snapshotError(e, s.fileName)),
                          onSettled: () => setAsked(null),
                        })
                      }
                    >
                      {s.uploaded ? 'Delete file' : 'Delete copy'}
                    </Button>
                  </span>
                ) : (
                  <Button
                    variant="ghost"
                    size="large"
                    className={styles.delete}
                    aria-label={`Delete ${s.fileName}`}
                    onClick={() => setAsked(s.id)}
                  >
                    Delete
                  </Button>
                )}
              </td>
            ) : null}
          </tr>
        ))}
      </tbody>
    </Table>
  );
}
