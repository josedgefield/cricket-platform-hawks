-- Club seasons and each member's membership in them (ID-4, docs/04). A season here is the
-- club's year (e.g. "2026"), not a competition's. Fee schedules can later charge by type.
create table club_seasons (
    id         uuid primary key default gen_random_uuid(),
    club_id    uuid not null references clubs (id),
    label      text not null check (length(btrim(label)) > 0),
    starts_on  date not null,
    ends_on    date not null,
    created_at timestamptz not null default now(),
    check (ends_on > starts_on),
    unique (club_id, label)
);

create table memberships (
    season_id  uuid not null references club_seasons (id),
    member_id  uuid not null references members (id),
    club_id    uuid not null references clubs (id),
    type       text not null check (type in ('full', 'student', 'social', 'guest')),
    status     text not null check (status in ('active', 'inactive', 'guest', 'alumni')),
    note       text,
    updated_by uuid not null references members (id),
    created_at timestamptz not null default now(),
    updated_at timestamptz not null default now(),
    primary key (season_id, member_id)
);
create index memberships_member_idx on memberships (member_id);
