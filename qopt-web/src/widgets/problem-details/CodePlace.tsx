import { OpenInGitHub, useCodePlace } from '@/entities/problem';
import { CodePath } from './CodePath';
import styles from './ProblemDetails.module.css';

/** The recorded place in code to copy, its line, and the link when the repository is connected (ADR 0106). */
export function CodePlace({ problemId, frames }: { problemId: number; frames: string[] }) {
  const { data } = useCodePlace(problemId);
  // the code in GitHub has changed since: the link opens the method or the file, not this line
  const moved = data?.target === 'METHOD' || data?.target === 'FILE';
  return (
    <div className={styles.place}>
      <span className={styles.placeTitle}>Where in the code</span>
      <CodePath frames={frames} />
      <div className={styles.placeLine}>
        {data?.line ? <span>{`Line ${data.line}${moved ? ' when recorded' : ''}`}</span> : null}
        <OpenInGitHub problemId={problemId} />
      </div>
    </div>
  );
}
