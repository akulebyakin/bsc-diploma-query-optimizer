import { useQuery } from '@tanstack/react-query';
import {
  api,
  type ApplicationVersion,
  type VersionComparison,
  type VersionList,
  type VersionTestList,
  type VersionTests,
} from '@/shared/api';
import { projectKeys } from './projects';

export type VersionSource = ApplicationVersion['source'];

/** Versions of the application with runs, the last one used first (operation listVersions, ADR 0090). */
export function useVersions(projectId: number) {
  return useQuery({
    queryKey: projectKeys.versions(projectId),
    queryFn: ({ signal }) => api.get<VersionList>(`/projects/${projectId}/versions`, { signal }),
    select: (list) => list.items,
    enabled: Number.isFinite(projectId),
    meta: { inlineErrors: true },
  });
}

/** Two versions compared (operation compareVersions); waits until both are chosen. */
export function useVersionComparison(
  projectId: number,
  { before, after, source }: { before: string | null; after: string | null; source: VersionSource },
) {
  return useQuery({
    queryKey: [...projectKeys.versions(projectId), before, after, source],
    queryFn: ({ signal }) => {
      const query = new URLSearchParams({ before: before ?? '', after: after ?? '', source });
      return api.get<VersionComparison>(`/projects/${projectId}/version-comparison?${query}`, { signal });
    },
    enabled: before !== null && after !== null,
    // the last comparison stays while the next one loads, but never the one of another project
    placeholderData: (previous, query) => (query?.queryKey[1] === projectId ? previous : undefined),
    meta: { inlineErrors: true },
  });
}

/** Pairs of versions tested under equal conditions, the last tested first (operation listVersionTests, ADR 0091). */
export function useTestedVersions(projectId: number) {
  return useQuery({
    queryKey: [...projectKeys.versions(projectId), 'tests'],
    queryFn: ({ signal }) => api.get<VersionTestList>(`/projects/${projectId}/version-tests`, { signal }),
    select: (list) => list.items,
    enabled: Number.isFinite(projectId),
    meta: { inlineErrors: true },
  });
}

/** The tests of two versions (operation getVersionTests); waits until both are chosen. */
export function useVersionTests(projectId: number, pair: { before: string; after: string } | null) {
  return useQuery({
    queryKey: [...projectKeys.versions(projectId), 'tests', pair?.before, pair?.after],
    queryFn: ({ signal }) => {
      const query = new URLSearchParams({ before: pair?.before ?? '', after: pair?.after ?? '' });
      return api.get<VersionTests>(`/projects/${projectId}/version-tests/result?${query}`, { signal });
    },
    enabled: pair !== null,
    placeholderData: (previous, query) => (query?.queryKey[1] === projectId ? previous : undefined),
    meta: { inlineErrors: true },
  });
}
