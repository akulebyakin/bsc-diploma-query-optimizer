import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { api, type Snapshot, type SnapshotList } from '@/shared/api';

export const snapshotKeys = { list: (projectId: number) => ['snapshots', projectId] as const };

export function useSnapshots(projectId: number) {
  return useQuery({
    queryKey: snapshotKeys.list(projectId),
    queryFn: ({ signal }) => api.get<SnapshotList>(`/projects/${projectId}/snapshots`, { signal }),
    meta: { inlineErrors: true },
  });
}

/** Adds a file of the server folder. */
export function useAddSnapshot(projectId: number) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (fileName: string) => api.post<Snapshot>(`/projects/${projectId}/snapshots`, { fileName }),
    meta: { handlesErrors: true },
    onSuccess: () => client.invalidateQueries({ queryKey: snapshotKeys.list(projectId) }),
  });
}

export function useDeleteSnapshot(projectId: number) {
  const client = useQueryClient();
  return useMutation({
    mutationFn: (snapshotId: number) => api.delete(`/projects/${projectId}/snapshots/${snapshotId}`),
    meta: { handlesErrors: true },
    onSuccess: () => client.invalidateQueries({ queryKey: snapshotKeys.list(projectId) }),
  });
}
