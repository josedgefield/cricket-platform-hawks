---
type: feature-list
project: Hawks CC platform
updated: 2026-11-30
last_report: 2026-10-05
last_report_head: e8e1d7a
tags:
  - hawks-cc
  - features
---

# Hawks CC — Features to build

Build top to bottom; each phase ends with a demo to the committee (`docs/13_ROADMAP_MVP.md`).
Requirement IDs refer to `docs/02_REQUIREMENTS.md`, Q numbers to `docs/15_OPEN_QUESTIONS.md`.
Status values: Done · Partly done · Not started · Blocked · Dropped. Updated by the `end-session` skill;
progress reports themselves live in the Obsidian vault, not in this repo.

## Already done

| Feature | Phase | Notes |
| --- | --- | --- |
| Plan, specs (docs 00–15), design system, clickable prototype | pre-0 | `plan.md`, `docs/`, `design/prototype/` |
| Spring Boot backend foundation: modules, Flyway, security skeleton, CORS, CI, Docker | 0 | `backend/`, all tests pass in CI |
| Expo app shell: tabs, design tokens, loading/error/empty states, CI with browser smoke test | 0 | `apps/mobile/` |

## To build

| # | Feature | Phase | Requirement | Status | Waiting on |
| --- | --- | --- | --- | --- | --- |
| 1 | Deploy backend and web app to the free VM | 0 | NF-3, NF-7 | Partly done | Ready to deploy: one compose file serves the web app and API on one address (`deploy/README.md`); not yet run on a real VM |
| 2 | Member sign-in: invites, passwords, profiles, no self sign-up | 0 | ID-1, ID-2, ID-3 | Done | Production email still needs a domain and SMTP sender (Q24) |
| 3 | Roles, admin two-factor login, audit log | 0 | NF-1, NF-6 | Done | Two-step sign-in required for admins and superusers; recovery codes; superuser reset |
| 4 | Error tracking, nightly backups, restore drill | 0 | NF-3 | Partly done | Backup script drafted, not running |
| 5 | Season memberships | 1 | ID-4 | Done | More → Seasons and memberships: club seasons, each member's type (full, student, social, guest) and status (active, inactive, guest, alumni); members see theirs on More |
| 6 | Fee schedules and charges | 1 | FI-1, FI-2 | Blocked | Fee structure (Q2) |
| 7 | Ledger: statement, balance, allocations, adjustments | 1 | FI-3, FI-8, FI-9 | Done | Also manual charges (one, some or all members) and recording payments; Money tab and admin finance screens. Reports/CSV not built |
| 8 | PayNow QR, "I've paid" claims, treasurer confirmation | 1 | FI-4, FI-5, FI-6 | Blocked | PayNow recipient account (Q3) |
| 9 | Excel import of members and opening balances | 1 | docs/11 | Blocked | Masked Excel sample (Q1) |
| 10 | Bank statement matching | 1 | FI-7 | Blocked | Which bank (Q3) |
| 11 | Finance reports and payment reminders | 1 | FI-10, FI-11 | Partly done | Reports (balances with overdue ageing, full ledger, CSV). Reminders sent by an admin (everyone who owes, or one member) by email and push, at most weekly. Not yet: automatic schedule, hardship pause, collections-by-month and reconciliation pack |
| 12 | Fixtures and results | 2 | CR-1 | Done | Entered by admins in the app; importing from SCA waits on Q4 |
| 13 | Availability and XI selection | 2 | CR-2, CR-3 | Done | One squad for now; no reminders or push when the team is announced |
| 14 | Announcements with replies and reactions | 2 | CO-1, CO-2 | Done | Audience is all members; optional email copy. No attachments, scheduling or push yet |
| 15 | Push and email notifications, with preferences | 2 | CO-3 | Built (push for notices, team picks, cancellations; per-topic settings). Needs the installed phone app (EAS build) to receive | `claude/push-notifications` |
| 16 | Stats import, API and app Stats tab | 3 | CR-4, CR-5, CR-6 | Done | BPL 2025 + SCA Div 3 2025 bundled and added up per player; admins import more from the app |
| 17 | Stats import screen with preview | 3 | CR-5 | Done | Paste a table, check what it would do (new names, warnings, errors), then import |
| 18 | Link one player's names across sources | 3 | CR-4 | Done | From the Import stats screen; Vishal link still unconfirmed (Q23) |
| 19 | Audited stats corrections | 3 | CR-7 | Done | Admins correct one imported figure on a player's profile, with a reason; shown with "*", audited, withdrawable; the import is never changed |
| 20 | SCA stats | 3 | CR-5 | Done | Div 3 2025 bundled; updates are manual imports until Q4 decides on scheduled fetching |
| 21 | Scheduled sync from export links | 3 | CR-5 | Blocked | SCA permission (Q19) |
| 22 | Match scorecards, player profiles, charts | 3 | CR-4, CR-8 | Partly done | Player profiles: tap a player on Stats for totals, each competition, and runs/wickets bars. Scorecards wait on per-match data from SCA and CricHeroes |
| 23 | Calendar feed and venue info | 4 | CO-4, CO-5 | Done | More → Match calendar: a private link for Google/Apple/Outlook calendars (per-fixture "add to calendar" not yet) |
| 24 | Feedback form | 4 | CO-6 | Done | More → Feedback, optionally anonymous; admins work through it in More → Feedback inbox |
| 25 | Privacy notice, consents, account deletion | 4 | ID-5, WEB-2 | Partly done | Draft privacy notice, "Download my data", "Delete my account" requests handled by support (erases personal details, keeps anonymised finance). Waiting: DPO named and notice approved (Q13); consent for public names (Q22) |
| 26 | Public club website | 4 | WEB-1 | Not started | Domain (Q15) |
| 27 | App Store and Play Store release | 4 | NF-9 | Not started | Developer accounts (Q16) |
| 28 | Card and PayNow payments via Stripe | 5 | FI-12 | Blocked | Club registration with a UEN (Q14) |
