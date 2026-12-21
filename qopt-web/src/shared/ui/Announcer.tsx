import { useAnnouncerStore } from './announcer-store';

/** The app's polite status region for announce(); mounted once, next to the toasts. */
export function Announcer() {
  const message = useAnnouncerStore((s) => s.message);
  return (
    <p className="visually-hidden" role="status" aria-live="polite" data-announcer="">
      {message}
    </p>
  );
}
