import { useState } from 'react';
import { StyleSheet, Text, View } from 'react-native';

import { AdminOnly, BackLink } from '@/components/admin';
import { Body, Button, Card, Chip, ErrorState, Field, Loading, Notice, Screen, SectionTitle, Segmented, useTheme } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { api, type ImportPreview, type ImportResult, type SourceCode, type StatsKind } from '@/lib/api';
import { useAsync } from '@/lib/use-async';

const SOURCE_LABEL: Record<SourceCode, string> = { sca: 'SCA', cricheroes: 'CricHeroes (BPL)' };

function message(e: unknown): string {
  return e instanceof Error ? e.message : String(e);
}

export default function StatsAdminScreen() {
  return (
    <AdminOnly>
      <Screen title="Import stats" subtitle="Update player stats from SCA or CricHeroes tables.">
        <BackLink href="/stats" label="Stats" />
        <Importer />
        <PlayerLink />
      </Screen>
    </AdminOnly>
  );
}

function Importer() {
  const competitions = useAsync(() => api.competitions(), []);
  const [competitionId, setCompetitionId] = useState<string | null>(null);
  const [kind, setKind] = useState<StatsKind>('batting');
  const [group, setGroup] = useState('');
  const [content, setContent] = useState('');
  const [preview, setPreview] = useState<ImportPreview | null>(null);
  const [result, setResult] = useState<ImportResult | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const changed = () => {
    setPreview(null);
    setResult(null);
    setError(null);
  };

  const check = async () => {
    if (!competitionId) return setError('Choose the competition first.');
    if (!content.trim()) return setError('Paste the table first.');
    setBusy(true);
    changed();
    try {
      setPreview(await api.previewImport(competitionId, kind, content));
    } catch (e) {
      setError(message(e));
    } finally {
      setBusy(false);
    }
  };

  const save = async () => {
    if (!competitionId) return;
    if (kind === 'standings' && !group.trim()) return setError('Name the group, e.g. "Supreme (league matches)".');
    setBusy(true);
    setError(null);
    try {
      setResult(await api.importTable(competitionId, kind, content, { group: group.trim() || undefined, origin: 'pasted in the app' }));
      setPreview(null);
      setContent('');
    } catch (e) {
      setError(message(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <View style={styles.list}>
      <SectionTitle>1. Competition</SectionTitle>
      {competitions.status === 'loading' ? <Loading /> : null}
      {competitions.status === 'error' ? <ErrorState message={competitions.message} onRetry={competitions.reload} /> : null}
      {competitions.status === 'success' ? (
        <View style={styles.chips}>
          {competitions.data.map((c) => (
            <Button
              key={c.id}
              label={`${c.name} (${SOURCE_LABEL[c.source]})`}
              variant={competitionId === c.id ? 'navy' : 'outline'}
              onPress={() => {
                setCompetitionId(c.id);
                changed();
              }}
            />
          ))}
        </View>
      ) : null}
      <NewCompetition
        onCreated={(id) => {
          competitions.reload();
          setCompetitionId(id);
          changed();
        }}
      />

      <SectionTitle>2. Table</SectionTitle>
      <Segmented
        label="Table"
        value={kind}
        onChange={(k) => {
          setKind(k);
          changed();
        }}
        options={[
          { value: 'batting', label: 'Batting' },
          { value: 'bowling', label: 'Bowling' },
          { value: 'fielding', label: 'Fielding' },
          { value: 'standings', label: 'Points' },
        ]}
      />
      {kind === 'standings' ? (
        <Field label="Group" value={group} onChangeText={setGroup} placeholder="e.g. Supreme (league matches)" maxLength={80} />
      ) : null}
      <Field
        label="Paste the table"
        value={content}
        onChangeText={(v) => {
          setContent(v);
          changed();
        }}
        multiline
        numberOfLines={8}
        autoCapitalize="none"
        autoCorrect={false}
        hint="Open the CSV file (or select the table on the SCA website), copy everything including the header row, and paste it here."
      />
      {error ? <Notice tone="error">{error}</Notice> : null}
      <Button label="Check" onPress={check} busy={busy} />

      {preview ? <PreviewCard preview={preview} onImport={save} busy={busy} /> : null}
      {result ? (
        <Notice tone="success">
          {result.status === 'UNCHANGED'
            ? 'Nothing changed: this exact table was imported before.'
            : `Imported ${result.rowsApplied} rows.${result.playersCreated ? ` ${result.playersCreated} new ${result.playersCreated === 1 ? 'player' : 'players'}: ${result.newPlayers.join(', ')}.` : ''}`}
          {result.warnings.length ? ` ${result.warnings.length} warnings.` : ''}
        </Notice>
      ) : null}
    </View>
  );
}

function PreviewCard({ preview, onImport, busy }: { preview: ImportPreview; onImport: () => void; busy: boolean }) {
  const t = useTheme();
  const blocked = preview.errors.length > 0;
  return (
    <Card style={styles.card}>
      <SectionTitle>3. Check and import</SectionTitle>
      {preview.unchanged ? <Notice tone="info">This exact table was imported before. Importing it again changes nothing.</Notice> : null}
      {blocked ? (
        <Notice tone="error">
          Can't import yet:{'\n'}
          {preview.errors.join('\n')}
        </Notice>
      ) : (
        <Body>{preview.rowCount} rows read.</Body>
      )}
      {preview.newPlayers.length ? (
        <Notice tone="warning">
          {preview.newPlayers.length} new {preview.newPlayers.length === 1 ? 'name' : 'names'}: {preview.newPlayers.join(', ')}. If any is
          someone who already has stats under another name (e.g. “Puttur Shreyas” on CricHeroes and “Shreyas Puttur” on SCA), link them
          below first, so their figures add up.
        </Notice>
      ) : null}
      {preview.warnings.length ? (
        <Notice tone="warning">
          {preview.warnings.length} {preview.warnings.length === 1 ? 'warning' : 'warnings'}:{'\n'}
          {preview.warnings.slice(0, 8).join('\n')}
          {preview.warnings.length > 8 ? `\n…and ${preview.warnings.length - 8} more` : ''}
        </Notice>
      ) : null}
      {preview.rows.slice(0, 12).map((r) => (
        <View key={r.name} style={[styles.row, { borderBottomColor: t.border }]}>
          <View style={styles.rowHead}>
            <Text style={[styles.name, { color: t.text }]}>{r.name}</Text>
            {!r.known ? <Chip label="New" tone="gold" /> : null}
          </View>
          <Body muted style={styles.small}>
            {Object.entries(r.figures)
              .filter(([, v]) => v !== null && v !== undefined)
              .map(([k, v]) => `${k.replace(/^(bat|bowl|field|reported)_/, '').replace(/_/g, ' ')} ${v}`)
              .join(' · ')}
          </Body>
        </View>
      ))}
      {preview.rows.length > 12 ? <Body muted>…and {preview.rows.length - 12} more.</Body> : null}
      {!blocked ? <Button label="Import" onPress={onImport} busy={busy} /> : null}
    </Card>
  );
}

function NewCompetition({ onCreated }: { onCreated: (id: string) => void }) {
  const [open, setOpen] = useState(false);
  const [source, setSource] = useState<SourceCode>('sca');
  const [name, setName] = useState('');
  const [season, setSeason] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  if (!open) return <Button label="Add a competition" variant="outline" onPress={() => setOpen(true)} />;

  const create = async () => {
    if (!name.trim()) return setError('Name the competition, e.g. "SCA Club League 2026 - Division 3".');
    setBusy(true);
    setError(null);
    try {
      const created = await api.createCompetition({ source, name: name.trim(), season: season.trim() || undefined });
      setOpen(false);
      setName('');
      setSeason('');
      onCreated(created.id);
    } catch (e) {
      setError(message(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Card style={styles.card}>
      <Segmented
        label="Source"
        value={source}
        onChange={setSource}
        options={[
          { value: 'sca', label: 'SCA' },
          { value: 'cricheroes', label: 'CricHeroes (BPL)' },
        ]}
      />
      <Field label="Name" value={name} onChangeText={setName} placeholder="e.g. SCA Club League 2026 - Division 3" maxLength={120} />
      <Field label="Season (optional)" value={season} onChangeText={setSeason} placeholder="2026" maxLength={40} />
      {error ? <Notice tone="error">{error}</Notice> : null}
      <View style={styles.chips}>
        <Button label="Add" onPress={create} busy={busy} />
        <Button label="Cancel" variant="outline" onPress={() => setOpen(false)} />
      </View>
    </Card>
  );
}

/** Says that a name as one source prints it is the same person as a player, so figures add up. */
function PlayerLink() {
  const [player, setPlayer] = useState('');
  const [source, setSource] = useState<SourceCode>('cricheroes');
  const [sourceName, setSourceName] = useState('');
  const [result, setResult] = useState<{ tone: 'success' | 'error'; text: string } | null>(null);
  const [busy, setBusy] = useState(false);

  const link = async () => {
    if (!player.trim() || !sourceName.trim()) return setResult({ tone: 'error', text: 'Enter both names.' });
    setBusy(true);
    setResult(null);
    try {
      const r = await api.linkPlayer(player.trim(), source, sourceName.trim());
      setResult({
        tone: 'success',
        text: r.outcome === 'UNCHANGED' ? 'They were already linked.' : `Linked. ${r.rowsMoved} stats ${r.rowsMoved === 1 ? 'row' : 'rows'} moved to ${r.player}.`,
      });
      setSourceName('');
    } catch (e) {
      setResult({ tone: 'error', text: message(e) });
    } finally {
      setBusy(false);
    }
  };

  return (
    <Card style={styles.card}>
      <SectionTitle>Link a player's names</SectionTitle>
      <Body muted>
        When one person appears under different names (e.g. “Puttur Shreyas” on CricHeroes and “Shreyas Puttur” on SCA), link them so
        the Stats tab adds their figures together.
      </Body>
      <Field label="Player (name as shown in the app)" value={player} onChangeText={setPlayer} placeholder="Shreyas Puttur" maxLength={120} />
      <Segmented
        label="Source of the other name"
        value={source}
        onChange={setSource}
        options={[
          { value: 'cricheroes', label: 'CricHeroes (BPL)' },
          { value: 'sca', label: 'SCA' },
        ]}
      />
      <Field label="Name as that source prints it" value={sourceName} onChangeText={setSourceName} placeholder="Puttur Shreyas" maxLength={120} />
      {result ? <Notice tone={result.tone}>{result.text}</Notice> : null}
      <Button label="Link" onPress={link} busy={busy} />
    </Card>
  );
}

const styles = StyleSheet.create({
  list: { gap: Spacing.md },
  card: { gap: Spacing.md },
  chips: { flexDirection: 'row', flexWrap: 'wrap', gap: Spacing.sm },
  row: { paddingVertical: 8, borderBottomWidth: StyleSheet.hairlineWidth, gap: 2 },
  rowHead: { flexDirection: 'row', alignItems: 'center', gap: Spacing.sm },
  name: { fontSize: 15, fontWeight: '700' },
  small: { fontSize: 13 },
});
