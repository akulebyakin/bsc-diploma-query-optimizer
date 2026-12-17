import { ModelSlotCard, useAssistantSettings } from '@/features/configure-assistant';
import { useDelayedFlag } from '@/shared/lib/hooks';
import { Banner, InlineError, PageHeader, SkeletonRows } from '@/shared/ui';
import { AdminTabs } from './AdminTabs';
import styles from './AssistantSettingsPage.module.css';

/**
 * Administration > Assistant (Administrator only, ADR 0053): which language models the query tuning assistant uses.
 * Settings saved here override the deployment's environment per model and apply from the next message.
 */
export function AssistantSettingsPage() {
  const settings = useAssistantSettings();
  const skeleton = useDelayedFlag(settings.isPending);
  const data = settings.data;
  const slot = (s: 'PRIMARY' | 'FALLBACK') => data?.models.find((m) => m.slot === s);

  return (
    <>
      <PageHeader title="Administration" />
      <AdminTabs />
      {settings.isError ? (
        <InlineError
          noun="assistant settings"
          onRetry={() => void settings.refetch()}
          retrying={settings.isFetching}
        />
      ) : !data ? (
        skeleton ? (
          <SkeletonRows label="Loading assistant settings" />
        ) : null
      ) : (
        <div className={styles.page}>
          {data.enabled ? (
            <Banner tone="info" title="The assistant is on">
              Settings saved here replace those of the deployment and apply from the next message, without a
              restart. Keys are stored encrypted and are never shown again.
            </Banner>
          ) : (
            <Banner tone="warning" title="The assistant is off">
              Choose a provider, enter the model and the key of the main model and save: the assistant is
              switched on for everyone.
            </Banner>
          )}
          {!data.keysCanBeStored ? (
            <Banner tone="error" title="Keys cannot be stored">
              The server has no encryption secret (QOPT_ASSISTANT_SETTINGS_SECRET or the client secret of the
              API). You can test a model, but not save it.
            </Banner>
          ) : null}
          <ModelSlotCard
            slot="primary"
            setting={slot('PRIMARY')}
            providers={data.providers}
            canStore={data.keysCanBeStored}
          />
          <ModelSlotCard
            slot="fallback"
            setting={slot('FALLBACK')}
            providers={data.providers}
            canStore={data.keysCanBeStored}
          />
        </div>
      )}
    </>
  );
}
