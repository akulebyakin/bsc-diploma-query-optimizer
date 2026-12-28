/** Every settings page has its own name and one way back. */
export const settingsCrumbs = (projectId: number, label: string) => [
  { label: 'Project settings', to: `/projects/${projectId}/settings` },
  { label },
];
