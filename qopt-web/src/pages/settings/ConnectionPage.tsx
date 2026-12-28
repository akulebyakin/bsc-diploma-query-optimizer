import { useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import {
  projectKeys,
  useConnection,
  useCreateAccessKey,
  useLiveIngest,
  useProject,
  useProjectId,
} from '@/entities/project';
import { FixPath } from '@/entities/fix-plan';
import { AccessKeyPanel } from '@/features/register-project';
import type { RegisteredProject } from '@/shared/api';
import { C } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { formatAgo, formatElapsed } from '@/shared/lib/format';
import { useElapsedSeconds } from '@/shared/lib/hooks';
import {
  Button,
  ButtonLink,
  Card,
  CodeBlock,
  ConfirmDialog,
  Dialog,
  NextStep,
  PageHeader,
  SkeletonBlock,
} from '@/shared/ui';
import { settingsCrumbs } from './crumbs';
import styles from './Settings.module.css';

const maven = (line: 3 | 4) => `<dependency>
  <groupId>io.github.akulebyakin.qopt</groupId>
  <artifactId>qopt-spring-boot${line}-starter</artifactId>
  <version>0.1.0-SNAPSHOT</version>
</dependency>`;

/** SCR-04 Project settings > Connection: setup steps and "first queries received" (SC1.5-SC1.7). */
export function ConnectionPage() {
  const projectId = useProjectId();
  const project = useProject(projectId);
  const connection = useConnection(projectId);
  const createKey = useCreateAccessKey(projectId);
  const live = useLiveIngest(projectId);
  const client = useQueryClient();
  const liveStatements = live.data?.totalStatements ?? 0;
  const waiting = connection.data?.state === 'WAITING';
  // the first batch reaches the stream before the next 5-second poll: check the status at once
  useEffect(() => {
    if (waiting && liveStatements > 0) {
      void client.invalidateQueries({ queryKey: projectKeys.connection(projectId) });
    }
  }, [client, projectId, waiting, liveStatements]);
  const [confirmKey, setConfirmKey] = useState(false);
  const [newKey, setNewKey] = useState<RegisteredProject | null>(null);
  const [boot, setBoot] = useState<3 | 4>(3);
  const waited = useElapsedSeconds(waiting ? (connection.data?.waitingSince ?? null) : null);
  const name = project.data?.name ?? 'the application';
  const masked = `qopt_••••${connection.data?.tokenHint ?? '????'}`;

  return (
    <>
      <PageHeader
        title="Connect the application"
        breadcrumbs={settingsCrumbs(projectId, 'Connect the application')}
      />
      <div className={styles.steps}>
        {connection.isPending ? (
          <SkeletonBlock lines={2} label="Checking the connection" />
        ) : waiting ? (
          <>
            <FixPath
              names={['Add the dependency', 'Set 4 settings', 'Restart', 'First queries']}
              label="Connecting the application"
              now={1}
            />
            <NextStep
              turn="you"
              title={`Do the 3 steps below in ${name}`}
              note={
                <>
                  Then open any of its pages. This page notices the first queries by itself.{' '}
                  <span className="tabular">{`Waiting ${formatElapsed(waited)}.`}</span>
                </>
              }
            />
          </>
        ) : connection.data ? (
          <NextStep
            turn={connection.data.state === 'LIVE' || connection.data.state === 'IDLE' ? 'done' : 'you'}
            title={
              connection.data.state === 'SILENT'
                ? `${name} stopped sending. Is it running?`
                : connection.data.state === 'REJECTED'
                  ? 'The application uses an old key'
                  : `${name} is connected`
            }
            note={`Last data ${connection.data.lastDataAt ? formatAgo(connection.data.lastDataAt) : 'never'}.${
              connection.data.state === 'SILENT' ? ' Start it and open any of its pages.' : ''
            }`}
          >
            {connection.data.state === 'SILENT' ? null : (
              <ButtonLink to={paths.problems(projectId)} variant="primary">
                Open problems
              </ButtonLink>
            )}
          </NextStep>
        ) : null}
        <details className={styles.setup} data-bare={waiting || undefined} open={waiting}>
          <summary>{waiting ? 'Steps' : 'Setup steps'}</summary>
          <Card title="1. Add the dependency">
            <div className={styles.segmented} role="radiogroup" aria-label="Spring Boot version">
              {([3, 4] as const).map((v) => (
                <label key={v} className={styles.segment}>
                  <input type="radio" name="boot" checked={boot === v} onChange={() => setBoot(v)} />
                  Spring Boot {v}
                </label>
              ))}
            </div>
            <CodeBlock label="pom.xml" code={maven(boot)} />
          </Card>
          <Card
            title="2. Set 4 settings"
            info="The key is shown masked. Use the key you copied when the project was registered."
          >
            <CodeBlock
              label="src/main/resources/application.properties"
              code={`qopt.enabled=true\nqopt.token=${masked}\nqopt.collector-url=${window.location.origin}\nqopt.app-packages=org.springframework.samples.petclinic`}
            />
          </Card>
          <Card title="3. Restart and open any page">
            <CodeBlock label="Terminal" code="./mvnw spring-boot:run" />
          </Card>
        </details>
        <details className={styles.setup}>
          <summary>{`Access key ending in ${connection.data?.tokenHint ?? '????'}`}</summary>
          {project.data?.canManage ? (
            <Button className={styles.dangerText} onClick={() => setConfirmKey(true)}>
              Create new key
            </Button>
          ) : null}
        </details>
      </div>
      <ConfirmDialog
        open={confirmKey}
        title="Create a new access key?"
        text={C.C02.text}
        confirmLabel={C.C02.confirm}
        cancelLabel={C.C02.cancel}
        danger
        loading={createKey.isPending}
        onCancel={() => setConfirmKey(false)}
        onConfirm={() =>
          createKey.mutate(undefined, {
            onSuccess: (r) => {
              setConfirmKey(false);
              setNewKey(r);
            },
          })
        }
      />
      <Dialog
        open={newKey !== null}
        size="wide"
        title="New access key"
        onClose={() => setNewKey(null)}
        footer={
          <Button variant="primary" onClick={() => setNewKey(null)}>
            Done
          </Button>
        }
      >
        {newKey ? <AccessKeyPanel registered={newKey} onCopied={() => undefined} /> : null}
      </Dialog>
    </>
  );
}
