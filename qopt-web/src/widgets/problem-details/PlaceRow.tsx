import { CodeLine, Icon } from '@/shared/ui';
import styles from './ProblemDetails.module.css';

export function PlaceRow({ place, line, href }: { place: string; line: string | null; href: string | null }) {
  return (
    <div className={styles.place}>
      <span className={styles.placeTitle}>Where in the code</span>
      <span className={styles.placeCode}>
        {line ? <span>{line}</span> : null}
        <CodeLine code={place} copyLabel="Copy place in code" />
      </span>
      {href ? (
        <a className={styles.placeLink} href={href} target="_blank" rel="noreferrer">
          Open in GitHub <Icon name="external-link" />
        </a>
      ) : null}
    </div>
  );
}
