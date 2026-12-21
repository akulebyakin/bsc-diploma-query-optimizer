import { useEffect } from 'react';
import { roleNames } from '@/entities/session';
import { ProfileNameForm, useProfile } from '@/features/edit-profile';
import { AgentKeysCard } from '@/features/manage-agent-keys';
import { formatDateTime } from '@/shared/lib/format';
import { Card, InlineError, PageHeader, SkeletonBlock } from '@/shared/ui';
import styles from './ProfilePage.module.css';

/** Profile: the own account, reached from the account menu (ADR 0056). Only the name can be changed here;
 * the keys of AI agents (ADR 0063) are managed here too. */
export function ProfilePage() {
  const profile = useProfile();
  useEffect(() => {
    document.title = 'Profile - Query Optimizer';
  }, []);
  return (
    <>
      <PageHeader title="Profile" subtitle="Your account in Query Optimizer." />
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
            <Card title="Account">
              <dl className={styles.facts}>
                <div>
                  <dt>E-mail</dt>
                  <dd>
                    {profile.data.email}
                    <small>Your sign-in name. An administrator can change it.</small>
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
