import { useEffect, useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import { AdminOnly, BackLink } from '@/components/admin';
import {
  Body,
  Button,
  Card,
  Chip,
  EmptyState,
  ErrorState,
  Field,
  Loading,
  Notice,
  Screen,
  SectionTitle,
  Segmented,
  useTheme,
} from '@/components/ui';
import { Spacing } from '@/constants/theme';
import { api, type MembershipStatus, type MembershipType, type Roster, type Season } from '@/lib/api';
import { isIsoDate, shortDate } from '@/lib/format';
import { useAsync } from '@/lib/use-async';

const TYPES: { value: MembershipType; label: string }[] = [
  { value: 'full', label: 'Full' },
  { value: 'student', label: 'Student' },
  { value: 'social', label: 'Social' },
  { value: 'guest', label: 'Guest' },
];
const STATUSES: { value: MembershipStatus; label: string }[] = [
  { value: 'active', label: 'Active' },
  { value: 'inactive', label: 'Inactive' },
  { value: 'guest', label: 'Guest' },
  { value: 'alumni', label: 'Alumni' },
];

function message(e: unknown): string {
  return e instanceof Error ? e.message : String(e);
}

export default function SeasonsScreen() {
  return (
    <AdminOnly>
      <Seasons />
    </AdminOnly>
  );
}

function Seasons() {
  const seasons = useAsync(() => api.seasons(), []);
  const [picked, setPicked] = useState<string | null>(null);
  const list = seasons.status === 'success' ? seasons.data : null;
  useEffect(() => {
    if (list && list.length > 0 && !picked) setPicked((list.find((s) => s.current) ?? list[0]).id);
  }, [list, picked]);

  return (
    <Screen title="Seasons and memberships" subtitle="Who is a member, and what kind, each season.">
      <BackLink href="/more" label="More" />
      {seasons.status === 'loading' ? <Loading /> : null}
      {seasons.status === 'error' ? <ErrorState message={seasons.message} onRetry={seasons.reload} /> : null}
      {list && list.length === 0 ? (
        <EmptyState title="No seasons yet" message="Add the club's first season below, e.g. 2026." />
      ) : null}
      {list && list.length > 0 && picked ? (
        <>
          {list.length > 1 ? (
            <Segmented
              label="Season"
              value={picked}
              onChange={setPicked}
              options={list.map((s) => ({ value: s.id, label: s.current ? `${s.label} (now)` : s.label }))}
            />
          ) : null}
          <RosterView seasonId={picked} />
        </>
      ) : null}
      <NewSeason
        onCreated={(s) => {
          setPicked(s.id);
          seasons.reload();
        }}
      />
    </Screen>
  );
}

function RosterView({ seasonId }: { seasonId: string }) {
  const loaded = useAsync(() => api.roster(seasonId), [seasonId]);
  const [roster, setRoster] = useState<Roster | null>(null);
  const [editing, setEditing] = useState<string | null>(null);
  const fetched = loaded.status === 'success' ? loaded.data : null;
  useEffect(() => {
    if (fetched) setRoster(fetched);
  }, [fetched]);

  if (loaded.status === 'loading' && !roster) return <Loading />;
  if (loaded.status === 'error') return <ErrorState message={loaded.message} onRetry={loaded.reload} />;
  if (!roster) return null;
  const counted = roster.members.filter((m) => m.status !== null).length;

  return (
    <View style={{ gap: Spacing.sm }}>
      <SectionTitle>
        {roster.season.label}: {shortDate(roster.season.startsOn)} – {shortDate(roster.season.endsOn)} · {counted} members
      </SectionTitle>
      {roster.members.map((m) => (
        <Card key={m.memberId} style={{ gap: Spacing.sm }}>
          <Pressable
            accessibilityRole="button"
            accessibilityLabel={`${m.name}: ${m.type ? `${m.type}, ${m.status}` : 'no membership'}. Edit`}
            onPress={() => setEditing(editing === m.memberId ? null : m.memberId)}
            style={styles.row}>
            <Body style={{ flex: 1, fontWeight: '700' }}>{m.name}</Body>
            {m.type ? <Chip label={m.type} tone="navy" /> : <Chip label="not a member" tone="muted" />}
            {m.status ? <Chip label={m.status} tone={m.status === 'active' ? 'gold' : 'muted'} /> : null}
          </Pressable>
          {m.memberStatus === 'deactivated' ? <Body muted style={styles.small}>Account deactivated</Body> : null}
          {m.note ? <Body muted style={styles.small}>{m.note}</Body> : null}
          {editing === m.memberId ? (
            <Editor
              seasonId={seasonId}
              member={m}
              onSaved={(r) => {
                setRoster(r);
                setEditing(null);
              }}
            />
          ) : null}
        </Card>
      ))}
    </View>
  );
}

function Editor({
  seasonId,
  member,
  onSaved,
}: {
  seasonId: string;
  member: Roster['members'][number];
  onSaved: (r: Roster) => void;
}) {
  const [type, setType] = useState<MembershipType>(member.type ?? 'full');
  const [status, setStatus] = useState<MembershipStatus>(member.status ?? 'active');
  const [note, setNote] = useState(member.note ?? '');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const run = async (action: () => Promise<Roster>) => {
    setBusy(true);
    setError(null);
    try {
      onSaved(await action());
    } catch (e) {
      setError(message(e));
      setBusy(false);
    }
  };

  return (
    <View style={{ gap: Spacing.sm }}>
      <Segmented label="Type" value={type} onChange={setType} options={TYPES} />
      <Segmented label="Status" value={status} onChange={setStatus} options={STATUSES} />
      <Field label="Note (optional)" value={note} onChangeText={setNote} />
      {error ? <Notice tone="error">{error}</Notice> : null}
      <View style={styles.row}>
        <Button
          label="Save"
          busy={busy}
          onPress={() => run(() => api.setMembership(seasonId, member.memberId, { type, status, note: note.trim() }))}
        />
        {member.type ? (
          <Button
            label="Remove from season"
            variant="outline"
            onPress={() => run(() => api.removeMembership(seasonId, member.memberId))}
          />
        ) : null}
      </View>
    </View>
  );
}

function NewSeason({ onCreated }: { onCreated: (s: Season) => void }) {
  const t = useTheme();
  const [open, setOpen] = useState(false);
  const [label, setLabel] = useState(String(new Date().getFullYear()));
  const [startsOn, setStartsOn] = useState(`${new Date().getFullYear()}-01-01`);
  const [endsOn, setEndsOn] = useState(`${new Date().getFullYear()}-12-31`);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  if (!open) {
    return (
      <Pressable accessibilityRole="button" onPress={() => setOpen(true)}>
        <Text style={{ color: t.link, fontWeight: '700', fontSize: 15 }}>+ Add a season</Text>
      </Pressable>
    );
  }

  const save = async () => {
    if (!isIsoDate(startsOn) || !isIsoDate(endsOn)) {
      setError('Dates are YYYY-MM-DD, e.g. 2026-01-01.');
      return;
    }
    setBusy(true);
    setError(null);
    try {
      onCreated(await api.createSeason({ label: label.trim(), startsOn, endsOn }));
      setOpen(false);
    } catch (e) {
      setError(message(e));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Card style={{ gap: Spacing.sm }}>
      <SectionTitle>New season</SectionTitle>
      <Field label="Name" value={label} onChangeText={setLabel} />
      <Field label="Starts (YYYY-MM-DD)" value={startsOn} onChangeText={setStartsOn} />
      <Field label="Ends (YYYY-MM-DD)" value={endsOn} onChangeText={setEndsOn} />
      {error ? <Notice tone="error">{error}</Notice> : null}
      <View style={styles.row}>
        <Button label="Add season" onPress={save} busy={busy} />
        <Button label="Cancel" variant="outline" onPress={() => setOpen(false)} />
      </View>
    </Card>
  );
}

const styles = StyleSheet.create({
  row: { flexDirection: 'row', alignItems: 'center', gap: Spacing.sm, flexWrap: 'wrap' },
  small: { fontSize: 13 },
});
