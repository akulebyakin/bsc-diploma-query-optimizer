import { useState, type FormEvent } from 'react';
import {
  isApiError,
  serverErrorReference,
  type AssistantModelRequest,
  type AssistantModelSetting,
  type AssistantModelTestResult,
  type AssistantProvider,
} from '@/shared/api';
import { ERR } from '@/shared/config/messages';
import { formatDateTime } from '@/shared/lib/format';
import { Banner, Button, Card, Chip, ConfirmDialog, SelectField, TextField, toast } from '@/shared/ui';
import {
  useRemoveAssistantModel,
  useSaveAssistantModel,
  useTestAssistantModel,
  type SlotId,
} from '../api/settings';
import styles from './ModelSlotCard.module.css';

const titles: Record<SlotId, string> = { primary: 'Main model', fallback: 'Fallback model' };
const purposes: Record<SlotId, string> = {
  primary: 'Answers every message.',
  fallback: 'Answers when the main model fails or times out. Optional.',
};

interface Values {
  provider: string;
  baseUrl: string;
  model: string;
  apiKey: string;
  reasoningEffort: string;
  inputUsdPerMillion: string;
  outputUsdPerMillion: string;
}

type Suggestion = Pick<Values, 'model' | 'reasoningEffort' | 'inputUsdPerMillion' | 'outputUsdPerMillion'>;

const NO_SUGGESTION: Suggestion = {
  model: '',
  reasoningEffort: '',
  inputUsdPerMillion: '',
  outputUsdPerMillion: '',
};

/** Filled in when the provider is chosen, so that only the key is left to enter (ADR 0096, prices of 2026-12-10). */
const SUGGESTED: Partial<Record<string, Suggestion>> = {
  ANTHROPIC: {
    model: 'claude-haiku-5-5',
    reasoningEffort: 'low',
    inputUsdPerMillion: '0.1',
    outputUsdPerMillion: '0.5',
  },
};

type Errors = Partial<Record<keyof Values, string>>;

function initial(setting: AssistantModelSetting | undefined, providers: AssistantProvider[]): Values {
  const provider = setting?.provider ?? providers[0]?.code ?? 'OPENAI';
  const preset = providers.find((p) => p.code === provider)?.baseUrl;
  return {
    provider,
    // a provider's own address is not repeated in the field: it is the placeholder
    baseUrl: setting?.baseUrl && setting.baseUrl !== preset ? setting.baseUrl : '',
    model: setting?.model ?? '',
    apiKey: '',
    reasoningEffort: setting?.reasoningEffort ?? '',
    inputUsdPerMillion: setting?.inputUsdPerMillion != null ? String(setting.inputUsdPerMillion) : '',
    outputUsdPerMillion: setting?.outputUsdPerMillion != null ? String(setting.outputUsdPerMillion) : '',
  };
}

function withProvider(
  v: Values,
  provider: string,
  setting: AssistantModelSetting | undefined,
  providers: AssistantProvider[],
): Values {
  if (setting?.provider === provider) return { ...initial(setting, providers), apiKey: v.apiKey };
  const untouched = SUGGESTED[v.provider]?.model === v.model;
  return { ...v, provider, ...(SUGGESTED[provider] ?? (untouched ? NO_SUGGESTION : {})) };
}

const FIELD_MESSAGES: Record<string, string> = {
  REQUIRED: 'Enter a value.',
  TOO_LONG: 'This value is too long.',
  INVALID_FORMAT: 'This value has the wrong format.',
  OUT_OF_RANGE: 'Enter a number from 0 to 1000.',
};

function validate(v: Values): Errors {
  const e: Errors = {};
  if (!v.model.trim()) e.model = 'Enter the model name, for example gpt-4.1-mini.';
  else if (/\s/.test(v.model.trim())) e.model = 'A model name has no spaces.';
  if (v.provider === 'CUSTOM' && !v.baseUrl.trim()) e.baseUrl = 'Enter the address of the server.';
  if (v.baseUrl.trim() && !/^https?:\/\/\S+$/.test(v.baseUrl.trim()))
    e.baseUrl = 'Enter an address that starts with https://.';
  if (/\s/.test(v.apiKey.trim())) e.apiKey = 'A key has no spaces.';
  if (v.reasoningEffort.trim() && !/^[a-z]+$/.test(v.reasoningEffort.trim()))
    e.reasoningEffort = 'Use lower-case letters, for example low.';
  for (const f of ['inputUsdPerMillion', 'outputUsdPerMillion'] as const) {
    const raw = v[f].trim();
    if (raw && !(Number(raw) >= 0 && Number(raw) <= 1000)) e[f] = FIELD_MESSAGES.OUT_OF_RANGE;
  }
  return e;
}

