import { useState } from 'react';
import { StyleSheet, View } from 'react-native';

import { Body, Button, Card, Field, Loading, Notice, SectionTitle, Segmented } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { api, type Competition } from '@/lib/api';
import { shortDate } from '@/lib/format';
import { useAsync } from '@/lib/use-async';

type Category = 'batting' | 'bowling' | 'fielding' | 'other';

const FIGURES: Record<Category, { value: string; label: string }[]> = {
  batting: [
    { value: 'batting.runs', label: 'Runs' },
    { value: 'batting.inns', label: 'Inns' },
    { value: 'batting.notOuts', label: 'Not outs' },
    { value: 'batting.balls', label: 'Balls' },
    { value: 'batting.highScore', label: 'High score' },
    { value: 'batting.fours', label: '4s' },
    { value: 'batting.sixes', label: '6s' },
  ],
  bowling: [
    { value: 'bowling.wickets', label: 'Wickets' },
    { value: 'bowling.runs', label: 'Runs' },
    { value: 'bowling.balls', label: 'Balls' },
    { value: 'bowling.maidens', label: 'Maidens' },
    { value: 'bowling.inns', label: 'Inns' },
  ],
  fielding: [
    { value: 'fielding.catches', label: 'Catches' },
    { value: 'fielding.stumpings', label: 'Stumpings' },
    { value: 'fielding.runOuts', label: 'Run outs' },
    { value: 'fielding.dismissals', label: 'Dismissals' },
  ],
  other: [{ value: 'matches', label: 'Matches' }],
};

function message(e: unknown): string {
  return e instanceof Error ? e.message : String(e);
}

/**
 * Stats admins correct one imported figure for this player in one competition. The import is kept;
 * corrections show with "*" and can be withdrawn. Every change is audited on the server.
 */
export function StatCorrections({
  playerId,
  competitions,
  onChange,
}: {
  playerId: string;
  competitions: Competition[];
  onChange: () => void;
}) {
  const history = useAsync(() => api.statCorrections(playerId), [playerId]);
  const [competitionId, setCompetitionId] = useState(competitions[0]?.id ?? '');
  const [category, setCategory] = useState<Category>('batting');
  const [figure, setFigure] = useState(FIGURES.batting[0].value);
  const [value, setValue] = useState('');
  const [reason, setReason] = useState('');
  const [busy, setBusy] = useState(false);
  const [result, setResult] = useState<{ tone: 'success' | 'error'; text: string } | null>(null);

  const pickCategory = (c: Category) => {
    setCategory(c);
    setFigure(FIGURES[c][0].value);
  };

  const save = async () => {
    const n = Number(value.trim());
    if (!/^\d+$/.test(value.trim()) || !Number.isFinite(n)) {
      setResult({ tone: 'error', text: 'Enter a whole number, 0 or more.' });
      return;
    }
    setBusy(true);
    setResult(null);
    try {
      await api.correctStat({ playerId, competitionId, field: figure, value: n, reason: reason.trim() });
      setValue('');
      setReason('');
      setResult({ tone: 'success', text: 'Corrected. The figure now shows with *.' });
      history.reload();
      onChange();
    } catch (e) {
      setResult({ tone: 'error', text: message(e) });
    } finally {
      setBusy(false);
    }
  };

  const withdraw = async (id: string) => {
    setResult(null);
    try {
      await api.withdrawCorrection(id);
      history.reload();
      onChange();
    } catch (e) {
      setResult({ tone: 'error', text: message(e) });
    }
  };

  if (competitions.length === 0) return null;

  return (
    <Card style={styles.card}>
      <SectionTitle>Correct a figure</SectionTitle>
      <Body muted>
        For a mistake the source won't fix, e.g. from the scorebook. The imported figure is kept and comes back if you
        withdraw the correction. Rates are worked out from the counts.
      </Body>
      {competitions.length > 1 ? (
        <Segmented
          label="Competition"
          value={competitionId}
          onChange={setCompetitionId}
          options={competitions.map((c) => ({ value: c.id, label: c.name }))}
        />
      ) : null}
      <Segmented
        label="Category"
        value={category}
        onChange={pickCategory}
        options={[
          { value: 'batting', label: 'Batting' },
          { value: 'bowling', label: 'Bowling' },
          { value: 'fielding', label: 'Fielding' },
          { value: 'other', label: 'Matches' },
        ]}
      />
      <Segmented label="Figure" value={figure} onChange={setFigure} options={FIGURES[category]} />
      <Field label="Correct figure" value={value} onChangeText={setValue} keyboardType="number-pad" />
      <Field label="Reason" hint="Where the right figure comes from" value={reason} onChangeText={setReason} />
      {result ? <Notice tone={result.tone}>{result.text}</Notice> : null}
      <View style={styles.row}>
        <Button label="Save correction" onPress={save} busy={busy} />
      </View>

      {history.status === 'loading' ? <Loading /> : null}
      {history.status === 'error' ? <Notice tone="error">{history.message}</Notice> : null}
      {history.status === 'success' && history.data.length > 0 ? (
        <View style={{ gap: Spacing.sm }}>
          <SectionTitle>Corrections</SectionTitle>
          {history.data.map((h) => (
            <View key={h.id} style={styles.history}>
              <Body style={!h.live ? styles.withdrawn : undefined}>
                {h.competition}: {h.field} = {h.value} ({shortDate(h.createdAt)}){h.live ? '' : ', withdrawn'}
              </Body>
              <Body muted style={styles.small}>
                {h.reason}
              </Body>
              {h.live ? (
                <View style={styles.row}>
                  <Button label="Withdraw" variant="outline" onPress={() => void withdraw(h.id)} />
                </View>
              ) : null}
            </View>
          ))}
        </View>
      ) : null}
    </Card>
  );
}

const styles = StyleSheet.create({
  card: { gap: Spacing.md },
  row: { flexDirection: 'row', flexWrap: 'wrap', gap: Spacing.sm },
  history: { gap: 4 },
  withdrawn: { textDecorationLine: 'line-through' },
  small: { fontSize: 13 },
});
