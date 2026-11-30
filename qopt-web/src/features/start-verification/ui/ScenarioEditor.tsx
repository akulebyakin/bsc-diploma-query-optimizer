import { useState } from 'react';
import { useCreateScenario } from '@/entities/verification';
import { isApiError, type ScenarioVersion } from '@/shared/api';
import { ERR } from '@/shared/config/messages';
import { Banner, Button, TextArea, TextField } from '@/shared/ui';
import styles from './VerifyForm.module.css';

interface Props {
  suggestionId: number;
  /** Document to start from: the selected version, else the draft of the last verification; null for none. */
  start: Record<string, unknown> | null;
  onStored: (version: ScenarioVersion) => void;
  onClose: () => void;
}

/**
 * Edits a scenario document as JSON and stores it as the suggestion's next version (ADR 0042). The server checks it
 * with the reader of the headless runner and against the suggestion's change; its messages are listed as they come.
 */
export function ScenarioEditor({ suggestionId, start, onStored, onClose }: Props) {
  const create = useCreateScenario(suggestionId);
  const [text, setText] = useState(() => (start ? JSON.stringify(start, null, 2) : ''));
  const [name, setName] = useState('');
  const [problems, setProblems] = useState<string[]>([]);

  const save = () => {
    let document: unknown;
    try {
      document = JSON.parse(text);
    } catch {
      setProblems(['The document is not valid JSON.']);
      return;
    }
    if (!document || typeof document !== 'object' || Array.isArray(document)) {
      setProblems(['The document must be a JSON object.']);
      return;
    }
    setProblems([]);
    create.mutate(
      { name: name.trim() || null, document: document as Record<string, unknown> },
      {
        onSuccess: onStored,
        onError: (error) => {
          if (isApiError(error) && error.code === 'INVALID_SCENARIO')
            setProblems(error.problem.scenarioErrors ?? ['The scenario is not valid for this suggestion.']);
          else if (isApiError(error) && error.status === 403) setProblems([ERR.ERR08]);
          else if (isApiError(error) && error.status === 0) setProblems([ERR.ERR13]);
          else setProblems([ERR.ERR19((isApiError(error) && error.problem.reference) || 'not available')]);
        },
      },
    );
  };

  return (
    <section className={styles.editor} aria-label="Scenario editor">
      {start ? null : (
        <p className={styles.note}>
          No draft yet: run one verification with the default settings, then edit the scenario it used.
        </p>
      )}
      <TextField
        label="Name (optional)"
        maxLength={200}
        value={name}
        onChange={(e) => setName(e.target.value)}
      />
      <TextArea
        label="Scenario document (JSON)"
        hint="Settings, parameter shapes and fixed values may change; the index or the statements may not."
        rows={16}
        spellCheck={false}
        className={styles.json}
        value={text}
        onChange={(e) => setText(e.target.value)}
      />
      {problems.length ? (
        <Banner tone="error">
          <ul className={styles.problems}>
            {problems.map((p) => (
              <li key={p}>{p}</li>
            ))}
          </ul>
        </Banner>
      ) : null}
      <div className={styles.editorButtons}>
        <Button type="button" onClick={onClose}>
          Close editor
        </Button>
        <Button type="button" variant="primary" loading={create.isPending} onClick={save}>
          Save as new version
        </Button>
      </div>
    </section>
  );
}
