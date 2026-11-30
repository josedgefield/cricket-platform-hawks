import { Link, Redirect } from 'expo-router';
import type { ReactNode } from 'react';
import { Share, StyleSheet, Text, View } from 'react-native';

import { Body, Button, Card, Chip, Loading, useTheme } from '@/components/ui';
import { Spacing } from '@/constants/theme';
import type { Member } from '@/lib/api';
import { useAuth } from '@/lib/auth';
import { canManageMembers, roleLabel, statusLabel } from '@/lib/members';

/** Admin screens: signed-out visitors go to sign-in, players back home. The server enforces this too. */
export function AdminOnly({ children }: { children: ReactNode }) {
  const auth = useAuth();
  if (auth.status === 'loading') return <Loading />;
  if (auth.status === 'signedOut') return <Redirect href="/sign-in" />;
  if (!canManageMembers(auth.member.role)) return <Redirect href="/" />;
  return <>{children}</>;
}

export function BackLink({ href, label }: { href: '/' | '/more' | '/matches' | '/stats' | '/admin/users' | '/admin/finance'; label: string }) {
  const t = useTheme();
  return (
    <Link href={href} style={[styles.back, { color: t.link }]}>
      <Text>← {label}</Text>
    </Link>
  );
}

export function RoleChip({ member }: { member: Pick<Member, 'role'> }) {
  return <Chip label={roleLabel(member.role)} tone={member.role === 'player' ? 'muted' : 'gold'} />;
}

export function StatusChip({ member }: { member: Pick<Member, 'status'> }) {
  return <Chip label={statusLabel(member.status)} tone={member.status === 'active' ? 'navy' : 'muted'} />;
}

/**
 * The invite link, shown once after inviting or resending, to send yourself (e.g. on WhatsApp)
 * as well as, or instead of, the email.
 */
export function InviteLink({ name, link }: { name: string; link: string }) {
  const t = useTheme();
  const share = async () => {
    try {
      await Share.share({ message: `Join the Hawks CC app: ${link}` });
    } catch {
      // Sharing isn't available here (e.g. some desktop browsers): the link is on screen to copy.
    }
  };
  return (
    <Card style={{ gap: Spacing.sm }}>
      <Body style={{ fontWeight: '700' }}>Invite link for {name}</Body>
      <Text selectable style={[styles.link, { color: t.text }]}>
        {link}
      </Text>
      <Body muted style={{ fontSize: 13 }}>
        You can send this yourself, e.g. on WhatsApp. It works once, for 7 days, and only for {name}. It won't be shown
        again: resend the invite to get a new one.
      </Body>
      <View style={{ flexDirection: 'row' }}>
        <Button label="Share link" variant="outline" onPress={share} />
      </View>
    </Card>
  );
}

const styles = StyleSheet.create({
  back: { fontWeight: '700', fontSize: 15, paddingVertical: Spacing.xs },
  link: { fontSize: 13, fontFamily: 'monospace' },
});