function request(v: Values): AssistantModelRequest {
  const body: AssistantModelRequest = {
    provider: v.provider as AssistantModelRequest['provider'],
    model: v.model.trim(),
  };
  if (v.baseUrl.trim()) body.baseUrl = v.baseUrl.trim();
  if (v.apiKey.trim()) body.apiKey = v.apiKey.trim();
  if (v.reasoningEffort.trim()) body.reasoningEffort = v.reasoningEffort.trim();
  if (v.inputUsdPerMillion.trim()) body.inputUsdPerMillion = Number(v.inputUsdPerMillion);
  if (v.outputUsdPerMillion.trim()) body.outputUsdPerMillion = Number(v.outputUsdPerMillion);
  return body;
}

function SourceChip({ setting }: { setting: AssistantModelSetting | undefined }) {
  if (setting?.source === 'APPLICATION') return <Chip label="Set here" tone="success" icon="check" />;
  if (setting?.source === 'ENVIRONMENT') return <Chip label="From the deployment" tone="info" icon="info" />;
  return <Chip label="Not configured" tone="neutral" icon="circle-minus" />;
}

function keyHint(setting: AssistantModelSetting | undefined, sameProvider: boolean) {
  if (!setting || !sameProvider)
    return 'The key of the provider. It is stored encrypted and never shown again.';
  if (setting.keyUnreadable) return undefined;
  if (setting.source === 'APPLICATION' && setting.keyHint)
    return `A key ending in …${setting.keyHint} is stored. Leave empty to keep it.`;
  if (setting.source === 'ENVIRONMENT' && setting.keySet)
    return 'The deployment has a key. Leave empty to test with it; enter a key to save these settings.';
  return 'The key of the provider. It is stored encrypted and never shown again.';
}

