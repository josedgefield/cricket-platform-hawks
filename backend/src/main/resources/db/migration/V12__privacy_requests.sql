-- Requests to erase a member's personal data (docs/10, PDPA). A request is handled by support
-- (a superuser): completing it erases the member's personal details. Finance and stats history
-- stay, pointing at the anonymised row, because the club must keep its accounts.
create table privacy_requests (
    id           uuid primary key default gen_random_uuid(),
    club_id      uuid not null references clubs (id),
    member_id    uuid not null references members (id),
    kind         text not null default 'erasure' check (kind in ('erasure')),
    reason       text,
    status       text not null default 'open' check (status in ('open', 'completed', 'declined')),
    handled_by   uuid references members (id),
    handled_note text,
    created_at   timestamptz not null default now(),
    handled_at   timestamptz
);
create unique index privacy_requests_one_open_uq on privacy_requests (member_id) where status = 'open';
create index privacy_requests_club_idx on privacy_requests (club_id, created_at desc);
