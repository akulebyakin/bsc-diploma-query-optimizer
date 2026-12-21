import { useState } from 'react';
import type { AgentKey } from '@/shared/api';
import { formatDateTime } from '@/shared/lib/format';
import {
  Button,
  Card,
  Chip,
  ConfirmDialog,
  InlineError,
  SkeletonBlock,
  toast,
  type ChipTone,
  type IconName,
} from '@/shared/ui';
import { useAgentKeys, useRevokeAgentKey } from '../api/agent-keys';
import { CreateAgentKeyDialog } from './CreateAgentKeyDialog';
import styles from './AgentKeys.module.css';

const statusChip: Record<AgentKey['status'], { label: string; tone: ChipTone; icon: IconName }> = {
  ACTIVE: { label: 'Active', tone: 'success', icon: 'circle-check' },
  EXPIRED: { label: 'Expired', tone: 'neutral', icon: 'circle-minus' },
  REVOKED: { label: 'Revoked', tone: 'neutral', icon: 'circle-x' },
};

/** Profile card "AI agents" (ADR 0063): the own keys for the MCP endpoint, a new key and revoking one. */
export function AgentKeysCard() {
  const keys = useAgentKeys();
  const revoke = useRevokeAgentKey();
  const [creating, setCreating] = useState(false);
  const [revoking, setRevoking] = useState<AgentKey | null>(null);

  return (
    <Card
      title="AI agents"
      info="Keys let an AI agent such as Claude Code or Cursor read the problems and suggestions of one project over MCP and, if allowed, verify a fix."
      actions={
        <Button icon="plus" onClick={() => setCreating(true)}>
          New key
        </Button>
      }
    >
      {keys.isError ? (
        <InlineError noun="your agent keys" onRetry={() => void keys.refetch()} retrying={keys.isFetching} />
      ) : !keys.data ? (
        <SkeletonBlock lines={2} label="Loading your agent keys" />
      ) : keys.data.length === 0 ? (
        <p className={styles.note}>No keys.</p>
      ) : (
        <ul className={styles.list}>
          {keys.data.map((k) => (
            <li key={k.id} className={styles.row}>
              <div className={styles.main}>
                <span className={styles.name}>{k.name}</span>
                <span className={styles.meta}>
                  {k.projectName} · {k.scope === 'VERIFY' ? 'Read and verify' : 'Read'} · …{k.hint} ·{' '}
                  {k.lastUsedAt ? `used ${formatDateTime(k.lastUsedAt)}` : 'never used'}
                  {k.status === 'ACTIVE' ? ` · until ${formatDateTime(k.expiresAt)}` : ''}
                </span>
              </div>
              <Chip {...statusChip[k.status]} />
              {k.status === 'ACTIVE' ? (
                <Button variant="ghost" onClick={() => setRevoking(k)} aria-label={`Revoke ${k.name}`}>
                  Revoke
                </Button>
              ) : null}
            </li>
          ))}
        </ul>
      )}
      <CreateAgentKeyDialog open={creating} onClose={() => setCreating(false)} />
      <ConfirmDialog
        open={revoking !== null}
        title="Revoke key?"
        text={`The agent with "${revoking?.name ?? ''}" loses access at once.`}
        confirmLabel="Revoke"
        cancelLabel="Keep"
        danger
        loading={revoke.isPending}
        onCancel={() => setRevoking(null)}
        onConfirm={() =>
          revoking &&
          revoke.mutate(revoking.id, {
            onSuccess: () => {
              toast.success('Key revoked.');
              setRevoking(null);
            },
          })
        }
      />
    </Card>
  );
}
