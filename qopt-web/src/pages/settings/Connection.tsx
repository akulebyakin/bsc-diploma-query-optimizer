import { useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import {
  CONNECTION,
  projectKeys,
  useConnection,
  useCreateAccessKey,
  useLiveIngest,
  useProject,
  useProjectId,
} from '@/entities/project';
import { FixPath } from '@/entities/fix-plan';
import { AccessKeyPanel } from '@/features/register-project';
import type { ConnectionStatus, RegisteredProject } from '@/shared/api';
import { C, I, S } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { formatAgo, formatCount, formatElapsed } from '@/shared/lib/format';
import { useElapsedSeconds } from '@/shared/lib/hooks';
import {
  Banner,
  Button,
  ButtonLink,
  Card,
  CodeBlock,
  ConfirmDialog,
  Dialog,
  NextStep,
  SkeletonBlock,
} from '@/shared/ui';
import styles from './Settings.module.css';

const maven = (line: 3 | 4) => `<dependency>
  <groupId>io.github.akulebyakin.qopt</groupId>
  <artifactId>qopt-spring-boot${line}-starter</artifactId>
  <version>0.1.0-SNAPSHOT</version>
</dependency>`;

/** Application (SCR-04): setup steps and "first queries received" (SC1.5-SC1.7). */
export function Connection() {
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
  // S-03 confirms the first contact only when this page saw the project waiting for it (SC1.7)
  const [sawWaiting, setSawWaiting] = useState(false);
  useEffect(() => {
    if (waiting) setSawWaiting(true);
  }, [waiting]);
  const [confirmKey, setConfirmKey] = useState(false);
  const [newKey, setNewKey] = useState<RegisteredProject | null>(null);
  const [boot, setBoot] = useState<3 | 4>(3);
  const waited = useElapsedSeconds(waiting ? (connection.data?.waitingSince ?? null) : null);
  const name = project.data?.name ?? 'the application';
  const masked = `qopt_••••${connection.data?.tokenHint ?? '????'}`;

  return (
    <>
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
              label="Next"
              title={`Do the 3 steps below in ${name}`}
              fact={<span className="tabular">{`Waiting ${formatElapsed(waited)}`}</span>}
              note="This page notices the first queries by itself."
            />
            {waited >= 60 ? (
              <Banner tone="info" title="Checklist">
                {I.I04}
              </Banner>
            ) : null}
          </>
        ) : connection.data ? (
          <Contact
            name={name}
            connection={connection.data}
            firstContact={sawWaiting}
            problemsPath={paths.problems(projectId)}
          />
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
            <Button className={styles.dangerText} data-action="" onClick={() => setConfirmKey(true)}>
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

/** The state after the first contact (ADR 0060) as the next step: bright only when the user must act. */
function Contact({
  name,
  connection: { state, queries, endpoints, lastDataAt, lastSeenAt, replacedKeyHint, rejectedRequests },
  firstContact,
  problemsPath,
}: {
  name: string;
  connection: ConnectionStatus;
  firstContact: boolean;
  problemsPath: string;
}) {
  const works = state === 'LIVE' || state === 'IDLE';
  const last = works ? lastDataAt : lastSeenAt;
  const contact = last ? `Last ${works ? 'data' : 'contact'} ${formatAgo(last)}` : undefined;
  return (
    <>
      <NextStep
        turn={works ? 'done' : undefined}
        label="Next"
        title={
          state === 'SILENT'
            ? `Start ${name} and open any page`
            : state === 'REJECTED'
              ? `Put the new access key in ${name} and restart it`
              : `${name} is connected`
        }
        fact={state === 'REJECTED' ? `${formatCount(rejectedRequests)} requests with the old key` : contact}
        note={
          state === 'REJECTED' && replacedKeyHint
            ? `${CONNECTION.REJECTED.hint} The old key ends in ${replacedKeyHint}.`
            : CONNECTION[state].hint
        }
      >
        {queries > 0 ? (
          <ButtonLink to={problemsPath} variant={works ? 'primary' : 'secondary'}>
            Open problems
          </ButtonLink>
        ) : null}
      </NextStep>
      {works && firstContact && queries > 0 ? (
        <Banner tone="success">{S.S03(formatCount(queries), endpoints)}</Banner>
      ) : null}
    </>
  );
}
