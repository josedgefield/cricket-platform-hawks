import { useState } from 'react';
import { Linking, Pressable, StyleSheet, Text, View } from 'react-native';

import { Body, Button, Card, Field, Loading, Notice, SectionTitle, useTheme } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { api, type TwoFactorStatus } from '@/lib/api';
import { useAsync } from '@/lib/use-async';

function message(e: unknown): string {
  return e instanceof Error ? e.message : String(e);
}

/** Two-step sign-in: turn it on with an authenticator app, see recovery codes once, turn it off (players). */
export function TwoFactorCard() {
  const status = useAsync(() => api.twoFactor(), []);
  const [codes, setCodes] = useState<string[] | null>(null);

  return (
    <Card style={styles.card}>
      <SectionTitle>Two-step sign-in</SectionTitle>
      {status.status === 'loading' ? <Loading /> : null}
      {status.status === 'error' ? <Notice tone="error">{status.message}</Notice> : null}
      {codes ? <RecoveryCodes codes={codes} onDone={() => { setCodes(null); status.reload(); }} /> : null}
      {status.status === 'success' && !codes ? (
        status.data.enabled ? (
          <Enabled status={status.data} onChange={status.reload} />
        ) : (
          <SetUp status={status.data} onEnabled={setCodes} />
        )
      ) : null}
    </Card>
  );
}

function SetUp({ status, onEnabled }: { status: TwoFactorStatus; onEnabled: (codes: string[]) => void }) {
  const t = useTheme();
  const [setup, setSetup] = useState<{ secret: string; uri: string } | null>(null);
  const [code, setCode] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const start = async () => {
    setBusy(true);
    setError(null);
    try {
      setSetup(await api.setUpTwoFactor());
    } catch (e) {
      setError(message(e));
    } finally {
      setBusy(false);
    }
  };

  const confirm = async () => {
    setBusy(true);
    setError(null);
    try {
      onEnabled((await api.enableTwoFactor(code.trim())).codes);
    } catch (e) {
      setError(message(e));
      setBusy(false);
    }
  };

  return (
    <>
      {status.required ? (
        <Notice tone="warning">
          As an admin you need two-step sign-in before you can use admin features (users, finances, notices,
          fixtures). It takes two minutes.
        </Notice>
      ) : (
        <Body muted>Optional for players: a code from your phone as well as your password.</Body>
      )}
      {!setup ? (
        <Button label="Set up two-step sign-in" onPress={start} busy={busy} />
      ) : (
        <View style={{ gap: Spacing.md }}>
          <Body>
            1. Install an authenticator app (Google Authenticator, Microsoft Authenticator or 1Password).
          </Body>
          <Body>2. Add Hawks CC to it. On this phone, tap the link; otherwise choose “enter a setup key” and type:</Body>
          <Text selectable style={[styles.secret, { color: t.text, borderColor: t.border }]}>
            {setup.secret}
          </Text>
          <Pressable accessibilityRole="link" onPress={() => void Linking.openURL(setup.uri).catch(() => undefined)}>
            <Text style={{ color: t.link, fontWeight: '700' }}>Open in my authenticator app →</Text>
          </Pressable>
          <Body>3. Enter the 6-digit code the app shows:</Body>
          <Field
            label="Code"
            value={code}
            onChangeText={setCode}
            keyboardType="number-pad"
            inputMode="numeric"
            autoComplete="one-time-code"
            maxLength={6}
          />
          <Button label="Turn on" onPress={confirm} busy={busy} disabled={code.trim().length !== 6} />
        </View>
      )}
      {error ? <Notice tone="error">{error}</Notice> : null}
    </>
  );
}

function RecoveryCodes({ codes, onDone }: { codes: string[]; onDone: () => void }) {
  const t = useTheme();
  return (
    <View style={{ gap: Spacing.md }}>
      <Notice tone="success">Two-step sign-in is on.</Notice>
      <Body>
        Save these recovery codes somewhere safe (a password manager, or a photo you keep private). Each one signs you
        in once if you lose your phone. They won't be shown again.
      </Body>
      <Text selectable style={[styles.codes, { color: t.text, borderColor: t.border }]}>
        {codes.join('\n')}
      </Text>
      <Button label="I've saved them" onPress={onDone} />
    </View>
  );
}

function Enabled({ status, onChange }: { status: TwoFactorStatus; onChange: () => void }) {
  const [turningOff, setTurningOff] = useState(false);
  const [code, setCode] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const disable = async () => {
    setBusy(true);
    setError(null);
    try {
      await api.disableTwoFactor(code.trim());
      onChange();
    } catch (e) {
      setError(message(e));
      setBusy(false);
    }
  };

  return (
    <>
      <Body>On. You'll enter a code from your authenticator app when you sign in.</Body>
      <Body muted>
        {status.recoveryCodesLeft} recovery {status.recoveryCodesLeft === 1 ? 'code' : 'codes'} left.
        {status.recoveryCodesLeft <= 2 ? ' Running low: ask support to reset it, then set it up again for new codes.' : ''}
      </Body>
      {!status.required && !turningOff ? <Button label="Turn off" variant="outline" onPress={() => setTurningOff(true)} /> : null}
      {turningOff ? (
        <>
          <Field label="Code from your app, to confirm" value={code} onChangeText={setCode} keyboardType="number-pad" inputMode="numeric" maxLength={20} />
          <View style={styles.actions}>
            <Button label="Turn off" variant="danger" onPress={disable} busy={busy} />
            <Button label="Keep it on" variant="outline" onPress={() => setTurningOff(false)} />
          </View>
        </>
      ) : null}
      {error ? <Notice tone="error">{error}</Notice> : null}
    </>
  );
}

const styles = StyleSheet.create({
  card: { gap: Spacing.md },
  secret: { fontFamily: 'monospace', fontSize: 16, letterSpacing: 1, borderWidth: 1, borderRadius: 8, padding: 12 },
  codes: { fontFamily: 'monospace', fontSize: 16, lineHeight: 26, borderWidth: 1, borderRadius: 8, padding: 12 },
  actions: { flexDirection: 'row', gap: Spacing.sm, flexWrap: 'wrap' },
});
