import { useState } from 'react';
import { StyleSheet, View } from 'react-native';

import { Body, Button, Card, Notice, SectionTitle } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { api, type ReminderResult } from '@/lib/api';
import { money, relativeTime } from '@/lib/format';
import { useAsync } from '@/lib/use-async';

function summary(r: ReminderResult): string {
  const parts = [`${r.reminded} reminded`];
  if (r.remindedRecently) parts.push(`${r.remindedRecently} skipped (reminded in the last 7 days)`);
  if (r.nothingOwed) parts.push(`${r.nothingOwed} owe nothing`);
  if (r.notActive) parts.push(`${r.notActive} not active`);
  return parts.join(', ') + '.';
}

/** Club finances: remind everyone who owes, and what was sent recently. */
export function RemindersCard() {
  const recent = useAsync(() => api.reminders(), []);
  const [confirming, setConfirming] = useState(false);
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState<{ tone: 'success' | 'error'; text: string } | null>(null);

  const send = async () => {
    setBusy(true);
    setResult(null);
    try {
      setResult({ tone: 'success', text: summary(await api.sendReminders()) });
      setConfirming(false);
      recent.reload();
    } catch (e) {
      setResult({ tone: 'error', text: e instanceof Error ? e.message : String(e) });
    } finally {
      setBusy(false);
    }
  };

  return (
    <Card style={styles.card}>
      <SectionTitle>Payment reminders</SectionTitle>
      <Body muted>
        Emails each member who owes what's due, and sends a notification that doesn't show amounts. Nobody is reminded
        more than once a week.
      </Body>
      {confirming ? (
        <View style={styles.row}>
          <Button label="Yes, send reminders" onPress={send} busy={busy} />
          <Button label="Cancel" variant="outline" onPress={() => setConfirming(false)} />
        </View>
      ) : (
        <View style={styles.row}>
          <Button label="Remind everyone who owes…" variant="outline" onPress={() => setConfirming(true)} />
        </View>
      )}
      {result ? <Notice tone={result.tone}>{result.text}</Notice> : null}
      {recent.status === 'success' && recent.data.length > 0 ? (
        <View style={{ gap: 4 }}>
          <Body style={{ fontWeight: '700' }}>Recently sent</Body>
          {recent.data.slice(0, 8).map((r) => (
            <Body key={r.id} muted style={styles.small}>
              {r.memberName}: {money(r.owedCents)} · {relativeTime(r.createdAt)}
              {r.emailStatus === 'failed' ? ' · email failed' : ''}
            </Body>
          ))}
        </View>
      ) : null}
    </Card>
  );
}

/** One member's page: remind just them. */
export function RemindMember({ memberId }: { memberId: string }) {
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState<{ tone: 'success' | 'error' | 'info'; text: string } | null>(null);

  const send = async () => {
    setBusy(true);
    setResult(null);
    try {
      const r = await api.sendReminders([memberId]);
      setResult(
        r.reminded
          ? { tone: 'success', text: 'Reminder sent.' }
          : r.remindedRecently
            ? { tone: 'info', text: 'Already reminded in the last 7 days.' }
            : r.nothingOwed
              ? { tone: 'info', text: 'They owe nothing.' }
              : { tone: 'info', text: 'Only active members can be reminded.' },
      );
    } catch (e) {
      setResult({ tone: 'error', text: e instanceof Error ? e.message : String(e) });
    } finally {
      setBusy(false);
    }
  };

  return (
    <View style={{ gap: Spacing.sm }}>
      <View style={styles.row}>
        <Button label="Send a payment reminder" variant="outline" onPress={send} busy={busy} />
      </View>
      {result ? <Notice tone={result.tone}>{result.text}</Notice> : null}
    </View>
  );
}

const styles = StyleSheet.create({
  card: { gap: Spacing.md },
  row: { flexDirection: 'row', flexWrap: 'wrap', gap: Spacing.sm },
  small: { fontSize: 13 },
});
