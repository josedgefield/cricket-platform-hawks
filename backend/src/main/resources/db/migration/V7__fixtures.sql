-- Fixtures, results, availability and selection (docs/07). Fixtures are entered by admins for
-- now; source and external_id leave room for importing them from SCA or CricHeroes later.
create table fixtures (
    id                     uuid primary key default gen_random_uuid(),
    club_id                uuid not null references clubs (id),
    competition            text not null,            -- as the club calls it, e.g. "SCA Division 3"
    opponent               text not null,
    venue                  text,
    venue_notes            text,                     -- parking, transport, when to report
    map_url                text,
    starts_at              timestamptz not null,
    home_away              text check (home_away in ('home', 'away', 'neutral')),
    status                 text not null default 'scheduled'
                               check (status in ('scheduled', 'completed', 'cancelled')),
    -- Result, once played. Scores are text as the scorer wrote them, e.g. "182/6 (20)".
    outcome                text check (outcome in ('won', 'lost', 'tied', 'no_result')),
    hawks_score            text,
    opponent_score         text,
    result_note            text,
    cancel_reason          text,
    selection_published_at timestamptz,
    source                 text not null default 'manual',
    external_id            text,
    created_by             uuid not null references members (id),
    created_at             timestamptz not null default now(),
    updated_at             timestamptz not null default now(),
    check (status <> 'completed' or outcome is not null)
);
create index fixtures_club_idx on fixtures (club_id, starts_at);
create unique index fixtures_external_uq on fixtures (club_id, source, external_id) where external_id is not null;

-- A member's answer for one fixture.
create table availability (
    fixture_id  uuid not null references fixtures (id),
    member_id   uuid not null references members (id),
    status      text not null check (status in ('yes', 'maybe', 'no')),
    note        text,
    updated_at  timestamptz not null default now(),
    primary key (fixture_id, member_id)
);

-- The team picked for a fixture. Members see it once selection_published_at is set.
create table selections (
    fixture_id  uuid not null references fixtures (id),
    member_id   uuid not null references members (id),
    role        text not null default 'player' check (role in ('player', 'captain', 'wicketkeeper', 'twelfth')),
    primary key (fixture_id, member_id)
);
