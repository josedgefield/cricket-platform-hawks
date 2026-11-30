-- Corrections a stats admin makes to imported figures (CR-7). The imported row and the raw
-- import stay as they were; corrections are applied when stats are read, flagged in the API, and
-- never deleted: replacing or withdrawing one keeps the old row with who and when.
create table stat_corrections (
    id             uuid primary key default gen_random_uuid(),
    club_id        uuid not null references clubs (id),
    player_id      uuid not null references players (id),
    competition_id uuid not null references competitions (id),
    field          text not null check (field in (
                       'matches', 'bat_inns', 'bat_not_outs', 'bat_runs', 'bat_balls', 'bat_high_score',
                       'bat_fours', 'bat_sixes', 'bowl_inns', 'bowl_balls', 'bowl_maidens', 'bowl_runs',
                       'bowl_wickets', 'field_catches', 'field_stumpings', 'field_run_outs', 'field_dismissals')),
    value          integer not null check (value >= 0),
    reason         text not null check (length(btrim(reason)) > 0),
    created_by     text not null,                 -- member id of the stats admin
    created_at     timestamptz not null default now(),
    withdrawn_at   timestamptz,
    withdrawn_by   text
);
create unique index stat_corrections_live_uq on stat_corrections (player_id, competition_id, field)
    where withdrawn_at is null;
create index stat_corrections_club_idx on stat_corrections (club_id, created_at desc);
