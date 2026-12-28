import { CodeLine, Icon } from '@/shared/ui';
import styles from './ProblemDetails.module.css';

export function PlaceRow({ place, line, href }: { place: string; line: number | null; href: string | null }) {
  return (
    <div className={styles.place}>
      <span className={styles.placeTitle}>Where in the code</span>
      <CodeLine code={line ? `${place}:${line}` : place} copyLabel="Copy place in code" />
      {href ? (
        <a className={styles.placeLink} href={href} target="_blank" rel="noreferrer">
          Open in GitHub <Icon name="external-link" />
        </a>
      ) : null}
    </div>
  );
}
