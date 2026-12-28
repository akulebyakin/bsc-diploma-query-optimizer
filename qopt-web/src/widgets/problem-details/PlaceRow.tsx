import { CodeLine } from '@/shared/ui';
import styles from './ProblemDetails.module.css';

export function PlaceRow({ place }: { place: string }) {
  return (
    <div className={styles.place}>
      <span className={styles.placeTitle}>Where in the code</span>
      <CodeLine code={place} copyLabel="Copy place in code" />
    </div>
  );
}
