# Putting the app online

One small server runs everything: the web app, the API, Postgres, and Caddy for HTTPS. People
open one address in a browser (phone or computer) and sign in. The phone apps for the App
Store and Play Store come later; the web address works on phones today.

**Cost:** S$0 on Oracle Cloud's Always Free tier. A domain is optional for a demo (see step 4).
**Time:** about an hour the first time, most of it creating the Oracle account and VM.

> **Status:** these steps have not been run against a real VM yet. Do the first one with
> someone comfortable with a terminal, and fix this file where it's wrong.

## 1. Create the server (once)
1. **Create an Oracle Cloud account** (https://www.oracle.com/cloud/free/), home region **Singapore**.
   Signing up needs a card for verification; Always Free resources aren't charged.
2. **Create an instance:** Compute → Instances → Create instance.
   - **Image:** Ubuntu 24.04.
   - **Shape:** `VM.Standard.A1.Flex` (Ampere/Arm), 2 OCPU and 12 GB memory (within Always Free).
   - **SSH keys:** upload your public key, or let Oracle generate one and download it.
   - "Out of capacity"? Try another availability domain, or again later.
3. **Note the public IP address** shown on the instance page, e.g. `203.0.113.10`.
4. **Open ports 80 and 443:**
   - In the console: the instance's subnet → Security list → Add ingress rules: source `0.0.0.0/0`,
     TCP, destination ports `80` and `443`.
   - On the server (step 2 below), Ubuntu's own firewall too:
     `sudo iptables -I INPUT -p tcp -m multiport --dports 80,443 -j ACCEPT && sudo netfilter-persistent save`

## 2. Connect and install Docker
```bash
ssh ubuntu@203.0.113.10          # your IP; add -i path/to/key if Oracle generated the key
curl -fsSL https://get.docker.com | sudo sh
sudo usermod -aG docker $USER    # then log out and back in
```

## 3. Get the code
```bash
sudo mkdir -p /opt/hawks && sudo chown $USER /opt/hawks && cd /opt/hawks
git clone https://github.com/josedgefield/cricket-platform-hawks.git src
cp src/deploy/compose.prod.yaml src/deploy/Caddyfile src/deploy/backup.sh src/deploy/.env.example .
cp .env.example .env && chmod 600 .env
```
The repository is private: `git clone` asks for your GitHub username and a personal access
token (GitHub → Settings → Developer settings → Fine-grained tokens, read access to this repo).

## 4. Settings (`nano .env`)
| Setting | What to put |
|---|---|
| `HAWKS_DOMAIN` | **Demo without a domain:** your IP with dashes plus `.sslip.io`, e.g. `203-0-113-10.sslip.io`. It points at your server for free, and Caddy gets a real HTTPS certificate for it. **Later:** your club domain, e.g. `app.hawkscc.sg`, with an A record pointing at the IP |
| `POSTGRES_PASSWORD` | A long random string (`openssl rand -base64 32`) |
| `HAWKS_SECRET_KEY` | Another `openssl rand -base64 32`. Encrypts two-step sign-in secrets: keep a copy in the club's password manager and never change it |
| `HAWKS_BOOTSTRAP_SUPERUSER_EMAIL` | Your email: the first support account |
| `HAWKS_BOOTSTRAP_SUPERUSER_NAME` | Your name |
| `HAWKS_BOOTSTRAP_SUPERUSER_PASSWORD` | **Without email set up (a demo):** a password of 8+ characters, so you can sign in straight away. Remove it after your first sign-in. **With email:** leave empty and you'll get an invite email instead |
| `HAWKS_DEMO_DATA` | `true` to start with two example notices and two example fixtures (only added while there are none) |
| `SMTP_*`, `HAWKS_MAIL_FROM` | Optional for a demo (see "Email" below). Without them, invites show a link you share yourself |
| `BACKUP_*` | Needed for real use; can wait for a demo (step 7) |

Delete the lines you don't use, or leave them empty.

## 5. Start it
```bash
cd /opt/hawks
docker build -t hawks-platform:local src/backend          # the API (5-10 minutes the first time)
echo "HAWKS_IMAGE=hawks-platform:local" >> .env
docker compose -f compose.prod.yaml --env-file .env up -d --build   # builds the web app too
docker compose -f compose.prod.yaml logs -f app            # wait for "Started HawksApplication", then Ctrl+C
```
Open `https://<HAWKS_DOMAIN>` (e.g. `https://203-0-113-10.sslip.io`). The first visit can take a
minute while Caddy gets the certificate.

## 6. Show it to people
1. **Install an authenticator app** on your phone first (Google Authenticator, Microsoft Authenticator or 1Password). Admin features need two-step sign-in: the app walks you through it on the More tab. Keep the recovery codes it shows.
2. **Sign in** with the bootstrap email and password. Then in **More → Change password** pick a new
   one, and remove `HAWKS_BOOTSTRAP_SUPERUSER_PASSWORD` from `.env`.
3. **Invite people:** More → Manage users → Invite a member. Without email set up, the app shows an
   **invite link**: tap *Share link* and send it on WhatsApp. They open it, choose a password, and
   they're in. Make a committee member an **admin** from their page (support only).
4. **Things to show** (the full walk-through is `docs/16_MANUAL_TEST_CHECKLIST.md`):
   - **Home:** notices, with reactions and replies.
   - **Matches:** fixtures, "can you play?", picking the team, results; More → Match calendar puts
     fixtures in anyone's phone calendar.
   - **Stats:** SCA and BPL figures, added up per player; tap a player for their profile.
   - **Money:** what a player owes. An admin adds charges, records payments, sends payment reminders
     and downloads reports in Club finances.
   - **More:** seasons and memberships, feedback to the committee, download my data, delete my account.
5. On a phone, use the browser's **Add to Home Screen** for an app-like icon.

> Admins and support need two-step sign-in before they can use admin features. Players don't, but
> can turn it on in More. Someone who loses their phone and recovery codes can be reset by another
> superuser (their page in Manage users).

## Email (when you're ready)
Invites and password resets need an email sender. You need a domain for this (`docs/15` Q24):
buy one, create a free Brevo account, verify the domain, add the DNS records Brevo shows, then set
in `.env`:
```
HAWKS_MAIL_FROM=Hawks CC <admin@your-domain>
SMTP_HOST=smtp-relay.brevo.com
SMTP_PORT=587
SMTP_USERNAME=<from Brevo>
SMTP_PASSWORD=<from Brevo>
```
and restart: `docker compose -f compose.prod.yaml --env-file .env up -d`.

Until email is set up, **"Forgot password" can't send its link**, so someone who forgets their
password is stuck. For a demo, suggest people let their phone or browser save the password.

## Updating to a newer version
```bash
cd /opt/hawks/src && git pull && cd ..
docker build -t hawks-platform:local src/backend
docker compose -f compose.prod.yaml --env-file .env up -d --build   # database changes run on start
```

## 7. Backups (before real data goes in)
1. **Make a backup key on your own computer, not the server:** `age-keygen -o hawks-backup.key`.
   Keep the file in the club's password manager. Put its **public** key (`age1…`) in `.env` as
   `BACKUP_AGE_RECIPIENT`. On the server: `sudo apt-get install -y age`.
2. **Create a bucket:** Object Storage → Create bucket `hawks-backups` (private), with a lifecycle
   rule that deletes objects after 90 days.
3. **Set up the OCI CLI** on the VM (`oci setup config`) with a user that can only write to that bucket.
4. **Schedule it:** `crontab -e` → `15 3 * * * cd /opt/hawks && ./backup.sh >> backup.log 2>&1`
5. **Restore drill, every quarter:**
   `age -d -i hawks-backup.key hawks-<stamp>.sql.gz.age | gunzip | psql <scratch database>`,
   check the row counts look right, and note the date in `docs/09`.

## If something goes wrong
| Problem | Check |
|---|---|
| The address doesn't load at all | Ports 80/443 open in both places (step 1.4)? `docker compose -f compose.prod.yaml ps` shows all three running? |
| Certificate error | `docker compose -f compose.prod.yaml logs caddy`. With sslip.io, the dashes must match the IP exactly |
| "Can't reach the club server" in the app | `docker compose -f compose.prod.yaml logs app` |
| Can't sign in as the bootstrap user | The account is only created when no superuser exists yet. Check the app log for "Created the first superuser" |
| Out of disk | `docker system prune` removes old images |

## Security notes
- Only ports 80 and 443 are open. Postgres and the API container aren't reachable from outside.
- `.env` holds secrets: `chmod 600`, never committed.
- Turn on unattended security updates: `sudo apt-get install unattended-upgrades`.
- **Idle reclamation:** Oracle may stop Always Free instances that look idle for 7 days. Upgrading
  the account to Pay As You Go avoids that while Always Free resources stay free; set a S$1 budget
  alert. The backups mean the app can be restored elsewhere either way.
