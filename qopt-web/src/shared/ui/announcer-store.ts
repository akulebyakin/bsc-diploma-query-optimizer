import { create } from 'zustand';

export const useAnnouncerStore = create<{ message: string }>(() => ({ message: '' }));

/**
 * Says a status message politely without moving focus (WCAG 4.1.3), through the Announcer region. The region lives
 * for the whole visit, so a message set right after a page opens is still read: a live region created together with
 * its text is often skipped by screen readers.
 */
export function announce(message: string): void {
  useAnnouncerStore.setState({ message });
}
