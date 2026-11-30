# 07 — Communication, Notifications, Calendar

## Announcements
- **Audiences:** all members, a team/squad, or the committee. Optional `publish_at` scheduling and `expires_at`.
- **Body:** markdown (sanitised), with optional attachments (PDF/images in a private bucket via signed URLs).
- Pinned announcements show at the top of Home.
- Engagement: **reactions** (a fixed set of 👍 ✅ 🏏 👏 ❓, shown as labelled reactions rather than icon-only) and **threaded replies**.
- Comms admins can see a **read count**. Who read what is not shown to other players.
- **Moderation:** the author or a comms admin can hide a reply with a reason, which is audited.

### What is built (2026-11-16)
The `comms` module (`V6__announcements.sql`, `/api/notices/*`, `/api/admin/notices/*`), the notices list on **Home**, the notice page, and **New notice** for admins.

- **Audience:** every member. Team and committee audiences wait until teams exist.
- **Body:** plain text, shown as written (no markdown or attachments yet).
- **Reactions:** one per member per notice, from like, done, cricket, clap and question, always shown with a label.
- **Replies:** one flat list. A member can remove their own reply. An admin can hide any reply with a reason, which is audited. Other players don't see hidden replies.
- **Read count:** admins see how many members opened a notice, never who.
- **Email copy:** optional, to active members, sent in the background. The notice records how many were sent and how many failed.
- **Withdraw:** hides a notice from members and keeps it for the record.

**Not built yet:** scheduling and expiry, attachments, per-category preferences.

## Availability & selection
- Each fixture has availability options **Available / Maybe / Unavailable**, plus a note (e.g. "can only bat").
- Members are reminded at T-5 days and T-48h if they haven't responded.

**What is built (2026-11-30):** the `matches` module (`V7__fixtures.sql`, `/api/fixtures/*`, `/api/admin/fixtures/*`) and the app's **Matches** tab.
- Admins add and edit fixtures: competition, opponent, date and time in Singapore time, home or away, venue, travel notes and a map link.
- Admins record or correct results (won, lost, tied, no result, with both scores and a note) and cancel with a reason.
- Members answer Available / Maybe / Unavailable with a note until the match starts. Notes are seen by admins and the member only.
- The team is picked by admins (captain, wicketkeeper, players, 12th) and saved as a draft or announced. Members see it once announced.
- Fixtures are entered by hand for now. The table keeps a `source` and `external_id` so they can be imported from SCA or CricHeroes later (Q4).
- **Not built yet:** reminders to reply, notifications when the team is announced, teams/squads (all members are one squad).
- The captain sees a grid of availability by player with filters (role: batter, bowler, keeper).
- **Selection:** the captain picks the XI, plus 12th player and scorer. Publishing notifies the selected players and the squad.

## Notifications
| Channel | Tech | Use |
|---|---|---|
| Push | Expo Notifications → APNs/FCM | Time-sensitive: selection, match changes, claim confirmed, announcement |
| Email | Resend (transactional) | Receipts, statements, reminders, invites, OTP |
| In-app inbox | `notifications` table | History of everything sent to the member |

- **Preferences** are set per category (finance, matches, announcements, social). Finance receipts and security emails can't be disabled.
- **Privacy:** push text never includes amounts or other people's names. For example, *"Payment update — tap to view"*.
- **Reliability:** an outbox table is processed by a scheduled job in the backend, with retries and backoff. Bad push tokens are pruned from Expo receipts. Failures go to Sentry.

### What's built (push)
- **Module `notify`** (`V11__push_notifications.sql`): `push_devices` (one row per phone token, disabled on sign-out or when Expo reports `DeviceNotRegistered`), `notification_settings` (no row = on), `push_sends` (one summary row per send: devices, sent, failed, error).
- **API:** `POST /api/me/devices` and `DELETE /api/me/devices` (`{token, platform}`), `GET/PUT /api/me/notifications` (`{"notices": false}`).
- **Sends:** a new notice → everyone (title only, "Tap to read it"); a team announced → only the newly picked players ("You're in the team vs X", time and venue); a fixture cancelled → everyone. Tapping opens the notice or match.
- **Delivery:** Expo push API with 10 s timeouts and two retries with backoff, in batches of 100, in the background so it never delays the action. Settings: `HAWKS_PUSH_TRANSPORT` (`expo`, or `outbox` to only log), optional `EXPO_ACCESS_TOKEN`.
- **Simplification for now:** sends are fire-and-forget from a background thread, not a durable outbox; a server restart mid-send loses the rest of that send (recorded as unfinished in `push_sends`). Expo *receipts* aren't polled yet, so tokens Apple/Google reject later are only pruned on the next send's ticket error.
- **App:** More → Notifications: turn on for this phone (asks permission), per-topic toggles. Registration is refreshed on sign-in only if permission was already given; sign-out unregisters the phone. The web build can't receive push.
- **Needs:** an installed app built with EAS (`eas build`) with an EAS project id; Expo Go and the web demo don't receive them.
- **Quiet hours** are 22:00–07:00 SGT for non-urgent categories.

## Calendar
- Each member gets a **personal ICS feed**: `https://…/api/calendar/<random-token>.ics` (More → Match calendar). Only the token hash is stored, so the link is shown once; making a new one revokes the old one, and the member can turn it off. **Built:** fixtures from the last 60 days onwards, venue and notes, the member's own availability and selection, cancelled fixtures marked CANCELLED, times in UTC from Singapore time, 4-hour events. `GET /api/me/calendar`, `POST` (new link), `DELETE` (turn off); the `.ics` URL needs no sign-in (calendar apps can't sign in) and returns 404 once revoked.
- It contains their team's fixtures (with venue address and map link), training sessions and finance due dates (optional).
- "Add to calendar" also works per fixture: a native calendar intent on mobile, a `.ics` download on web.
- **Travel planning:** each venue has a map link, parking and transport notes, and meeting time ("report 45 min before start").

## Feedback
- A simple form with category (app bug, club suggestion, other) and optional anonymity. It goes to the committee inbox in the admin console.
- Anonymous feedback stores no member id. Rate limiting uses a short-lived hashed token.
- **Built (2026-11-30):** More → Feedback (club, app or other; optionally anonymous) and More → Feedback inbox for admins (new, read, done; status changes are audited). Each member can send 5 an hour.

## WhatsApp coexistence
The app does not replace casual chat. Recommended rule: **"If it matters, it's in the app."** That covers fees, selections, fixture changes and official notices. WhatsApp stays for banter.

> ASSUMPTION: A WhatsApp Business API integration isn't needed in v1, because of its cost and complexity.
