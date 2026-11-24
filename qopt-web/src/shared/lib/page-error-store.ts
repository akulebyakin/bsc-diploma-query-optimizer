import { create } from 'zustand';

/**
 * A page-level error found while loading data (403 or 404 from the API). The shell shows SCR-14 in place of the
 * page and keeps the address, so Back and Reload behave as expected; it is cleared when the address changes.
 */
interface PageErrorState {
  error: 'access-denied' | 'not-found' | null;
  set: (error: PageErrorState['error']) => void;
}

export const usePageErrorStore = create<PageErrorState>((set) => ({
  error: null,
  set: (error) => set({ error }),
}));
