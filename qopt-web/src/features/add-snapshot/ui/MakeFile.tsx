import { useState } from 'react';
import { cx } from '@/shared/lib/cx';
import styles from './AddSnapshot.module.css';
import { CopyLink } from './CopyLink';

const COMMANDS = {
  PostgreSQL: 'pg_dump -Fc -h <host> -U <user> -d <database> -f copy.dump',
  Docker: 'docker exec <container> pg_dump -U <user> -Fc <database> > copy.dump',
} as const;
type Way = keyof typeof COMMANDS;

/** The command that makes the file, for a server or for a database in Docker. */
export function MakeFile() {
  const [way, setWay] = useState<Way>('PostgreSQL');
  return (
    <div className={styles.make}>
      <div className={styles.makeHead} role="group" aria-label="Make the file">
        <span className={styles.grow}>Make the file</span>
        {(Object.keys(COMMANDS) as Way[]).map((name) => (
          <button
            key={name}
            type="button"
            className={cx(styles.way, way === name && styles.wayOn)}
            aria-pressed={way === name}
            onClick={() => setWay(name)}
          >
            {name}
          </button>
        ))}
      </div>
      <div className={styles.command}>
        <code className={styles.code}>{COMMANDS[way]}</code>
        <CopyLink key={way} text={COMMANDS[way]} label="Copy the command" />
      </div>
    </div>
  );
}
