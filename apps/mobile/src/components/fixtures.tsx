import { Link } from 'expo-router';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import { Body, Card, Chip, useTheme } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import type { AvailabilityStatus, Fixture, Outcome, SelectionRole } from '@/lib/api';
import { dayDate } from '@/lib/format';

export const ANSWER_LABEL: Record<AvailabilityStatus, string> = { yes: 'Available', maybe: 'Maybe', no: 'Unavailable' };
export const OUTCOME_LABEL: Record<Outcome, string> = { won: 'Won', lost: 'Lost', tied: 'Tied', no_result: 'No result' };
export const ROLE_LABEL: Record<SelectionRole, string> = {
  captain: 'Captain',
  wicketkeeper: 'Wicketkeeper',
  player: 'Player',
  twelfth: '12th player',
};

/** One line for the fixture's state: the result, "Cancelled", or the member's own answer. */
export function fixtureTag(f: Fixture): { label: string; tone: 'navy' | 'gold' | 'muted' } {
  if (f.status === 'cancelled') return { label: 'Cancelled', tone: 'muted' };
  if (f.status === 'completed' && f.outcome) return { label: OUTCOME_LABEL[f.outcome], tone: f.outcome === 'won' ? 'gold' : 'muted' };
  if (f.mySelection) return { label: `Selected: ${ROLE_LABEL[f.mySelection]}`, tone: 'gold' };
  if (!f.open) return { label: 'Awaiting result', tone: 'muted' };
  if (!f.myAvailability) return { label: 'Reply needed', tone: 'gold' };
  return { label: ANSWER_LABEL[f.myAvailability.status], tone: 'navy' };
}

export function FixtureCard({ fixture: f }: { fixture: Fixture }) {
  const t = useTheme();
  const tag = fixtureTag(f);
  return (
    <Link href={`/matches/${f.id}`} asChild>
      <Pressable accessibilityRole="link" accessibilityLabel={`${f.opponent}, ${dayDate(f.date)} ${f.time}, ${tag.label}`}>
        <Card style={styles.card}>
          <View style={styles.head}>
            <Text style={[styles.title, { color: t.text }]} numberOfLines={1}>
              vs {f.opponent}
            </Text>
            <Chip label={tag.label} tone={tag.tone} />
          </View>
          <Body muted style={styles.small}>
            {dayDate(f.date)} · {f.time}
            {f.venue ? ` · ${f.venue}` : ''}
          </Body>
          <Body muted style={styles.small}>
            {f.competition}
            {f.status === 'completed' && f.hawksScore ? ` · Hawks ${f.hawksScore}` : ''}
            {f.status === 'completed' && f.opponentScore ? ` · ${f.opponent} ${f.opponentScore}` : ''}
          </Body>
        </Card>
      </Pressable>
    </Link>
  );
}

const styles = StyleSheet.create({
  card: { gap: 4, paddingVertical: 12 },
  head: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', gap: Spacing.sm },
  title: { fontSize: 16, fontWeight: '700', flexShrink: 1 },
  small: { fontSize: 13 },
});
