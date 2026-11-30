import { Redirect, useLocalSearchParams } from 'expo-router';
import { StyleSheet, Text, View } from 'react-native';

import { BackLink } from '@/components/admin';
import { StatCorrections } from '@/components/stat-corrections';
import { Body, Card, Chip, ErrorState, Loading, Screen, SectionTitle, useTheme } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { api, type PlayerStats, type SourceCode } from '@/lib/api';
import { useAuth } from '@/lib/auth';
import { canManageMembers } from '@/lib/members';
import { correctedMark, coverageNote, num, rate, recoveredMark, type Rate } from '@/lib/format';
import { useAsync } from '@/lib/use-async';

const SOURCE_LABEL: Record<SourceCode, string> = { sca: 'SCA', cricheroes: 'CricHeroes' };

/** One player across every competition the club has imported: totals, then each competition. */
export default function PlayerScreen() {
  const auth = useAuth();
  const { id } = useLocalSearchParams<{ id: string }>();
  const profile = useAsync(() => api.player(id), [id]);

  if (auth.status === 'loading') return <Loading />;
  if (auth.status === 'signedOut') return <Redirect href="/sign-in" />;

  return (
    <Screen
      title={profile.status === 'success' ? profile.data.name : 'Player'}
      subtitle={profile.status === 'success' ? 'All competitions the club has imported' : undefined}>
      <BackLink href="/stats" label="Stats" />
      {profile.status === 'loading' ? <Loading label="Loading the player…" /> : null}
      {profile.status === 'error' ? <ErrorState message={profile.message} onRetry={profile.reload} /> : null}
      {profile.status === 'success' ? (
        <>
          <Figures stats={profile.data.overall} />

          {profile.data.competitions.length > 1 ? (
            <>
              <SectionTitle>Runs and wickets by competition</SectionTitle>
              <Card style={{ gap: Spacing.md }}>
                <Bars
                  label="Runs"
                  rows={profile.data.competitions.map((c) => [c.competition.name, c.stats.batting?.runs ?? null])}
                />
                <Bars
                  label="Wickets"
                  rows={profile.data.competitions.map((c) => [c.competition.name, c.stats.bowling?.wickets ?? null])}
                />
              </Card>
            </>
          ) : null}

          {profile.data.competitions.map((c) => (
            <View key={c.competition.id} style={{ gap: Spacing.sm }}>
              <SectionTitle>
                {c.competition.name}
                {c.competition.season ? ` (${c.competition.season})` : ''}
              </SectionTitle>
              <Figures stats={c.stats} />
            </View>
          ))}

          {canManageMembers(auth.member.role) ? (
            <StatCorrections
              playerId={profile.data.playerId}
              competitions={profile.data.competitions.map((c) => c.competition)}
              onChange={profile.reload}
            />
          ) : null}

          <Body muted style={styles.footnote}>
            "—" means the source didn't publish that figure; we never estimate it. "†" marks a rate as the source
            published it; "‡" a count worked out exactly from a published rate, or a rate calculated from one; "*" a
            figure the club's stats admin corrected (the imported figure is kept).
          </Body>
        </>
      ) : null}
    </Screen>
  );
}

