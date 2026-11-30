import { StyleSheet } from 'react-native';

import { BackLink } from '@/components/admin';
import { Body, Card, Notice, Screen, SectionTitle } from '@/components/ui';
import { Spacing } from '@/constants/theme';

/**
 * The club's privacy notice (PDPA). Draft wording: the committee must approve it and name a Data
 * Protection Officer before real members' data goes in (docs/10, docs/15 Q13).
 */
export default function PrivacyScreen() {
  return (
    <Screen title="Privacy notice" subtitle="How Hawks CC uses your personal data">
      <BackLink href="/more" label="More" />
      <Notice tone="warning">
        Draft: the committee still has to approve this notice and name the club's Data Protection Officer.
      </Notice>

      <Section title="What we keep">
        Your name, email and (if you add it) phone number; your role in the club; what you've been charged and
        paid; whether you can play each match and the teams you're picked in; notices you reply to or react to;
        feedback you send with your name; and your cricket statistics as published by SCA and CricHeroes.
      </Section>
      <Section title="Why">
        To run the club: membership, fees and payments, picking teams, sending club news, and showing players'
        statistics to members. We don't sell your data or use it for marketing.
      </Section>
      <Section title="Who sees it">
        Club members see names, availability counts, team sheets, notices and statistics. Only you and the
        committee's admins see your payments. Support (the app's technical administrators) can see everything to
        keep the app running.
      </Section>
      <Section title="Services we use">
        The app runs on a server in Singapore (Oracle Cloud). Emails go through our email provider; phone
        notifications go through Expo, Apple and Google, and only say what the notification is about (no amounts or
        other members' details).
      </Section>
      <Section title="How long we keep it">
        While you're a member. If you leave, your account is deactivated; on request, or after two years
        inactive, your personal details are deleted. Finance records are kept (anonymised) for the club's accounts.
      </Section>
      <Section title="Your rights">
        In More you can correct your details, download a copy of your data, and ask for your account to be deleted.
        For anything else, contact the committee; the Data Protection Officer will reply within 30 days.
      </Section>
    </Screen>
  );
}

function Section({ title, children }: { title: string; children: string }) {
  return (
    <Card style={styles.card}>
      <SectionTitle>{title}</SectionTitle>
      <Body>{children}</Body>
    </Card>
  );
}

const styles = StyleSheet.create({
  card: { gap: Spacing.sm },
});
