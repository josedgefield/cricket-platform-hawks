import { Link } from 'expo-router';
import { useState } from 'react';
import { Platform, Share, StyleSheet, Text, View } from 'react-native';

import { Body, Button, Card, Field, Notice, SectionTitle, useTheme } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { api } from '@/lib/api';
import { shortDate } from '@/lib/format';
import { useAsync } from '@/lib/use-async';

function message(e: unknown): string {
  return e instanceof Error ? e.message : String(e);
}

/** Hands the JSON to the member: a file download on the web, the share sheet on a phone. */
async function deliver(json: string) {
  if (Platform.OS === 'web') {
    const url = URL.createObjectURL(new Blob([json], { type: 'application/json' }));
    const a = document.createElement('a');
    a.href = url;
    a.download = 'hawks-my-data.json';
    a.click();
    setTimeout(() => URL.revokeObjectURL(url), 1000);
  } else {
    await Share.share({ message: json, title: 'My Hawks CC data' });
  }
}

/** More → Privacy: the notice, download my data, and asking for the account to be erased. */
export function PrivacyCard() {
  const t = useTheme();
  const requests = useAsync(() => api.myPrivacyRequests(), []);
  const [busy, setBusy] = useState<'download' | 'erase' | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [confirming, setConfirming] = useState(false);
  const [reason, setReason] = useState('');

  const download = async () => {
    setBusy('download');
    setError(null);
    try {
      await deliver(JSON.stringify(await api.myData(), null, 2));
    } catch (e) {
      setError(message(e));
    } finally {
      setBusy(null);
    }
  };

  const ask = async () => {
    setBusy('erase');
    setError(null);
    try {
      await api.requestErasure(reason.trim());
      setConfirming(false);
      requests.reload();
    } catch (e) {
      setError(message(e));
    } finally {
      setBusy(null);
    }
  };

  const open = requests.status === 'success' ? requests.data.find((r) => r.status === 'open') : undefined;
  const lastDeclined =
    requests.status === 'success' ? requests.data.find((r) => r.status === 'declined') : undefined;

  return (
    <Card style={styles.card}>
      <SectionTitle>Privacy and your data</SectionTitle>
      <Link href="/privacy" style={{ color: t.link, fontWeight: '700', fontSize: 15 }}>
        <Text>Read the privacy notice →</Text>
      </Link>
      <Body muted>Download a copy of what the app holds about you: your profile, payments, availability, replies and feedback.</Body>
      <View style={styles.row}>
        <Button label="Download my data" variant="outline" onPress={download} busy={busy === 'download'} />
      </View>
      {error ? <Notice tone="error">{error}</Notice> : null}

      {open ? (
        <Notice tone="info">
          You asked for your account to be deleted on {shortDate(open.createdAt)}. Support will handle it and may contact
          you first (for example about unpaid fees).
        </Notice>
      ) : confirming ? (
        <View style={{ gap: Spacing.sm }}>
          <Body>
            Support will delete your name, email, phone and sign-in, and you'll be signed out everywhere. The club keeps
            its finance records (anonymised) because it must keep accounts. This can't be undone.
          </Body>
          <Field label="Anything we should know? (optional)" value={reason} onChangeText={setReason} multiline />
          <View style={styles.row}>
            <Button label="Ask to delete my account" variant="danger" onPress={ask} busy={busy === 'erase'} />
            <Button label="Cancel" variant="outline" onPress={() => setConfirming(false)} />
          </View>
        </View>
      ) : (
        <View style={{ gap: Spacing.sm }}>
          {lastDeclined ? (
            <Notice tone="warning">
              Your last request was declined{lastDeclined.note ? `: ${lastDeclined.note}` : '.'}
            </Notice>
          ) : null}
          <View style={styles.row}>
            <Button label="Delete my account…" variant="outline" onPress={() => setConfirming(true)} />
          </View>
        </View>
      )}
    </Card>
  );
}

const styles = StyleSheet.create({
  card: { gap: Spacing.md },
  row: { flexDirection: 'row', flexWrap: 'wrap', gap: Spacing.sm },
});
