import { create } from 'zustand';

export interface Toast {
  id: number;
  tone: 'success' | 'error';
  message: string;
}

interface ToastState {
  toasts: Toast[];
  show: (tone: Toast['tone'], message: string) => void;
  dismiss: (id: number) => void;
}

let next = 1;

/** Global toasts (S-01 to S-05, ERR-04, interceptor messages). A toast is never the only place of an error. */
export const useToastStore = create<ToastState>((set) => ({
  toasts: [],
  show: (tone, message) =>
    set((state) => ({
      toasts: [...state.toasts.filter((t) => t.message !== message), { id: next++, tone, message }],
    })),
  dismiss: (id) => set((state) => ({ toasts: state.toasts.filter((t) => t.id !== id) })),
}));

export const toast = {
  success: (message: string) => useToastStore.getState().show('success', message),
  error: (message: string) => useToastStore.getState().show('error', message),
};
