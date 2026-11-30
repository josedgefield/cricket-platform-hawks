import { Redirect, useLocalSearchParams } from 'expo-router';
import { useEffect, useState } from 'react';
import { Linking, Pressable, StyleSheet, Text, View } from 'react-native';

import { BackLink } from '@/components/admin';
import { FixtureForm } from '@/components/fixture-form';
import { ANSWER_LABEL, OUTCOME_LABEL, ROLE_LABEL } from '@/components/fixtures';
import { Body, Button, Card, Chip, ErrorState, Field, Loading, Notice, Screen, SectionTitle, Segmented, useTheme } from '@/components/ui';
import { MinTouch, Radius, Spacing } from '@/constants/theme';
import { api, type AvailabilityStatus, type FixtureDetail, type Outcome, type SelectionRole } from '@/lib/api';
import { useAuth } from '@/lib/auth';
import { dayDate } from '@/lib/format';
import { canManageMembers } from '@/lib/members';
import { useAsync } from '@/lib/use-async';

function message(e: unknown): string {
  return e instanceof Error ? e.message : String(e);
}

export default function FixtureScreen() {
  const auth = useAuth();
  const { id } = useLocalSearchParams<{ id: string }>();
  const loaded = useAsync(() => api.fixture(id), [id]);
  const [data, setData] = useState<FixtureDetail | null>(null);
  const fetched = loaded.status === 'success' ? loaded.data : null;
  useEffect(() => {
    if (fetched) setData(fetched);
  }, [fetched]);

  if (auth.status === 'loading') return <Loading />;
  if (auth.status === 'signedOut') return <Redirect href="/sign-in" />;
  const isAdmin = canManageMembers(auth.member.role);

  return (
    <Screen title={data ? `vs ${data.fixture.opponent}` : 'Match'}>
      <BackLink href="/matches" label="Matches" />
      {loaded.status === 'loading' && !data ? <Loading label="Loading the match…" /> : null}
      {loaded.status === 'error' ? <ErrorState message={loaded.message} onRetry={loaded.reload} /> : null}
      {data ? (
        <>
          <Summary detail={data} />
          {data.fixture.open ? <MyAnswer detail={data} onChange={setData} /> : null}
          <Team detail={data} isAdmin={isAdmin} />
          <Squad detail={data} />
          {isAdmin ? <AdminTools detail={data} onChange={setData} /> : null}
        </>
      ) : null}
    </Screen>
  );
}

function Summary({ detail: { fixture: f } }: { detail: FixtureDetail }) {
  const t = useTheme();
  return (
    <Card accent style={styles.card}>
      <View style={styles.row}>
        <Chip label={f.competition} tone="navy" />
        {f.homeAway ? <Chip label={f.homeAway === 'home' ? 'Home' : f.homeAway === 'away' ? 'Away' : 'Neutral'} tone="muted" /> : null}
        {f.status === 'cancelled' ? <Chip label="Cancelled" tone="muted" /> : null}
      </View>
      <Text style={[styles.when, { color: t.text }]}>
        {dayDate(f.date)} · {f.time}
      </Text>
      {f.venue ? <Body>{f.venue}</Body> : null}
      {f.venueNotes ? <Body muted>{f.venueNotes}</Body> : null}
      {f.mapUrl ? (
        <Pressable accessibilityRole="link" onPress={() => void Linking.openURL(f.mapUrl as string)}>
          <Text style={{ color: t.link, fontWeight: '700' }}>Open map →</Text>
        </Pressable>
      ) : null}
      {f.status === 'cancelled' && f.cancelReason ? <Notice tone="warning">Cancelled: {f.cancelReason}</Notice> : null}
      {f.status === 'completed' && f.outcome ? (
        <View style={{ gap: 4 }}>
          <Text style={[styles.result, { color: t.text }]}>{OUTCOME_LABEL[f.outcome]}</Text>
          {f.hawksScore ? <Body>Hawks {f.hawksScore}</Body> : null}
          {f.opponentScore ? <Body>{f.opponent} {f.opponentScore}</Body> : null}
          {f.resultNote ? <Body muted>{f.resultNote}</Body> : null}
        </View>
      ) : null}
    </Card>
  );
}

