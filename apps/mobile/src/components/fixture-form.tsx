import { useState } from 'react';
import { StyleSheet } from 'react-native';

import { Button, Card, Field, Notice, SectionTitle, Segmented } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import type { Fixture, FixtureInput } from '@/lib/api';
import { isIsoDate, isTime } from '@/lib/format';

type Where = 'home' | 'away' | 'neutral';

/** Create or edit a fixture. Date and time are in the club's time zone (Singapore). */
export function FixtureForm({
  initial,
  submitLabel,
  onSubmit,
}: {
  initial?: Fixture;
  submitLabel: string;
  onSubmit: (input: FixtureInput) => Promise<void>;
}) {
  const [competition, setCompetition] = useState(initial?.competition ?? '');
  const [opponent, setOpponent] = useState(initial?.opponent ?? '');
  const [date, setDate] = useState(initial?.date ?? '');
  const [time, setTime] = useState(initial?.time ?? '');
  const [where, setWhere] = useState<Where>(initial?.homeAway ?? 'home');
  const [venue, setVenue] = useState(initial?.venue ?? '');
  const [notes, setNotes] = useState(initial?.venueNotes ?? '');
  const [mapUrl, setMapUrl] = useState(initial?.mapUrl ?? '');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const submit = async () => {
    if (!competition.trim() || !opponent.trim()) return setError('Enter the competition and the opponent.');
    if (!isIsoDate(date)) return setError('Write the date as YYYY-MM-DD, e.g. 2026-12-05.');
    if (!isTime(time)) return setError('Write the start time as HH:MM (24-hour), e.g. 09:30.');
    if (mapUrl.trim() && !mapUrl.trim().startsWith('https://')) return setError('The map link must start with https://');
    setBusy(true);
    setError(null);
    try {
      await onSubmit({
        competition: competition.trim(),
        opponent: opponent.trim(),
        date: date.trim(),
        time: time.trim(),
        homeAway: where,
        venue: venue.trim() || undefined,
        venueNotes: notes.trim() || undefined,
        mapUrl: mapUrl.trim() || undefined,
      });
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Card style={styles.card}>
      <SectionTitle>Match details</SectionTitle>
      <Field label="Competition" value={competition} onChangeText={setCompetition} placeholder="e.g. SCA Division 3" maxLength={80} />
      <Field label="Opponent" value={opponent} onChangeText={setOpponent} maxLength={80} />
      <Field label="Date" value={date} onChangeText={setDate} placeholder="YYYY-MM-DD" autoCapitalize="none" />
      <Field label="Start time (Singapore)" value={time} onChangeText={setTime} placeholder="HH:MM" autoCapitalize="none" />
      <Segmented
        label="Home or away"
        value={where}
        onChange={setWhere}
        options={[
          { value: 'home', label: 'Home' },
          { value: 'away', label: 'Away' },
          { value: 'neutral', label: 'Neutral' },
        ]}
      />
      <Field label="Venue (optional)" value={venue} onChangeText={setVenue} maxLength={120} />
      <Field
        label="Travel notes (optional)"
        value={notes}
        onChangeText={setNotes}
        multiline
        maxLength={500}
        hint="Parking, transport, when to report."
      />
      <Field label="Map link (optional)" value={mapUrl} onChangeText={setMapUrl} autoCapitalize="none" placeholder="https://maps.google.com/..." />
      {error ? <Notice tone="error">{error}</Notice> : null}
      <Button label={submitLabel} onPress={submit} busy={busy} />
    </Card>
  );
}

const styles = StyleSheet.create({
  card: { gap: Spacing.md },
});
