import styles from './ProblemDetails.module.css';

/** A horizontal bar from 0 to 1 that fills its place; decorative, the number next to it carries the value. */
export function Bar({ value, color }: { value: number; color: string }) {
  return (
    <span className={styles.barTrack} aria-hidden="true">
      <span style={{ width: `${Math.max(0, Math.min(1, value)) * 100}%`, background: color }} />
    </span>
  );
}
