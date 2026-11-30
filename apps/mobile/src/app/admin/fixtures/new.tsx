import { router } from 'expo-router';

import { AdminOnly, BackLink } from '@/components/admin';
import { FixtureForm } from '@/components/fixture-form';
import { Screen } from '@/components/ui';
import { api } from '@/lib/api';

export default function NewFixtureScreen() {
  return (
    <AdminOnly>
      <Screen title="Add a fixture" subtitle="Members can say whether they're available once it is added.">
        <BackLink href="/matches" label="Matches" />
        <FixtureForm
          submitLabel="Add fixture"
          onSubmit={async (input) => {
            const created = await api.createFixture(input);
            router.replace(`/matches/${created.fixture.id}`);
          }}
        />
      </Screen>
    </AdminOnly>
  );
}
