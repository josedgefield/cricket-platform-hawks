# 16 — Manual test checklist (demo and release)

A walk-through of everything the app does today, for whoever tries a demo server or a release.
It takes about 30 minutes with two browsers (or one normal and one private window): one signed in
as **support** (the bootstrap superuser), one as a **player** you invite. Tick each line; note
anything odd in More → Feedback (it lands in the Feedback inbox).

Automated tests run in CI on every pull request (backend: JUnit + Testcontainers Postgres; app:
TypeScript, unit tests, a web build and a smoke test). This list covers what they can't: how it
feels, on real devices, against a real server.

**Before you start:** a running server (`deploy/README.md`), ideally with `HAWKS_DEMO_DATA=true`,
and an authenticator app on your phone.

## 1. Sign-in and accounts
- [ ] Sign in as support with the bootstrap email and password.
- [ ] More → Two-step sign-in: set it up with the authenticator app; keep the recovery codes.
- [ ] Sign out and in again: it asks for the 6-digit code.
- [ ] More → Manage users → Invite a member (use another email you own). Without email set up, copy
      the invite link it shows.
- [ ] In the other window, open the invite link, choose a password: you're in as a player.
- [ ] Player: More → Your details: change the phone number. Change password works.
- [ ] Player: an admin page such as `/admin/users` sends you back home.

## 2. Notices
- [ ] Support: Home → New notice, pinned. The player sees it at the top.
- [ ] Player: react and reply. Support sees both; hide a reply.
- [ ] Withdraw the notice: it disappears for the player.

## 3. Matches
- [ ] Support: Matches → Add a fixture next Saturday 09:30.
- [ ] Player: answer "Yes" with a note. Support sees the counts and the squad.
- [ ] Support: pick the team (player as captain), save as draft: the player can't see it. Announce
      it: the player sees "You're captain".
- [ ] Add a result to a past fixture; cancel another with a reason.
- [ ] Player: More → Match calendar → Get my calendar link. Subscribe from Google Calendar (Other
      calendars → From URL) or iPhone ("Add to calendar"). Fixtures appear within a few hours.

## 4. Money
- [ ] Support: More → Club finances → Charge everyone S$10, due last week.
- [ ] Player: Money tab shows S$10 owed, overdue.
- [ ] Support: on the player's page, Record payment (S$6, PayNow): S$4 left. Waive S$1: S$3 left.
- [ ] Support: Club finances → Remind everyone who owes. The player gets an email (with email set
      up) and a notification on the phone app. Press it again: "skipped (reminded in the last 7 days)".
- [ ] Download the balances and ledger CSVs; open them in a spreadsheet.

## 5. Stats
- [ ] Stats tab: SCA and BPL figures, "All sources" adds them up. Points table at the bottom.
- [ ] Tap a player: profile with totals, each competition, bars.
- [ ] Support, on a profile: Correct a figure (e.g. runs +5, with a reason). It shows with "*".
      Withdraw it: the imported figure is back.
- [ ] Support: Stats → Import stats: paste a CSV, Preview, then Import.

## 6. Seasons, feedback, privacy
- [ ] Support: More → Seasons and memberships → Add a season; make the player a Student member.
      The player's More shows "… season: Student member, active".
- [ ] Player: More → Feedback, once named and once anonymous. Support: Feedback inbox shows both,
      the anonymous one without a name.
- [ ] Player: More → Privacy and your data → Read the privacy notice; Download my data (a JSON file).
- [ ] Player: Delete my account… → ask. Support: More → Privacy requests → Delete their data. The
      player is signed out; Manage users shows "Former member"; their payments stay in the ledger.

## 7. Phone and accessibility
- [ ] On a phone browser: Add to Home Screen; every tab works one-handed.
- [ ] Dark mode (phone setting) and the largest text size: nothing overlaps or gets cut off.
- [ ] Turn off the network and pull to refresh: a clear "can't reach the club server" message.
- [ ] Phone app only (an EAS build, not the web): More → Notifications → Turn on; a new notice
      arrives as a notification and opens the notice when tapped.

## Known limits (not bugs)
- Without SMTP settings, emails aren't sent: invites show a link to share, and "Forgot password"
  can't help.
- Push notifications need the installed phone app; the web version can't receive them.
- Fee schedules, PayNow QR, "I've paid" claims, Excel import and bank matching wait on answers in
  `docs/15_OPEN_QUESTIONS.md`.
