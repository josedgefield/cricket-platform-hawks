import { useState } from 'react';
import { StyleSheet, View } from 'react-native';

import { AdminOnly, BackLink } from '@/components/admin';
import { Body, Button, Card, Chip, EmptyState, ErrorState, Loading, Notice, Screen, Segmented } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { api, type FeedbackItem } from '@/lib/api';
import { relativeTime } from '@/lib/format';
import { useAsync } from '@/lib/use-async';

type Show = 'new' | 'read' | 'done';
const CATEGORY: Record<FeedbackItem['category'], string> = { app: 'App', club: 'Club', other: 'Other' };

export default function FeedbackInboxScreen() {
  return (
    <AdminOnly>
      <Inbox />
    </AdminOnly>
  );
}

function Inbox() {
  const [show, setShow] = useState<Show>('new');
  const items = useAsync(() => api.feedback(show), [show]);
  const [error, setError] = useState<string | null>(null);

  const move = async (item: FeedbackItem, status: Show) => {
    setError(null);
    try {
      await api.setFeedbackStatus(item.id, status);
      items.reload();
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
    }
  };

  return (
    <Screen title="Feedback" subtitle="What members sent the committee.">
      <BackLink href="/more" label="More" />
      <Segmented
        label="Show"
        value={show}
        onChange={setShow}
        options={[
          { value: 'new', label: 'New' },
          { value: 'read', label: 'Read' },
          { value: 'done', label: 'Done' },
        ]}
      />
      {error ? <Notice tone="error">{error}</Notice> : null}
      {items.status === 'loading' ? <Loading /> : null}
      {items.status === 'error' ? <ErrorState message={items.message} onRetry={items.reload} /> : null}
      {items.status === 'success' && items.data.length === 0 ? (
        <EmptyState title="Nothing here" message={show === 'new' ? 'No new feedback.' : `No feedback marked ${show}.`} />
      ) : null}
      {items.status === 'success'
        ? items.data.map((f) => (
            <Card key={f.id} style={styles.card}>
              <View style={styles.row}>
                <Chip label={CATEGORY[f.category]} tone="navy" />
                <Body muted style={styles.small}>
                  {f.from ?? 'Anonymous'} · {relativeTime(f.createdAt)}
                </Body>
              </View>
              <Body>{f.body}</Body>
              <View style={styles.row}>
                {show !== 'read' ? <Button label="Mark read" variant="outline" onPress={() => move(f, 'read')} /> : null}
                {show !== 'done' ? <Button label="Done" variant="outline" onPress={() => move(f, 'done')} /> : null}
                {show !== 'new' ? <Button label="Back to new" variant="outline" onPress={() => move(f, 'new')} /> : null}
              </View>
            </Card>
          ))
        : null}
    </Screen>
  );
}

const styles = StyleSheet.create({
  card: { gap: Spacing.sm },
  row: { flexDirection: 'row', alignItems: 'center', gap: Spacing.sm, flexWrap: 'wrap' },
  small: { fontSize: 13 },
});