function Figures({ stats }: { stats: PlayerStats }) {
  const rec = (...fields: string[]) => fields.some((f) => stats.recovered?.includes(f));
  const c = (text: string, field: string) => correctedMark(text, stats.corrected?.includes(field) ?? false);
  const derived = (r: Rate | undefined, ...inputs: string[]) => recoveredMark(rate(r), !r?.reported && rec(...inputs));
  const label = (s: string) => SOURCE_LABEL[s as SourceCode] ?? s;
  const b = stats.batting;
  const w = stats.bowling;
  const f = stats.fielding;
  return (
    <Card style={{ gap: Spacing.md }}>
      <View style={styles.chips}>
        {stats.sources.map((s) => (
          <Chip key={s} label={SOURCE_LABEL[s]} tone={s === 'sca' ? 'navy' : 'gold'} />
        ))}
        {stats.matches !== null ? <Body muted style={styles.small}>{stats.matches} matches</Body> : null}
      </View>
      {b ? (
        <Group
          title="Batting"
          note={coverageNote(stats.sources, stats.coverage?.batting, label)}
          cells={[
            ['Runs', c(num(b.runs), 'batting.runs')],
            ['Inns', c(num(b.inns), 'batting.inns')],
            ['NO', recoveredMark(c(num(b.notOuts), 'batting.notOuts'), rec('batting.notOuts'))],
            ['HS', c(num(b.highScore), 'batting.highScore')],
            ['Avg', derived(b.average, 'batting.notOuts')],
            ['SR', derived(b.strikeRate, 'batting.balls')],
            ['Balls', recoveredMark(c(num(b.balls), 'batting.balls'), rec('batting.balls'))],
            ['4s / 6s', `${c(num(b.fours), 'batting.fours')} / ${c(num(b.sixes), 'batting.sixes')}`],
          ]}
        />
      ) : null}
      {w ? (
        <Group
          title="Bowling"
          note={coverageNote(stats.sources, stats.coverage?.bowling, label)}
          cells={[
            ['Wkts', c(num(w.wickets), 'bowling.wickets')],
            ['Overs', w.overs ?? '—'],
            ['Runs', recoveredMark(c(num(w.runs), 'bowling.runs'), rec('bowling.runs'))],
            ['Mdns', c(num(w.maidens), 'bowling.maidens')],
            ['Econ', derived(w.economy, 'bowling.runs', 'bowling.balls')],
            ['Avg', derived(w.average, 'bowling.runs')],
            ['SR', derived(w.strikeRate, 'bowling.balls')],
            ['Inns', c(num(w.inns), 'bowling.inns')],
          ]}
        />
      ) : null}
      {f ? (
        <Group
          title="Fielding"
          note={coverageNote(stats.sources, stats.coverage?.fielding, label)}
          cells={[
            ['Dis', c(num(f.dismissals), 'fielding.dismissals')],
            ['Ct', c(num(f.catches), 'fielding.catches')],
            ['St', c(num(f.stumpings), 'fielding.stumpings')],
            ['RO', c(num(f.runOuts), 'fielding.runOuts')],
          ]}
        />
      ) : null}
      {!b && !w && !f ? <Body muted>No figures published for this player.</Body> : null}
    </Card>
  );
}

function Group({ title, cells, note }: { title: string; cells: [string, string][]; note: string | null }) {
  const t = useTheme();
  return (
    <View style={{ gap: 6 }} accessible accessibilityLabel={`${title}: ${cells.map(([k, v]) => `${k} ${v}`).join(', ')}`}>
      <Text style={[styles.groupTitle, { color: t.textSecondary }]}>{title}</Text>
      <View style={styles.grid}>
        {cells.map(([k, v]) => (
          <View key={k} style={styles.cell}>
            <Text style={[styles.value, { color: t.text }]}>{v}</Text>
            <Text style={[styles.label, { color: t.textSecondary }]}>{k}</Text>
          </View>
        ))}
      </View>
      {note ? <Body muted style={styles.small}>{note}</Body> : null}
    </View>
  );
}

/** A simple horizontal bar per competition. Unknown values show "—" with no bar. */
function Bars({ label, rows }: { label: string; rows: [string, number | null][] }) {
  const t = useTheme();
  const max = Math.max(1, ...rows.map(([, v]) => v ?? 0));
  return (
    <View style={{ gap: 6 }}>
      <Text style={[styles.groupTitle, { color: t.textSecondary }]}>{label}</Text>
      {rows.map(([name, v]) => (
        <View key={name} style={styles.barRow} accessible accessibilityLabel={`${name}: ${num(v)} ${label.toLowerCase()}`}>
          <Text style={[styles.barName, { color: t.text }]} numberOfLines={1}>
            {name}
          </Text>
          <View style={styles.barTrack}>
            {v !== null ? (
              <View style={{ width: `${(v / max) * 100}%` as `${number}%`, height: 10, borderRadius: 5, backgroundColor: t.primary }} />
            ) : null}
          </View>
          <Text style={[styles.barValue, { color: t.text }]}>{num(v)}</Text>
        </View>
      ))}
    </View>
  );
}

const styles = StyleSheet.create({
  footnote: { fontSize: 13, lineHeight: 18 },
  small: { fontSize: 13 },
  chips: { flexDirection: 'row', flexWrap: 'wrap', alignItems: 'center', gap: Spacing.sm },
  groupTitle: { fontSize: 12, fontWeight: '700', textTransform: 'uppercase', letterSpacing: 0.5 },
  grid: { flexDirection: 'row', flexWrap: 'wrap', rowGap: Spacing.sm },
  cell: { width: '25%' },
  value: { fontSize: 17, fontWeight: '600', fontVariant: ['tabular-nums'] },
  label: { fontSize: 11, fontWeight: '700', textTransform: 'uppercase', letterSpacing: 0.5 },
  barRow: { flexDirection: 'row', alignItems: 'center', gap: Spacing.sm },
  barName: { width: 120, fontSize: 13 },
  barTrack: { flex: 1 },
  barValue: { width: 36, textAlign: 'right', fontSize: 13, fontVariant: ['tabular-nums'] },
});
