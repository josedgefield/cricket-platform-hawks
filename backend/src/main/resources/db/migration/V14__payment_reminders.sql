-- Payment reminders (FI-10): an admin reminds members who owe; each member is reminded at most
-- once a week. Push notifications get a "payments" topic members can turn off.
alter table notification_settings drop constraint notification_settings_topic_check;
alter table notification_settings add constraint notification_settings_topic_check
    check (topic in ('notices', 'team', 'fixture_changes', 'payments'));

create table payment_reminders (
    id            uuid primary key default gen_random_uuid(),
    club_id       uuid not null references clubs (id),
    member_id     uuid not null references members (id),
    owed_cents    bigint not null check (owed_cents > 0),
    overdue_cents bigint not null check (overdue_cents >= 0),
    sent_by       uuid not null references members (id),
    email_status  text not null default 'sending' check (email_status in ('sending', 'sent', 'failed')),
    created_at    timestamptz not null default now()
);
create index payment_reminders_member_idx on payment_reminders (member_id, created_at desc);
create index payment_reminders_club_idx on payment_reminders (club_id, created_at desc);
