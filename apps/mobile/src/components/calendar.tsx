import { useState } from 'react';
import { Linking, Platform, Share, StyleSheet, Text, View } from 'react-native';

import { Body, Button, Card, Loading, Notice, SectionTitle, useTheme } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { api } from '@/lib/api';
import { useAsync } from '@/lib/use-async';

function message(e: unknown): string {
  return e instanceof Error ? e.message : String(e);
}

/**
 * A private link that puts the club's fixtures in the member's own calendar app (Google, Apple, Outlook).
 * The server only keeps a hash of the link, so it's shown once; making a new one turns the old one off.
 */
export function CalendarCard() {
  const t = useTheme();
  const status = useAsync(() => api.calendar(), []);
  const [url, setUrl] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const run = async (action: () => Promise<void>) => {
    setBusy(true);
    setError(null);
    try {
      await action();
    } catch (e) {
      setError(message(e));
    } finally {
      setBusy(false);
    }
  };

  const create = () =>
    run(async () => {
      setUrl((await api.createCalendar()).url);
      status.reload();
    });

  const turnOff = () =>
    run(async () => {
      await api.turnOffCalendar();
      setUrl(null);
      status.reload();
    });

  const share = async () => {
    if (!url) return;
    try {
      await Share.share({ message: url });
    } catch {
      // Sharing isn't available here: the link is on screen to copy.
    }
  };

  // Apple Calendar subscribes straight from a webcal:// link.
  const openInCalendar = () => {
    if (url) void Linking.openURL(url.replace(/^https?:\/\//, 'webcal://'));
  };

  const active = status.status === 'success' && status.data.active;

  return (
    <Card style={styles.card}>
      <SectionTitle>Match calendar</SectionTitle>
      <Body muted>
        Put the club's fixtures in your phone's calendar. Changes and cancellations show up there on their own (calendar
        apps check every few hours).
      </Body>
      {status.status === 'loading' ? <Loading /> : null}
      {status.status === 'error' ? <Notice tone="error">{status.message}</Notice> : null}
      {error ? <Notice tone="error">{error}</Notice> : null}

      {url ? (
        <View style={{ gap: Spacing.sm }}>
          <Text selectable style={[styles.link, { color: t.text }]}>
            {url}
          </Text>
          <Body muted style={{ fontSize: 13 }}>
            Keep this link private: anyone with it can see the fixtures and your availability. It's only shown now.
            {'\n'}• iPhone: tap “Add to calendar”.
            {'\n'}• Google Calendar: on a computer, Other calendars → + → From URL, and paste the link.
            {'\n'}• Outlook: Add calendar → Subscribe from web.
          </Body>
          <View style={styles.row}>
            {Platform.OS !== 'android' ? <Button label="Add to calendar" onPress={openInCalendar} /> : null}
            <Button label="Share link" variant="outline" onPress={share} />
          </View>
        </View>
      ) : null}

      {status.status === 'success' ? (
        <View style={styles.row}>
          <Button
            label={active ? 'Make a new link' : 'Get my calendar link'}
            variant={active ? 'outline' : 'navy'}
            onPress={create}
            busy={busy}
          />
          {active ? <Button label="Turn off" variant="danger" onPress={turnOff} busy={busy} /> : null}
        </View>
      ) : null}
      {active && !url ? (
        <Body muted style={{ fontSize: 13 }}>
          Your calendar link is on. Lost it? Make a new link; the old one stops working.
        </Body>
      ) : null}
    </Card>
  );
}

const styles = StyleSheet.create({
  card: { gap: Spacing.md },
  row: { flexDirection: 'row', flexWrap: 'wrap', gap: Spacing.sm },
  link: { fontSize: 13, fontFamily: 'monospace' },
});
