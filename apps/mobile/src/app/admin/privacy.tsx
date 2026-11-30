import { useState } from 'react';
import { StyleSheet, View } from 'react-native';

import { AdminOnly, BackLink } from '@/components/admin';
import { Body, Button, Card, Chip, EmptyState, ErrorState, Field, Loading, Notice, Screen, Segmented } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { api, type PrivacyRequest } from '@/lib/api';
import { useAuth } from '@/lib/auth';
import { relativeTime } from '@/lib/format';
import { useAsync } from '@/lib/use-async';

type Show = PrivacyRequest['status'];

/** Support's queue of "delete my account" requests. */
export default function PrivacyRequestsScreen() {
  return (
    <AdminOnly>
      <Queue />
    </AdminOnly>
  );
}

function Queue() {
  const auth = useAuth();
  const [show, setShow] = useState<Show>('open');
  const items = useAsync(() => api.privacyRequests(show), [show]);

  if (auth.status === 'signedIn' && auth.member.role !== 'superuser') {
    return (
      <Screen title="Privacy requests">
        <BackLink href="/more" label="More" />
        <Notice tone="info">Only support (a superuser) handles privacy requests.</Notice>
      </Screen>
    );
  }

  return (
    <Screen title="Privacy requests" subtitle="Members asking for their account to be deleted.">
      <BackLink href="/more" label="More" />
      <Segmented
        label="Show"
        value={show}
        onChange={setShow}
        options={[
          { value: 'open', label: 'Open' },
          { value: 'completed', label: 'Completed' },
          { value: 'declined', label: 'Declined' },
        ]}
      />
      {items.status === 'loading' ? <Loading /> : null}
      {items.status === 'error' ? <ErrorState message={items.message} onRetry={items.reload} /> : null}
      {items.status === 'success' && items.data.length === 0 ? (
        <EmptyState title="Nothing here" message={show === 'open' ? 'No open requests.' : `No ${show} requests.`} />
      ) : null}
      {items.status === 'success' ? items.data.map((r) => <RequestCard key={r.id} request={r} onDone={items.reload} />) : null}
    </Screen>
  );
}

function RequestCard({ request, onDone }: { request: PrivacyRequest; onDone: () => void }) {
  const [note, setNote] = useState('');
  const [confirming, setConfirming] = useState(false);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const act = async (action: () => Promise<unknown>) => {
    setBusy(true);
    setError(null);
    try {
      await action();
      onDone();
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
      setBusy(false);
    }
  };

  return (
    <Card style={styles.card}>
      <View style={styles.row}>
        <Chip label={request.status} tone={request.status === 'open' ? 'gold' : 'muted'} />
        <Body style={{ fontWeight: '700' }}>{request.memberName}</Body>
        <Body muted style={styles.small}>asked {relativeTime(request.createdAt)}</Body>
      </View>
      {request.reason ? <Body>“{request.reason}”</Body> : null}
      {request.note ? <Body muted>Note: {request.note}</Body> : null}
      {error ? <Notice tone="error">{error}</Notice> : null}
      {request.status === 'open' ? (
        <>
          <Body muted style={styles.small}>
            Check first whether they owe fees. Deleting removes their name, email, phone and sign-in and signs them out;
            finance and stats history stay, anonymised. It can't be undone.
          </Body>
          <Field label="Note (needed to decline)" value={note} onChangeText={setNote} />
          {confirming ? (
            <View style={styles.row}>
              <Button
                label="Yes, delete their data"
                variant="danger"
                busy={busy}
                onPress={() => act(() => api.completePrivacyRequest(request.id, note.trim()))}
              />
              <Button label="Cancel" variant="outline" onPress={() => setConfirming(false)} />
            </View>
          ) : (
            <View style={styles.row}>
              <Button label="Delete their data…" variant="danger" onPress={() => setConfirming(true)} />
              <Button
                label="Decline"
                variant="outline"
                busy={busy}
                onPress={() => act(() => api.declinePrivacyRequest(request.id, note.trim()))}
              />
            </View>
          )}
        </>
      ) : null}
    </Card>
  );
}

const styles = StyleSheet.create({
  card: { gap: Spacing.sm },
  row: { flexDirection: 'row', alignItems: 'center', gap: Spacing.sm, flexWrap: 'wrap' },
  small: { fontSize: 13 },
});
