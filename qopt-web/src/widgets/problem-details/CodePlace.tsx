import { OpenInGitHub, useCodePlace } from '@/entities/problem';
import { CodePath } from './CodePath';
import styles from './ProblemDetails.module.css';

/** The recorded place in code to copy, its line, and the link when the repository is connected (ADR 0106). */
export function CodePlace({
  problemId,
  frames,
  level = 3,
}: {
  problemId: number;
  frames: string[];
  level?: 2 | 3;
}) {
  const Heading = level === 2 ? 'h2' : 'h3';
  const { data } = useCodePlace(problemId);
  // the code in GitHub has changed since: the link opens the method or the file, not this line
  const moved = data?.target === 'METHOD' || data?.target === 'FILE';
  return (
    <div className={styles.place}>
      <Heading className={styles.placeTitle}>Where in the code</Heading>
      <CodePath frames={frames} />
      <div className={styles.placeLine}>
        {data?.line ? <span>{`Line ${data.line}${moved ? ' when recorded' : ''}`}</span> : null}
        <OpenInGitHub problemId={problemId} />
      </div>
    </div>
  );
}
