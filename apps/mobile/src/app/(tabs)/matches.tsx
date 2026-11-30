import { Link } from 'expo-router';
import { useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';

import { FixtureCard } from '@/components/fixtures';
import { EmptyState, ErrorState, Loading, Screen, Segmented, useTheme } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { api } from '@/lib/api';
import { useAuth } from '@/lib/auth';
import { canManageMembers } from '@/lib/members';
import { useAsync } from '@/lib/use-async';

type Show = 'upcoming' | 'past';

export default function MatchesScreen() {
  const t = useTheme();
  const auth = useAuth();
  const [show, setShow] = useState<Show>('upcoming');
  const fixtures = useAsync(() => (show === 'upcoming' ? api.fixtures() : api.pastFixtures()), [show]);
  const isAdmin = auth.status === 'signedIn' && canManageMembers(auth.member.role);

  return (
    <Screen title="Matches" subtitle="Fixtures, your availability and results.">
      {isAdmin ? (
        <Link href="/admin/fixtures/new" style={[styles.link, { color: t.link }]}>
          <Text>Add a fixture →</Text>
        </Link>
      ) : null}
      <Segmented
        label="Show"
        value={show}
        onChange={setShow}
        options={[
          { value: 'upcoming', label: 'Upcoming' },
          { value: 'past', label: 'Results' },
        ]}
      />
      {fixtures.status === 'loading' ? <Loading label="Loading fixtures…" /> : null}
      {fixtures.status === 'error' ? <ErrorState message={fixtures.message} onRetry={fixtures.reload} /> : null}
      {fixtures.status === 'success' && fixtures.data.length === 0 ? (
        <EmptyState
          title={show === 'upcoming' ? 'No fixtures coming up' : 'No results yet'}
          message={show === 'upcoming' ? 'New fixtures appear here when the club adds them.' : 'Played and cancelled matches appear here.'}
        />
      ) : null}
      {fixtures.status === 'success' ? (
        <View style={styles.list}>
          {fixtures.data.map((f) => (
            <FixtureCard key={f.id} fixture={f} />
          ))}
        </View>
      ) : null}
    </Screen>
  );
}

const styles = StyleSheet.create({
  link: { fontWeight: '700', fontSize: 15, paddingVertical: Spacing.xs },
  list: { gap: Spacing.sm },
});
