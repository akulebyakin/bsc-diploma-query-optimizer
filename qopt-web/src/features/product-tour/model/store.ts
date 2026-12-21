import { create } from 'zustand';

/** Kept in this browser: the users who finished or skipped the tour, so it opens by itself only once each. */
export const TOUR_STORAGE_KEY = 'qopt.tour.seen';

function readSeen(): number[] {
  try {
    const value: unknown = JSON.parse(localStorage.getItem(TOUR_STORAGE_KEY) ?? '[]');
    return Array.isArray(value) ? value.filter((id): id is number => typeof id === 'number') : [];
  } catch {
    return [];
  }
}

export function hasSeenTour(userId: number): boolean {
  return readSeen().includes(userId);
}

export function markTourSeen(userId: number): void {
  const seen = readSeen();
  if (seen.includes(userId)) return;
  try {
    localStorage.setItem(TOUR_STORAGE_KEY, JSON.stringify([...seen, userId]));
  } catch {
    // Storage blocked: the tour may open again on the next visit, which is harmless.
  }
}

interface TourState {
  open: boolean;
  step: number;
  start: () => void;
  go: (step: number) => void;
  close: () => void;
}

/** Whether the first-visit tour is open and which step it shows (ADR 0056). */
export const useTourStore = create<TourState>((set) => ({
  open: false,
  step: 0,
  start: () => set({ open: true, step: 0 }),
  go: (step) => set({ step }),
  close: () => set({ open: false, step: 0 }),
}));

/** Opens the tour from its first step, e.g. from the account menu. */
export function startTour(): void {
  useTourStore.getState().start();
}
