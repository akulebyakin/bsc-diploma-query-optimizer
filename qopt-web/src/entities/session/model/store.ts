import { create } from 'zustand';
import type { CurrentUser } from '@/shared/api/types';

type Status = 'unknown' | 'guest' | 'signed-in';

interface SessionState {
  status: Status;
  user: CurrentUser | null;
  /** Why the user is on the sign-in page: I-01 signed out, I-02 session ended. */
  notice: 'signed-out' | 'expired' | null;
  setUser: (user: CurrentUser) => void;
  setGuest: (notice?: SessionState['notice']) => void;
  clearNotice: () => void;
}

/** Current user and roles (global client state). The session itself is an HttpOnly cookie, never readable here. */
export const useSessionStore = create<SessionState>((set) => ({
  status: 'unknown',
  user: null,
  notice: null,
  setUser: (user) => set({ status: 'signed-in', user, notice: null }),
  setGuest: (notice = null) => set({ status: 'guest', user: null, notice }),
  clearNotice: () => set({ notice: null }),
}));

export const useCurrentUser = () => useSessionStore((s) => s.user);
