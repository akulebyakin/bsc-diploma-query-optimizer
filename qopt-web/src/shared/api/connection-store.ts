import { create } from 'zustand';

/**
 * The banner about a platform that does not answer: "Connection to the platform lost" (ERR-13), or the update of the
 * site (I-26). Cleared by the next successful call.
 */
interface ConnectionState {
  lost: boolean;
  updating: boolean;
  setLost: (lost: boolean) => void;
  setUpdating: (updating: boolean) => void;
}

export const useConnectionStore = create<ConnectionState>((set) => ({
  lost: false,
  updating: false,
  setLost: (lost) => set({ lost }),
  setUpdating: (updating) => set({ updating }),
}));
