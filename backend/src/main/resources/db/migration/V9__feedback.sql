-- Feedback to the committee (docs/07). Anonymous feedback stores no member id at all.
create table feedback (
    id          uuid primary key default gen_random_uuid(),
    club_id     uuid not null references clubs (id),
    member_id   uuid references members (id),          -- null when sent anonymously
    category    text not null check (category in ('app', 'club', 'other')),
    body        text not null check (length(btrim(body)) > 0),
    status      text not null default 'new' check (status in ('new', 'read', 'done')),
    created_at  timestamptz not null default now(),
    updated_at  timestamptz not null default now()
);
create index feedback_club_idx on feedback (club_id, created_at desc);