function MyAnswer({ detail, onChange }: { detail: FixtureDetail; onChange: (d: FixtureDetail) => void }) {
  const t = useTheme();
  const mine = detail.fixture.myAvailability;
  const [note, setNote] = useState(mine?.note ?? '');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState<AvailabilityStatus | null>(null);

  const answer = async (status: AvailabilityStatus) => {
    setBusy(status);
    setError(null);
    try {
      onChange(await api.answer(detail.fixture.id, status, note.trim() || undefined));
    } catch (e) {
      setError(message(e));
    } finally {
      setBusy(null);
    }
  };

  return (
    <Card style={styles.card}>
      <SectionTitle>Can you play?</SectionTitle>
      <View style={styles.answers}>
        {(['yes', 'maybe', 'no'] as const).map((s) => {
          const selected = mine?.status === s;
          return (
            <Pressable
              key={s}
              accessibilityRole="button"
              accessibilityState={{ selected, busy: busy === s }}
              disabled={busy !== null}
              onPress={() => answer(s)}
              style={({ pressed }) => [
                styles.answer,
                { borderColor: selected ? t.primary : t.border, backgroundColor: selected ? t.primary : t.card },
                pressed && { opacity: 0.7 },
              ]}>
              <Text style={[styles.answerText, { color: selected ? t.onPrimary : t.text }]}>{ANSWER_LABEL[s]}</Text>
            </Pressable>
          );
        })}
      </View>
      <Field
        label="Note (optional)"
        value={note}
        onChangeText={setNote}
        maxLength={200}
        hint="e.g. can only bat, arriving late. Only admins see it. Tap your answer again to save a changed note."
      />
      {error ? <Notice tone="error">{error}</Notice> : null}
    </Card>
  );
}

