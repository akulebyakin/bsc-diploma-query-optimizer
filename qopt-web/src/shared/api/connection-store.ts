import { create } from 'zustand';

/** "Connection to the platform lost" banner (ERR-13); cleared by the next successful call. */
interface ConnectionState {
  lost: boolean;
  setLost: (lost: boolean) => void;
}

export const useConnectionStore = create<ConnectionState>((set) => ({
  lost: false,
  setLost: (lost) => set({ lost }),
}));
