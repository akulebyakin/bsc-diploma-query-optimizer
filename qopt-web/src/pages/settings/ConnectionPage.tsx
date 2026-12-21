import { useEffect, useState } from 'react';
import { useQueryClient } from '@tanstack/react-query';
import {
  ConnectionBadge,
  CONNECTION,
  projectKeys,
  useConnection,
  useCreateAccessKey,
  useLiveIngest,
  useProject,
  useProjectId,
} from '@/entities/project';
import { can, useCurrentUser } from '@/entities/session';
import { AccessKeyPanel } from '@/features/register-project';
import type { ConnectionStatus, RegisteredProject } from '@/shared/api';
import { C, I, S } from '@/shared/config/messages';
import { paths } from '@/shared/config/routes';
import { formatAgo, formatCount, formatDate, formatElapsed } from '@/shared/lib/format';
import { useElapsedSeconds } from '@/shared/lib/hooks';
import { LiveIngestCard } from '@/widgets/live-ingest';
import {
  Banner,
  Button,
  ButtonLink,
  Card,
  CodeBlock,
  ConfirmDialog,
  Dialog,
  Icon,
  PageHeader,
  SkeletonBlock,
} from '@/shared/ui';
import { SettingsTabs } from './SettingsTabs';
import styles from './Settings.module.css';

const maven = (line: 3 | 4) => `<dependency>
  <groupId>io.github.akulebyakin.qopt</groupId>
  <artifactId>qopt-spring-boot${line}-starter</artifactId>
  <version>0.1.0-SNAPSHOT</version>
</dependency>`;

/** SCR-04 Project settings > Connection: setup steps and "first queries received" (SC1.5-SC1.7). */
export function ConnectionPage() {
  const projectId = useProjectId();
  const user = useCurrentUser();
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
      <PageHeader
        title="Project settings"
        breadcrumbs={[{ label: project.data?.name ?? 'Project' }, { label: 'Project settings' }]}
      />
      <SettingsTabs projectId={projectId} />
      <div className={styles.columns}>
        <div className={styles.steps}>
          <Card title="1. Add the dependency">
            <div className={styles.segmented} role="radiogroup" aria-label="Spring Boot version">
              {([3, 4] as const).map((v) => (
                <label key={v} className={styles.segment}>
                  <input type="radio" name="boot" checked={boot === v} onChange={() => setBoot(v)} />
                  Spring Boot {v}
                </label>
              ))}
            </div>
            <CodeBlock label="Maven" code={maven(boot)} />
          </Card>
          <Card title="2. Set the 4 settings">
            <CodeBlock
              label="application.properties"
              code={`qopt.enabled=true\nqopt.token=${masked}\nqopt.collector-url=${window.location.origin}\nqopt.app-packages=org.springframework.samples.petclinic`}
            />
            <p className={styles.muted}>
              The key is shown masked. Use the key you copied when the project was registered.
            </p>
          </Card>
          <Card title="3. Restart the application">
            <p>Restart it as usual. No code changes are needed.</p>
          </Card>
        </div>
        <div className={styles.side}>
          <Card title="Status">
            {connection.isPending ? (
              <SkeletonBlock lines={2} label="Checking the connection" />
            ) : connection.data?.state === 'WAITING' ? (
              <>
                <p className={styles.waiting} role="status">
                  <Icon name="loader-circle" />
                  Waiting for the first queries from {name}...{' '}
                  <span className="tabular">{formatElapsed(waited)}</span>
                </p>
                {waited >= 60 ? (
                  <Banner tone="info" title="Checklist">
                    {I.I04}
                  </Banner>
                ) : null}
              </>
            ) : connection.data ? (
              <ConnectionSummary
                connection={connection.data}
                firstContact={sawWaiting}
                problemsPath={paths.problems(projectId)}
              />
            ) : null}
          </Card>
          <LiveIngestCard live={live} />
          <Card title="Access key">
            <p>
              Key ending in <code>{connection.data?.tokenHint ?? '????'}</code>
              {connection.data ? `, created ${formatDate(connection.data.tokenCreatedAt)}` : null}
            </p>
            {can(user, 'createAccessKey') ? (
              <Button
                variant="secondary"
                className={styles.dangerText}
                data-action=""
                onClick={() => setConfirmKey(true)}
              >
                Create new key
              </Button>
            ) : null}
          </Card>
          <p className={styles.privacy}>
            <Icon name="shield-check" />
            Values inside queries (for example e-mail addresses) are replaced by ? before they leave your
            application.
          </p>
        </div>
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

/** Status after the first contact (ADR 0060): one word, two times, and a banner only when the user must act. */
function ConnectionSummary({
  connection,
  firstContact,
  problemsPath,
}: {
  connection: ConnectionStatus;
  firstContact: boolean;
  problemsPath: string;
}) {
  const { state } = connection;
  return (
    <>
      <div className={styles.statusRow}>
        <ConnectionBadge state={state} className={styles.statusBadge} />
        {connection.queries > 0 ? (
          <ButtonLink to={problemsPath} variant="primary">
            Open problems
          </ButtonLink>
        ) : null}
      </div>
      <dl className={styles.contact}>
        <div>
          <dt>Last data</dt>
          <dd>{connection.lastDataAt ? formatAgo(connection.lastDataAt) : '-'}</dd>
        </div>
        <div>
          <dt>Last contact</dt>
          <dd>{connection.lastSeenAt ? formatAgo(connection.lastSeenAt) : '-'}</dd>
        </div>
      </dl>
      {state === 'REJECTED' ? (
        <Banner tone="error">
          {CONNECTION.REJECTED.hint} Requests with the old key
          {connection.replacedKeyHint ? (
            <>
              {' '}
              <code>{connection.replacedKeyHint}</code>
            </>
          ) : null}
          : {formatCount(connection.rejectedRequests)}.
        </Banner>
      ) : state === 'SILENT' ? (
        <Banner tone="warning">{CONNECTION.SILENT.hint}</Banner>
      ) : firstContact && connection.queries > 0 ? (
        <Banner tone="success">{S.S03(formatCount(connection.queries), connection.endpoints)}</Banner>
      ) : null}
    </>
  );
}