function Team({ detail, isAdmin }: { detail: FixtureDetail; isAdmin: boolean }) {
  const f = detail.fixture;
  if (detail.selection.length === 0) {
    return f.status === 'scheduled' ? (
      <Body muted>{f.selectionPublished ? 'No team picked.' : 'The team hasn’t been announced yet.'}</Body>
    ) : null;
  }
  return (
    <Card style={styles.card}>
      <SectionTitle>{f.selectionPublished ? 'The team' : 'Draft team (only admins see this)'}</SectionTitle>
      {f.mySelection ? <Notice tone="success">You're in: {ROLE_LABEL[f.mySelection]}.</Notice> : null}
      {detail.selection.map((p) => (
        <View key={p.memberId} style={styles.line}>
          <Body>{p.name}</Body>
          {p.role !== 'player' ? <Chip label={ROLE_LABEL[p.role]} tone={p.role === 'twelfth' ? 'muted' : 'gold'} /> : null}
        </View>
      ))}
      {isAdmin && !f.selectionPublished ? <Body muted style={styles.small}>Announce it below when it's final.</Body> : null}
    </Card>
  );
}

function Squad({ detail }: { detail: FixtureDetail }) {
  const c = detail.fixture.counts;
  return (
    <Card style={styles.card}>
      <SectionTitle>Availability</SectionTitle>
      <Body muted>
        {c.yes} available · {c.maybe} maybe · {c.no} unavailable · {c.noAnswer} not replied
      </Body>
      {detail.squad.map((m) => (
        <View key={m.memberId} style={styles.line}>
          <View style={{ flex: 1 }}>
            <Body>{m.name}</Body>
            {m.note ? <Body muted style={styles.small}>{m.note}</Body> : null}
          </View>
          <Chip label={m.status ? ANSWER_LABEL[m.status] : 'No reply'} tone={m.status === 'yes' ? 'navy' : 'muted'} />
        </View>
      ))}
    </Card>
  );
}

function AdminTools({ detail, onChange }: { detail: FixtureDetail; onChange: (d: FixtureDetail) => void }) {
  const f = detail.fixture;
  const [panel, setPanel] = useState<'none' | 'edit' | 'team' | 'result' | 'cancel'>('none');
  if (f.status === 'cancelled') return null;

  return (
    <View style={styles.list}>
      <SectionTitle>Admin</SectionTitle>
      <View style={styles.actions}>
        {f.status === 'scheduled' ? <Button label="Pick team" variant={panel === 'team' ? 'navy' : 'outline'} onPress={() => setPanel('team')} /> : null}
        <Button label={f.status === 'completed' ? 'Correct result' : 'Record result'} variant={panel === 'result' ? 'navy' : 'outline'} onPress={() => setPanel('result')} />
        <Button label="Edit details" variant={panel === 'edit' ? 'navy' : 'outline'} onPress={() => setPanel('edit')} />
        {f.status === 'scheduled' ? <Button label="Cancel match" variant={panel === 'cancel' ? 'navy' : 'outline'} onPress={() => setPanel('cancel')} /> : null}
      </View>
      {panel === 'edit' ? (
        <FixtureForm
          initial={f}
          submitLabel="Save changes"
          onSubmit={async (input) => {
            onChange(await api.editFixture(f.id, input));
            setPanel('none');
          }}
        />
      ) : null}
      {panel === 'team' ? <TeamPicker detail={detail} onChange={onChange} /> : null}
      {panel === 'result' ? <ResultForm detail={detail} onDone={(d) => { onChange(d); setPanel('none'); }} /> : null}
      {panel === 'cancel' ? <CancelForm detail={detail} onDone={(d) => { onChange(d); setPanel('none'); }} /> : null}
    </View>
  );
}

const ROLE_CYCLE: (SelectionRole | null)[] = [null, 'player', 'captain', 'wicketkeeper', 'twelfth'];

/** Tap a member to cycle: not picked → player → captain → wicketkeeper → 12th → not picked. */
function TeamPicker({ detail, onChange }: { detail: FixtureDetail; onChange: (d: FixtureDetail) => void }) {
  const t = useTheme();
  const [picks, setPicks] = useState<Record<string, SelectionRole>>(
    Object.fromEntries(detail.selection.map((s) => [s.memberId, s.role])),
  );
  const [error, setError] = useState<string | null>(null);
  const [saved, setSaved] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);
  const count = Object.values(picks).filter((r) => r !== 'twelfth').length;

  const cycle = (memberId: string) => {
    const now = picks[memberId] ?? null;
    const next = ROLE_CYCLE[(ROLE_CYCLE.indexOf(now) + 1) % ROLE_CYCLE.length];
    const copy = { ...picks };
    if (next) copy[memberId] = next;
    else delete copy[memberId];
    setPicks(copy);
    setSaved(null);
  };

  const save = async (publish: boolean) => {
    setBusy(true);
    setError(null);
    try {
      const players = Object.entries(picks).map(([memberId, role]) => ({ memberId, role }));
      onChange(await api.selectTeam(detail.fixture.id, players, publish));
      setSaved(publish ? 'Team announced. Members can see it now.' : 'Draft saved. Only admins can see it.');
    } catch (e) {
      setError(message(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Card style={styles.card}>
      <Body muted>
        Tap a name to pick them; tap again for captain, wicketkeeper, 12th player, then to remove. Available players are
        listed first. {count} picked.
      </Body>
      {detail.squad.map((m) => {
        const role = picks[m.memberId];
        return (
          <Pressable
            key={m.memberId}
            accessibilityRole="button"
            accessibilityState={{ selected: !!role }}
            accessibilityLabel={`${m.name}, ${m.status ? ANSWER_LABEL[m.status] : 'no reply'}, ${role ? ROLE_LABEL[role] : 'not picked'}`}
            onPress={() => cycle(m.memberId)}
            style={({ pressed }) => [styles.pick, { borderColor: role ? t.primary : t.border }, pressed && { opacity: 0.7 }]}>
            <View style={{ flex: 1 }}>
              <Body>{m.name}</Body>
              <Body muted style={styles.small}>
                {m.status ? ANSWER_LABEL[m.status] : 'No reply'}
                {m.note ? ` · ${m.note}` : ''}
              </Body>
            </View>
            {role ? <Chip label={ROLE_LABEL[role]} tone="gold" /> : null}
          </Pressable>
        );
      })}
      {error ? <Notice tone="error">{error}</Notice> : null}
      {saved ? <Notice tone="success">{saved}</Notice> : null}
      <View style={styles.actions}>
        <Button label="Announce team" onPress={() => save(true)} busy={busy} />
        <Button label="Save draft" variant="outline" onPress={() => save(false)} busy={busy} />
      </View>
    </Card>
  );
}

function ResultForm({ detail, onDone }: { detail: FixtureDetail; onDone: (d: FixtureDetail) => void }) {
  const f = detail.fixture;
  const [outcome, setOutcome] = useState<Outcome>(f.outcome ?? 'won');
  const [hawks, setHawks] = useState(f.hawksScore ?? '');
  const [them, setThem] = useState(f.opponentScore ?? '');
  const [note, setNote] = useState(f.resultNote ?? '');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const save = async () => {
    setBusy(true);
    setError(null);
    try {
      onDone(await api.recordResult(f.id, {
        outcome,
        hawksScore: hawks.trim() || undefined,
        opponentScore: them.trim() || undefined,
        note: note.trim() || undefined,
      }));
    } catch (e) {
      setError(message(e));
      setBusy(false);
    }
  };

  return (
    <Card style={styles.card}>
      <Segmented
        label="Result"
        value={outcome}
        onChange={setOutcome}
        options={[
          { value: 'won', label: 'Won' },
          { value: 'lost', label: 'Lost' },
          { value: 'tied', label: 'Tied' },
          { value: 'no_result', label: 'No result' },
        ]}
      />
      <Field label="Hawks score (optional)" value={hawks} onChangeText={setHawks} placeholder="e.g. 182/6 (20)" maxLength={40} />
      <Field label={`${f.opponent} score (optional)`} value={them} onChangeText={setThem} maxLength={40} />
      <Field label="Note (optional)" value={note} onChangeText={setNote} placeholder="e.g. Player of the match" maxLength={300} />
      {error ? <Notice tone="error">{error}</Notice> : null}
      <Button label="Save result" onPress={save} busy={busy} />
    </Card>
  );
}

function CancelForm({ detail, onDone }: { detail: FixtureDetail; onDone: (d: FixtureDetail) => void }) {
  const [reason, setReason] = useState('');
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const cancel = async () => {
    if (!reason.trim()) return setError('Say why, e.g. "Rain" or "Ground closed".');
    setBusy(true);
    setError(null);
    try {
      onDone(await api.cancelFixture(detail.fixture.id, reason.trim()));
    } catch (e) {
      setError(message(e));
      setBusy(false);
    }
  };

  return (
    <Card style={styles.card}>
      <Body>Cancelling closes availability. Members see the reason. This can't be undone; add the match again if it's rescheduled.</Body>
      <Field label="Reason" value={reason} onChangeText={setReason} maxLength={200} />
      {error ? <Notice tone="error">{error}</Notice> : null}
      <Button label="Cancel this match" variant="danger" onPress={cancel} busy={busy} />
    </Card>
  );
}

const styles = StyleSheet.create({
  card: { gap: Spacing.md },
  list: { gap: Spacing.sm },
  row: { flexDirection: 'row', gap: Spacing.sm, flexWrap: 'wrap' },
  when: { fontSize: 20, fontWeight: '800' },
  result: { fontSize: 22, fontWeight: '800' },
  small: { fontSize: 13 },
  answers: { flexDirection: 'row', gap: Spacing.sm },
  answer: { flex: 1, minHeight: MinTouch, borderWidth: 1, borderRadius: Radius.md, alignItems: 'center', justifyContent: 'center' },
  answerText: { fontSize: 15, fontWeight: '700' },
  line: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', gap: Spacing.sm },
  pick: { flexDirection: 'row', alignItems: 'center', gap: Spacing.sm, borderWidth: 1, borderRadius: Radius.md, padding: 10, minHeight: MinTouch },
  actions: { flexDirection: 'row', gap: Spacing.sm, flexWrap: 'wrap' },
});
