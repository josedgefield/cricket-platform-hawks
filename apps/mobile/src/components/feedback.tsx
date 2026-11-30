import { useState } from 'react';
import { StyleSheet } from 'react-native';

import { Body, Button, Card, Field, Notice, SectionTitle, Segmented, Toggle } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { api } from '@/lib/api';

type Category = 'app' | 'club' | 'other';

/** Send feedback to the committee, with or without your name. */
export function FeedbackForm() {
  const [category, setCategory] = useState<Category>('club');
  const [body, setBody] = useState('');
  const [anonymous, setAnonymous] = useState(false);
  const [result, setResult] = useState<{ tone: 'success' | 'error'; text: string } | null>(null);
  const [busy, setBusy] = useState(false);

  const send = async () => {
    if (!body.trim()) return setResult({ tone: 'error', text: 'Write your feedback first.' });
    setBusy(true);
    setResult(null);
    try {
      await api.sendFeedback({ category, body: body.trim(), anonymous });
      setBody('');
      setResult({ tone: 'success', text: anonymous ? 'Sent anonymously. Thank you!' : 'Sent. Thank you!' });
    } catch (e) {
      setResult({ tone: 'error', text: e instanceof Error ? e.message : String(e) });
    } finally {
      setBusy(false);
    }
  };

  return (
    <Card style={styles.card}>
      <SectionTitle>Feedback</SectionTitle>
      <Body muted>Ideas, problems, or anything the committee should hear.</Body>
      <Segmented
        label="About"
        value={category}
        onChange={setCategory}
        options={[
          { value: 'club', label: 'The club' },
          { value: 'app', label: 'This app' },
          { value: 'other', label: 'Other' },
        ]}
      />
      <Field label="Your feedback" value={body} onChangeText={setBody} multiline maxLength={3000} />
      <Toggle label="Send without my name" value={anonymous} onChange={setAnonymous} />
      {anonymous ? <Body muted style={{ fontSize: 13 }}>Your name isn't stored at all, so the committee can't reply to you.</Body> : null}
      {result ? <Notice tone={result.tone}>{result.text}</Notice> : null}
      <Button label="Send" onPress={send} busy={busy} />
    </Card>
  );
}

const styles = StyleSheet.create({
  card: { gap: Spacing.md },
});
