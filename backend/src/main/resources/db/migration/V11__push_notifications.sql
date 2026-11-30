-- Push notifications (docs/07): each member's phones, what they want to hear about, and a
-- summary of every send for troubleshooting. Expo delivers through Apple and Google.
create table push_devices (
    id              uuid primary key default gen_random_uuid(),
    club_id         uuid not null references clubs (id),
    member_id       uuid not null references members (id),
    token           text not null unique,         -- ExponentPushToken[...]
    platform        text not null check (platform in ('ios', 'android')),
    created_at      timestamptz not null default now(),
    last_seen_at    timestamptz not null default now(),
    disabled_at     timestamptz,                   -- signed out, or Expo said the app was removed
    disabled_reason text
);
create index push_devices_member_idx on push_devices (member_id) where disabled_at is null;

-- No row means "on": members turn topics off, not on.
create table notification_settings (
    member_id  uuid not null references members (id),
    topic      text not null check (topic in ('notices', 'team', 'fixture_changes')),
    enabled    boolean not null,
    updated_at timestamptz not null default now(),
    primary key (member_id, topic)
);

create table push_sends (
    id          uuid primary key default gen_random_uuid(),
    club_id     uuid not null references clubs (id),
    topic       text not null,
    title       text not null,
    devices     int not null default 0,
    sent        int not null default 0,
    failed      int not null default 0,
    error       text,
    created_at  timestamptz not null default now(),
    finished_at timestamptz
);
create index push_sends_club_idx on push_sends (club_id, created_at desc);
