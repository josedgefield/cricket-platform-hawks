import { useEffect, useState } from 'react';
import { StyleSheet, View } from 'react-native';

import { Body, Button, Card, Loading, Notice, SectionTitle, Toggle } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { api, type NotificationSettings } from '@/lib/api';
import { pushPermission, pushSupported, registerForPush, type PushPermission } from '@/lib/push';
import { useAsync } from '@/lib/use-async';

function message(e: unknown): string {
  return e instanceof Error ? e.message : String(e);
}

/** Turn notifications on for this phone, and choose what they're about. */
export function NotificationsCard() {
  const settings = useAsync(() => api.notificationSettings(), []);
  const [current, setCurrent] = useState<NotificationSettings | null>(null);
  const [permission, setPermission] = useState<PushPermission | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const loaded = settings.status === 'success' ? settings.data : null;
  useEffect(() => {
    if (loaded) setCurrent(loaded);
  }, [loaded]);

  useEffect(() => {
    if (pushSupported) void pushPermission().then(setPermission);
  }, []);

  const turnOn = async () => {
    setBusy(true);
    setError(null);
    const problem = await registerForPush(true);
    setError(problem);
    setPermission(await pushPermission());
    settings.reload();
    setBusy(false);
  };

  const change = async (topic: string, enabled: boolean) => {
    setError(null);
    try {
      setCurrent(await api.updateNotificationSettings({ [topic]: enabled }));
    } catch (e) {
      setError(message(e));
    }
  };

  return (
    <Card style={styles.card}>
      <SectionTitle>Notifications</SectionTitle>
      {!pushSupported ? (
        <Body muted>
          Notifications come to the phone app. These choices apply there; the web version can’t receive them.
        </Body>
      ) : permission === 'granted' ? (
        <Body muted>On for this phone. Choose what you hear about:</Body>
      ) : (
        <View style={{ gap: Spacing.sm }}>
          <Body muted>Get a notification for new club notices, when you’re picked, and when a match is cancelled.</Body>
          <View style={{ flexDirection: 'row' }}>
            <Button label="Turn on notifications" onPress={turnOn} busy={busy} />
          </View>
        </View>
      )}
      {error ? <Notice tone="warning">{error}</Notice> : null}
      {settings.status === 'loading' ? <Loading /> : null}
      {settings.status === 'error' ? <Notice tone="error">{settings.message}</Notice> : null}
      {current
        ? current.topics.map((t) => (
            <Toggle key={t.topic} label={t.label} value={t.enabled} onChange={(v) => void change(t.topic, v)} />
          ))
        : null}
    </Card>
  );
}

const styles = StyleSheet.create({
  card: { gap: Spacing.md },
});
