-- Personal calendar feeds (docs/07): a secret link a calendar app subscribes to. Only a hash
-- of the link's token is stored; making a new link revokes the old one.
create table calendar_feeds (
    id          uuid primary key default gen_random_uuid(),
    member_id   uuid not null references members (id),
    token_hash  text not null unique,
    created_at  timestamptz not null default now(),
    revoked_at  timestamptz
);
create unique index calendar_feeds_one_live_uq on calendar_feeds (member_id) where revoked_at is null;
