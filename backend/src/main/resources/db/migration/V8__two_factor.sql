-- Two-step sign-in with an authenticator app (TOTP, RFC 6238). Required for admins and
-- superusers before they can use admin features; optional for players.
alter table members
    add column totp_secret          text,         -- encrypted with the server's secret key
    add column totp_pending_secret  text,         -- during setup, until the first code is confirmed
    add column totp_enabled_at      timestamptz,
    add column totp_last_step       bigint;       -- the last 30-second step used, so a code works once

-- A session knows whether its sign-in included the second step.
alter table sessions add column mfa_verified boolean not null default false;

-- 'mfa': the short-lived ticket between the password and the code.
alter table member_tokens drop constraint member_tokens_purpose_check;
alter table member_tokens add constraint member_tokens_purpose_check
    check (purpose in ('invite', 'password_reset', 'mfa'));

-- One-time codes for when the phone is lost. Only hashes are stored.
create table recovery_codes (
    id          uuid primary key default gen_random_uuid(),
    member_id   uuid not null references members (id),
    code_hash   text not null,
    used_at     timestamptz,
    created_at  timestamptz not null default now()
);
create index recovery_codes_member_idx on recovery_codes (member_id) where used_at is null;
