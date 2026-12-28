import { useEffect } from 'react';
import { roleNames } from '@/entities/session';
import { DisplaySettingsForm } from '@/features/display-settings';
import { ProfileNameForm, useProfile } from '@/features/edit-profile';
import { AgentKeysCard } from '@/features/manage-agent-keys';
import { formatDateTime } from '@/shared/lib/format';
import { Card, InfoTip, InlineError, PageHeader, SkeletonBlock } from '@/shared/ui';
import styles from './ProfilePage.module.css';

/** Profile: the own account, reached from the account menu (ADR 0056). Only the name can be changed here;
 * the keys of AI agents (ADR 0063) are managed here too. */
export function ProfilePage() {
  const profile = useProfile();
  useEffect(() => {
    document.title = 'Account - Query Optimizer';
  }, []);
  return (
    <>
      <PageHeader title="Account" />
      <div className={styles.cards}>
        {profile.isError ? (
          <InlineError
            noun="your profile"
            onRetry={() => void profile.refetch()}
            retrying={profile.isFetching}
          />
        ) : profile.data ? (
          <>
            <Card title="Name">
              <ProfileNameForm profile={profile.data} />
            </Card>
            <Card title="Sign-in">
              <dl className={styles.facts}>
                <div>
                  <dt>E-mail</dt>
                  <dd>
                    {profile.data.email} <InfoTip>Your sign-in name. An administrator can change it.</InfoTip>
                  </dd>
                </div>
                <div>
                  <dt>Roles</dt>
                  <dd>{profile.data.roles.map((r) => roleNames[r]).join(', ')}</dd>
                </div>
                <div>
                  <dt>Last sign-in</dt>
                  <dd>{profile.data.lastSignInAt ? formatDateTime(profile.data.lastSignInAt) : 'Never'}</dd>
                </div>
              </dl>
            </Card>
            <Card title="Display">
              <DisplaySettingsForm />
            </Card>
            <AgentKeysCard />
          </>
        ) : (
          <Card>
            <SkeletonBlock lines={4} label="Loading your profile" />
          </Card>
        )}
      </div>
    </>
  );
}
