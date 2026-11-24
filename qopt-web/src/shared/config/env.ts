/**
 * Build-time configuration from Vite environment files (.env.development, .env.demo, .env.production).
 * Only public values: the client holds no secret. See .env.example.
 */
export const env = {
  apiBaseUrl: import.meta.env.VITE_API_BASE_URL ?? '/api/v1',
  useMockApi: import.meta.env.VITE_API_MOCK === 'true',
  basePath: import.meta.env.BASE_URL,
  isDev: import.meta.env.DEV,
} as const;