/** One model slot of the assistant (ADR 0054): what is in use now and a form to replace it. */
export function ModelSlotCard({
  slot,
  setting,
  providers,
  canStore,
}: {
  slot: SlotId;
  setting: AssistantModelSetting | undefined;
  providers: AssistantProvider[];
  canStore: boolean;
}) {
  const [values, setValues] = useState<Values>(() => initial(setting, providers));
  const [errors, setErrors] = useState<Errors>({});
  const [tested, setTested] = useState<AssistantModelTestResult | null>(null);
  const [confirming, setConfirming] = useState(false);
  const save = useSaveAssistantModel();
  const remove = useRemoveAssistantModel();
  const test = useTestAssistantModel();

  const preset = providers.find((p) => p.code === values.provider);
  const sameProvider = setting?.provider === values.provider;
  const set = (field: keyof Values) => (e: { target: { value: string } }) => {
    setValues((v) => ({ ...v, [field]: e.target.value }));
    setTested(null);
  };

  const failed = (error: unknown) => {
    if (isApiError(error) && error.code === 'VALIDATION_FAILED') {
      const next: Errors = {};
      for (const f of error.problem.fieldErrors ?? []) {
        const field = f.field as keyof Values;
        next[field] =
          field === 'apiKey' && f.code === 'REQUIRED'
            ? 'Enter the key of this provider.'
            : (FIELD_MESSAGES[f.code] ?? FIELD_MESSAGES.INVALID_FORMAT);
      }
      setErrors(next);
    } else if (isApiError(error) && error.code === 'ASSISTANT_UNAVAILABLE') {
      toast.error('Keys cannot be stored: the server has no encryption secret. See the deployment guide.');
    } else if (isApiError(error) && error.status === 0) {
      toast.error(ERR.ERR13);
    } else {
      toast.error(ERR.ERR19(serverErrorReference(error) ?? 'not available'));
    }
  };

  const checked = () => {
    const e = validate(values);
    setErrors(e);
    return Object.keys(e).length === 0;
  };

  const onSave = (e: FormEvent) => {
    e.preventDefault();
    if (!checked()) return;
    save.mutate(
      { slot, body: request(values) },
      {
        onSuccess: (settings) => {
          const saved = settings.models.find((m) => m.slot.toLowerCase() === slot);
          setValues(initial(saved, settings.providers));
          toast.success(`${titles[slot]} saved. The assistant uses it from the next message.`);
        },
        onError: failed,
      },
    );
  };

  const onTest = () => {
    if (!checked()) return;
    setTested(null);
    test.mutate({ slot, body: request(values) }, { onSuccess: setTested, onError: failed });
  };

  const onRemove = () =>
    remove.mutate(slot, {
      onSuccess: (settings) => {
        setConfirming(false);
        const now = settings.models.find((m) => m.slot.toLowerCase() === slot);
        setValues(initial(now, settings.providers));
        toast.success(`${titles[slot]} removed from the application.`);
      },
      onError: (error) => {
        setConfirming(false);
        failed(error);
      },
    });

  return (
    <Card title={titles[slot]} actions={<SourceChip setting={setting} />}>
      <p className={styles.purpose}>
        {purposes[slot]}
        {setting?.model ? (
          <>
            {' '}
            In use now: <strong>{setting.model}</strong>
            {setting.updatedAt ? `, saved ${formatDateTime(setting.updatedAt)}` : null}.
          </>
        ) : null}
      </p>
      {setting?.keyUnreadable ? (
        <Banner tone="warning" title="The stored key cannot be read">
          The encryption secret of the server changed. Enter the key again and save.
        </Banner>
      ) : null}
      <form className={styles.form} noValidate onSubmit={onSave} aria-label={`${titles[slot]} settings`}>
        <div className={styles.row}>
          <SelectField
            label="Provider"
            value={values.provider}
            onChange={(e) => {
              const provider = e.target.value;
              setValues((v) => withProvider(v, provider, setting, providers));
              setTested(null);
            }}
            options={providers.map((p) => ({ value: p.code, label: p.name }))}
          />
          <TextField
            label="Model"
            value={values.model}
            onChange={set('model')}
            placeholder="gpt-4.1-mini"
            autoComplete="off"
            spellCheck={false}
            error={errors.model}
          />
        </div>
        <TextField
          label={values.provider === 'CUSTOM' ? 'Server address' : 'Server address (optional)'}
          value={values.baseUrl}
          onChange={set('baseUrl')}
          placeholder={preset?.baseUrl ?? 'https://llm.example.com/v1'}
          hint={
            values.provider === 'CUSTOM'
              ? 'Base URL of an OpenAI-compatible API, ending before /chat/completions.'
              : 'Leave empty to use the address of the provider.'
          }
          autoComplete="off"
          spellCheck={false}
          error={errors.baseUrl}
        />
        <TextField
          label={values.provider === 'CUSTOM' ? 'API key (optional)' : 'API key'}
          type="password"
          revealable
          value={values.apiKey}
          onChange={set('apiKey')}
          autoComplete="new-password"
          spellCheck={false}
          hint={keyHint(setting, sameProvider)}
          error={errors.apiKey}
        />
        <div className={styles.row}>
          <TextField
            label="Reasoning effort (optional)"
            value={values.reasoningEffort}
            onChange={set('reasoningEffort')}
            placeholder="not sent"
            hint="For reasoning models, for example low."
            autoComplete="off"
            error={errors.reasoningEffort}
          />
          <TextField
            label="Input price, $ per 1M tokens"
            inputMode="decimal"
            value={values.inputUsdPerMillion}
            onChange={set('inputUsdPerMillion')}
            placeholder="0"
            error={errors.inputUsdPerMillion}
          />
          <TextField
            label="Output price, $ per 1M tokens"
            inputMode="decimal"
            value={values.outputUsdPerMillion}
            onChange={set('outputUsdPerMillion')}
            placeholder="0"
            error={errors.outputUsdPerMillion}
          />
        </div>
        {tested ? (
          tested.ok ? (
            <Banner tone="success" title="The model answered">
              {tested.model ?? values.model} answered in {tested.latencyMs} ms.
            </Banner>
          ) : (
            <Banner tone="error" title="The model did not answer">
              {testFailure(tested)}
              {tested.detail ? <span className={styles.detail}> ({tested.detail})</span> : null}
            </Banner>
          )
        ) : null}
        <div className={styles.actions}>
          {setting?.source === 'APPLICATION' ? (
            <Button variant="ghost" onClick={() => setConfirming(true)}>
              Remove
            </Button>
          ) : null}
          <Button onClick={onTest} loading={test.isPending}>
            Test connection
          </Button>
          <Button variant="primary" type="submit" loading={save.isPending} disabled={!canStore}>
            Save
          </Button>
        </div>
      </form>
      <ConfirmDialog
        open={confirming}
        title={`Remove the ${titles[slot].toLowerCase()}?`}
        text={`The settings and the stored key are deleted. The assistant goes back to the settings of the deployment${
          slot === 'primary' ? ', or is switched off if there are none' : ''
        }.`}
        confirmLabel="Remove"
        cancelLabel="Keep"
        danger
        loading={remove.isPending}
        onConfirm={onRemove}
        onCancel={() => setConfirming(false)}
      />
    </Card>
  );
}

function testFailure(result: AssistantModelTestResult): string {
  switch (result.error) {
    case 'CLIENT':
      return 'The provider refused the request. Check the key and the model name.';
    case 'TIMEOUT':
      return 'The provider did not answer in time.';
    case 'RATE_LIMITED':
      return 'The provider limits requests right now. Try again later or check the quota of the key.';
    case 'SERVER':
      return 'The provider had an error. Try again later.';
    case 'INVALID_RESPONSE':
      return 'The answer could not be used. Check the server address and the model name.';
    case 'INVALID_SETTINGS':
      return 'The server address cannot be used.';
    default:
      return 'The request failed.';
  }
}
