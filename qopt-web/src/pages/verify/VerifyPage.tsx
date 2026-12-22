import { useParams } from 'react-router';
import { useProjectId } from '@/entities/project';
import { SuggestionStatusChip, suggestionKinds, useSuggestion } from '@/entities/suggestion';
import { useVerificationOptions } from '@/entities/verification';
import { ExplainSuggestionButton } from '@/features/ask-assistant';
import { VerifyForm } from '@/features/start-verification';
import { serverErrorReference } from '@/shared/api';
import { paths } from '@/shared/config/routes';
import { useDelayedFlag } from '@/shared/lib/hooks';
import { Chip, CodeBlock, InlineError, PageHeader, SkeletonBlock } from '@/shared/ui';
import styles from './VerifyPage.module.css';

/** SCR-07 Verify suggestion: start a fair test with as little input as possible (SC2.3). */
export function VerifyPage() {
  const projectId = useProjectId();
  const suggestionId = Number(useParams().suggestionId);
  const suggestion = useSuggestion(suggestionId);
  const options = useVerificationOptions(suggestionId);
  const skeleton = useDelayedFlag(suggestion.isPending || options.isPending);
  const s = suggestion.data;
  const failed = suggestion.isError ? suggestion : options.isError ? options : null;
  const problemHref = s ? paths.problem(projectId, s.problemId) : paths.problems(projectId);

  return (
    <>
      <PageHeader
        title="Verify suggestion"
        breadcrumbs={[
          { label: 'Problems', to: paths.problems(projectId) },
          { label: s?.problemTitle ?? 'Problem', to: problemHref },
          { label: 'Verify' },
        ]}
      />
      {s && options.data ? (
        <>
          <section className={styles.change} aria-labelledby="change-title">
            <div className={styles.changeHead}>
              <h2 id="change-title">{s.title}</h2>
              <Chip label={suggestionKinds[s.kind]} tone="neutral" icon="lightbulb" />
              <SuggestionStatusChip status={s.status} />
              <ExplainSuggestionButton
                projectId={projectId}
                problemId={s.problemId}
                suggestionId={s.id}
                title={s.title}
              />
            </div>
            {s.diff ? (
              <CodeBlock label="Change" code={s.diff} diff />
            ) : (
              <CodeBlock label="Change" code={s.change} />
            )}
            {s.expectedEffect ? <p className={styles.effect}>Expected effect: {s.expectedEffect}</p> : null}
          </section>
          <VerifyForm
            suggestionId={suggestionId}
            projectId={projectId}
            problemHref={problemHref}
            options={options.data}
          />
        </>
      ) : failed ? (
        <InlineError
          noun={failed === suggestion ? 'suggestion' : 'verification options'}
          reference={serverErrorReference(failed.error)}
          onRetry={() => void failed.refetch()}
          retrying={failed.isFetching}
        />
      ) : skeleton ? (
        <SkeletonBlock lines={8} label="Loading the suggestion" />
      ) : null}
    </>
  );
}
