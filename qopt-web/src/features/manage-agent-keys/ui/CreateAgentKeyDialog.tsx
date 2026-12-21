import { useState } from 'react';
import { useProjects } from '@/entities/project';
import { isApiError, type AgentScope, type CreatedAgentKey } from '@/shared/api';
import { ERR, S } from '@/shared/config/messages';
import { copyText } from '@/shared/lib/clipboard';
import {
  Banner,
  Button,
  CodeBlock,
  Dialog,
  SegmentedControl,
  SelectField,
  TextField,
  toast,
} from '@/shared/ui';
import { useCreateAgentKey } from '../api/agent-keys';
import { claudeCodeCommand, mcpUrl } from '../model/mcp';
import styles from './AgentKeys.module.css';

const scopes = [
  { value: 'READ', label: 'Read' },
  { value: 'VERIFY', label: 'Read and verify' },
] as const;

/** New key for an AI agent (ADR 0063): label, project, scope; then the key once, with the Claude Code command. */
export function CreateAgentKeyDialog({ open, onClose }: { open: boolean; onClose: () => void }) {
  const projects = useProjects();
  const create = useCreateAgentKey();
  const [name, setName] = useState('');
  const [projectId, setProjectId] = useState('');
  const [scope, setScope] = useState<AgentScope>('READ');
  const [errors, setErrors] = useState<{ name?: string; projectId?: string }>({});
  const [created, setCreated] = useState<CreatedAgentKey | null>(null);

  const close = () => {
    setName('');
    setProjectId('');
    setScope('READ');
    setErrors({});
    setCreated(null);
    onClose();
  };

  const submit = () => {
    const found = {
      ...(name.trim() ? {} : { name: 'Enter a name.' }),
      ...(projectId ? {} : { projectId: 'Choose a project.' }),
    };
    setErrors(found);
    if (Object.keys(found).length) return;
    create.mutate(
      { name: name.trim(), projectId: Number(projectId), scope },
      {
        onSuccess: setCreated,
        onError: (error) =>
          toast.error(isApiError(error) && error.status === 0 ? ERR.ERR13 : ERR.ERR19('not available')),
      },
    );
  };

  const copy = async (text: string) => {
    if (await copyText(text)) toast.success(S.S01);
    else toast.error(ERR.ERR04);
  };

  return (
    <Dialog
      open={open}
      title={created ? 'Agent key created' : 'New agent key'}
      onClose={close}
      footer={
        created ? (
          <Button variant="primary" onClick={close}>
            Done
          </Button>
        ) : (
          <>
            <Button onClick={close}>Cancel</Button>
            <Button variant="primary" type="submit" form="agent-key" loading={create.isPending}>
              Create key
            </Button>
          </>
        )
      }
    >
      {created ? (
        <div className={styles.form}>
          <Banner tone="warning">Copy the key now. It is shown only once.</Banner>
          <div className={styles.keyField}>
            <input
              aria-label="Agent key"
              className={styles.keyInput}
              readOnly
              value={created.agentKey}
              onFocus={(e) => e.target.select()}
            />
            <Button icon="copy" onClick={() => void copy(created.agentKey)}>
              Copy
            </Button>
          </div>
          <CodeBlock label="Claude Code" code={claudeCodeCommand(created.agentKey)} />
          <p className={styles.note}>
            Other agents: <code>{mcpUrl()}</code> with the header <code>Authorization: Bearer …</code>
          </p>
        </div>
      ) : (
        <form
          id="agent-key"
          className={styles.form}
          noValidate
          onSubmit={(e) => {
            e.preventDefault();
            submit();
          }}
        >
          <TextField
            label="Name"
            autoComplete="off"
            maxLength={100}
            placeholder="Claude Code on my laptop"
            value={name}
            error={errors.name}
            onChange={(e) => setName(e.target.value)}
          />
          <SelectField
            label="Project"
            placeholder="Choose…"
            value={projectId}
            error={errors.projectId}
            options={(projects.data ?? []).map((p) => ({ value: String(p.id), label: p.name }))}
            onChange={(e) => setProjectId(e.target.value)}
          />
          <SegmentedControl
            legend="Access"
            name="agent-key-scope"
            value={scope}
            options={scopes}
            onChange={setScope}
            hint="Read: problems, suggestions, verifications. Read and verify: also start and cancel verifications, as far as your roles allow. The agent acts as you; the key works 90 days."
          />
        </form>
      )}
    </Dialog>
  );
}
