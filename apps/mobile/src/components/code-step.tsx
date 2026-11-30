import { useState } from 'react';
import { StyleSheet } from 'react-native';

import { Body, Button, Card, Field, Notice } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { useAuth } from '@/lib/auth';

/** The second step of signing in: the code from the authenticator app, or a recovery code. */
export function CodeStep({ ticket, onDone, onRestart }: { ticket: string; onDone: () => void; onRestart: () => void }) {
  const auth = useAuth();
  const [code, setCode] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const submit = async () => {
    if (!code.trim()) return setError('Enter the 6-digit code from your authenticator app.');
    setBusy(true);
    setError(null);
    try {
      await auth.completeTwoFactor(ticket, code);
      onDone();
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
      setBusy(false);
    }
  };

  return (
    <Card style={styles.card}>
      <Body>Open your authenticator app and enter the 6-digit code for Hawks CC.</Body>
      <Field
        label="Code"
        value={code}
        onChangeText={setCode}
        keyboardType="number-pad"
        inputMode="numeric"
        autoComplete="one-time-code"
        textContentType="oneTimeCode"
        maxLength={20}
        onSubmitEditing={submit}
        hint="Lost your phone? Enter one of your recovery codes instead."
      />
      {error ? <Notice tone="error">{error}</Notice> : null}
      <Button label="Continue" onPress={submit} busy={busy} style={{ alignSelf: 'stretch' }} />
      <Button label="Start again" variant="outline" onPress={onRestart} />
    </Card>
  );
}

const styles = StyleSheet.create({
  card: { gap: Spacing.md },
});
