# OM-Cryfio Backend: Roadmap

| Version | Theme | Main content | Status |
|---|---|---|---|
| v0.1.0 | First release | Registration, SRP login, device sessions, encrypted uploads with verification, folders, recycle bin, quota | Live |
| v0.1.1 | Review fixes + deletion | JSON errors, upload status fix, no-store downloads, session cleanup, account deletion, maintenance endpoint, public pages | Live |
| v0.2.0 | Admin foundation (ERP) | Role keys with scopes, audit log, account list/detail, stats, maintenance, registration settings | In progress |
| v0.2.1 | Admin actions | Suspend / reactivate, log out everywhere, clear "suspended" login error | Next |
| v0.3.0 | Account lifecycle | Password change, account recovery, no email enumeration, folder deletion | Planned |
| v0.4.0 | Sharing | Share files and folders, permissions, ownership transfer, notifications | Planned |
| v0.5.0 | File versions | New versions, history, restore, retention | Planned |
| v0.6.0 | Organize | Search, filters, sorting, favorites, copy | Planned |
| v1.0.0 | Stable release | Offsite backups, plans and quota, monitoring, wider rate limits, security review, load test | Planned |

**Release routine:**

1. Build the feature on its own branch.
2. The tester adds tests.
3. Review it and merge it into the `release/vX.Y.Z` branch.
4. Merge the release branch into `main`.
5. Bump the version in `pom.xml`.
6. Tag `vX.Y.Z`.
7. Deploy on the VPS.

**Source of truth:** when the SRS (rev 0.8) and the code disagree, the code wins.

---

## v0.1.0: First release

- **Registration:** email + invite code, 6-digit email verification (Resend), upload of encryption material (X25519 public key, encrypted private key backup, SRP verifier).
- **Login:** SRP-6a (the password never leaves the device) + ES256 device key bound to the session.
- **Sessions:** 15-minute access token, 6-hour refresh token with rotation, reuse detection and device proof. Users can list and revoke sessions.
- **Uploads:** encrypted on the device, sent to Azure Blob through 15-minute SAS links, verified (size + SHA-256) by an Azure Function.
- **Files and folders:** browse, create folders, rename, move, download through a read-only SAS link.
- **Recycle bin:** 7 days, restore, permanent delete, scheduled purge.
- **Quota:** 5 GiB default, 2 GiB max file size.
- **Protection:** rate limits, login attempt blocking, maintenance mode.
- **Infrastructure:** Docker Compose (backend, Postgres 17, Redis 7.4), Nginx + Certbot, Azure Blob + Queues, nightly DB backup.

## v0.1.1: Review fixes + account deletion

- JSON 401 / 404 / 405, upload status fix (200 completed, 202 verifying), `Cache-Control: no-store` on downloads, cleanup of ended sessions, Caddy removed, cleaned error messages.
- **Account deletion:** 6-digit code by email (10 min, 5 attempts, 1-minute cooldown), 30-day grace period, login cancels it, hourly purge.
- **Maintenance endpoint:** `POST` / `DELETE /api/v1/admin/maintenance` with a single admin key.
- **Public pages** on `omcryfio.online` (static, Nginx): `/privacy`, `/terms`, `/delete-account`. Everything else returns 404.
- Swagger not public (Nginx 404).

---

## v0.2.0 + v0.2.1: Admin through the ERP

### How it works

1. The admin logs in to the ERP with a password and 2FA.
2. The ERP picks the key that matches the person's role.
3. The ERP calls `/api/v1/admin/**` on the backend, over a private Docker network.
4. The backend checks the key and its scopes, runs the action and writes the audit log.

Details:

- **People never talk to the backend directly.** The ERP handles people: login, 2FA, roles. The backend has no admin users, passwords or 2FA.
- **The backend trusts the ERP's keys.** It checks the key and its scopes, runs the action, writes the audit log. `X-Acting-User` (who clicked) is a label from the ERP: stored, not verified.
- **Same VPS for now.** The ERP is its own Docker Compose project with its own database. Only the backend and the ERP share a private Docker network. Postgres and Redis are not on it, so the ERP can never reach our database.
- **Admin API not on the internet:** Nginx returns 404 for `/api/v1/admin/`. The ERP calls `http://backend:8080` inside Docker.
- **ERP web access:** SSH tunnel at the start. If it ever gets a public URL: IP allowlist recommended.
- **2FA:** in the ERP (module), for every person.
- **If the ERP moves to another server later:** WireGuard tunnel, or mTLS + IP allowlist in Nginx. A key alone is not enough over the internet.
- **Data minimization:** account-level data only. Never file names, folders, contents or keys.

### Roles

Roles are defined in the ERP. The backend enforces them too: the ERP uses **one key per role** and picks the key from the logged-in person's role.

| Action | Owner | Admin |
|---|---|---|
| Search / view accounts | Yes | Yes |
| Suspend / reactivate | Yes | Yes |
| Log a user out everywhere | Yes | Yes |
| Stats | Yes | No |
| Audit log | Yes | No |
| Maintenance on/off | Yes | No |
| Registration mode / invite code | Yes | No |
| Manage ERP users and roles (ERP only) | Yes | No |
| Technical logs on the VPS (SSH) | Yes | No |

The audit log is Owner-only: it's how the owner checks what admins did.

### Keys and scopes

| Key | Used by | Scopes |
|---|---|---|
| `owner` | ERP, when an Owner is logged in | `ACCOUNTS_READ`, `ACCOUNTS_SUSPEND`, `STATS_READ`, `AUDIT_READ`, `OPS_MAINTENANCE`, `REGISTRATION_MANAGE` |
| `admin` | ERP, when an Admin is logged in | `ACCOUNTS_READ`, `ACCOUNTS_SUSPEND` |
| `ops` (optional) | Owner with `curl` from the VPS | `OPS_MAINTENANCE` |

- Only SHA-256 hashes in `.env.prod`. The ERP keeps the keys in its own settings.
- **Key rotation:** up to 2 hashes per key (old + new), so a key changes without downtime.
- **Headers:** `X-Admin-Key` (required), `X-Acting-User`, `X-Request-Id` (optional).
- A wrong key or a missing scope returns 403.
- **Rate limit:** own admin limit, ~120 requests/min (the ERP is one IP).
- **Maintenance never blocks the admin API** (already true).

### Logs

| Log | Written by | Seen by |
|---|---|---|
| **Audit log** (who changed what) | Backend, `audit_events` table | Owner, in the ERP |
| **ERP access log** (logins to the ERP) | ERP | Owner, in the ERP |
| **Technical logs** (errors, requests) | Backend container + Nginx | Owner, on the VPS |

**Why the audit log is in the backend:** it's written in the same transaction as the change, so it can't be skipped; it also records changes that don't come from the ERP (ops key, automatic suspension); and it survives an ERP change.

`audit_events`: key name, acting user, action, target account, result, details, request id, IP. Append-only, kept 12 months, no foreign key to accounts (survives the purge). Never keys, codes, tokens, SAS URLs or file names.

### v0.2.0: Foundation

**Progress:** keys and scopes, audit log, account list and detail, `whoami` and maintenance are merged into `release/v0.2.0`. Stats and the audit list are written but not merged into it yet. Registration settings are not started.

| Endpoint | Scope | What it does |
|---|---|---|
| `GET /admin/accounts` | `ACCOUNTS_READ` | Search by email / status, paged (max 100) |
| `GET /admin/accounts/{id}` | `ACCOUNTS_READ` | Status, quota, used storage, active sessions, last login, deletion dates |
| `GET /admin/stats` | `STATS_READ` | Users per status, new sign-ups (7/30 days), active users (7 days), total storage used |
| `GET /admin/audit-events` | `AUDIT_READ` | Filtered, paged audit log |
| `GET` / `POST` / `DELETE /admin/maintenance` | `OPS_MAINTENANCE` | Read state + message, on, off |
| `GET /admin/registration` | `REGISTRATION_MANAGE` | Current mode and invite code |
| `PUT /admin/registration/mode` | `REGISTRATION_MANAGE` | `OPEN` / `INVITE_ONLY` / `CLOSED` |
| `PUT /admin/registration/invite-code` | `REGISTRATION_MANAGE` | Change the code (generated if left empty) |
| `GET /admin/whoami` | any valid key | Key name and scopes (ERP connection test) |

Also:
- `accounts.last_login_at`, set when SRP login succeeds.
- Registration settings move from `.env` to the database (`.env` seeds the first value). Invite code stored readable (shared entry code). Checked only at the first registration step, so someone mid-registration finishes normally after a change.
- Account list: one grouped query for used storage, not one per row.

### v0.2.1: Actions

| Endpoint | Scope | What it does |
|---|---|---|
| `POST /admin/accounts/{id}/suspension` `{ reason }` | `ACCOUNTS_SUSPEND` | See rules below |
| `DELETE /admin/accounts/{id}/suspension` | `ACCOUNTS_SUSPEND` | Reactivate, or remove the "suspend if reactivated" mark |
| `DELETE /admin/accounts/{id}/sessions` | `ACCOUNTS_SUSPEND` | Log out everywhere without suspending |

### Account rules (decided)

| Current state | Suspend | Result |
|---|---|---|
| `ACTIVE` | Yes | `SUSPENDED`, sessions revoked, uploads in progress cancelled, audited |
| `DELETION_PENDING` | Deferred | Marked "suspend if reactivated", 202, audited |
| `SUSPENDED` | No | 409 |
| `PENDING_REGISTRATION` | No | 409 |

- **Suspension is instant:** every request checks the account status. Only file links already issued stay valid until they expire.
- **Suspend if reactivated:** if nobody logs in, the account is purged on the planned date. If someone logs in within the 30 days, the deletion is cancelled, the account becomes `SUSPENDED`, no session is created, and it is audited as `SYSTEM`.
- **Clear login error:** after the password is proven, a suspended account gets `ACCOUNT_SUSPENDED` ("Your account is suspended. Contact support.") instead of "wrong password".
- **Suspended user wants deletion:** contacts support. Proposed: the deletion request/confirm flow also accepts suspended accounts, so the email procedure works (GDPR: answer within one month).

### Tracks

1. **Backend:** everything above.
2. **ERP:** Dolibarr, in the [om-cryfio-admin](https://github.com/OM-SOLUTION/om-cryfio-admin) repository. Check VPS RAM, install it, Owner and Admin roles with 2FA, add its DB to the nightly backup, build the screens.
3. **Mobile app:** show "account suspended, contact support" and "registrations closed".

**Order:**

1. Admin API contract (endpoints, JSON, errors, retry rules)
2. Backend v0.2.0 and the ERP install, at the same time
3. ERP screens
4. Backend v0.2.1 and app changes
5. Privacy policy update
6. Deploy

**Definition of done:** an Owner and an Admin log in to the ERP with 2FA. The Admin searches, suspends and reactivates accounts, and can't open stats, audit or settings. The Owner sees stats and the audit log, turns maintenance on/off and changes registration mode and code. Every action is in the audit log with the person's name.

### Operations (no code)

- Nginx now: `location ^~ /api/v1/admin/ { return 404; }` in the `api.omcryfio.online` 443 block.
- External uptime checker on `https://api.omcryfio.online/api/v1/status`.
- Privacy policy and terms: admin actions recorded and kept 12 months, accounts can be suspended, internal back-office tool used for support.
- Verify "logs 14 days" and "backups 7 days" on the VPS.
- Short ops notes: rotating keys, handling requests by email, restoring a backup.

### Not in this phase

- Quota endpoint and plans (everyone stays at 5 GiB), quota warning, ERP customer linking.
- Admin deletion endpoint, multiple invite codes.
- `/admin/system` health endpoint, system events in the audit log.

### Still open

1. Shorten download links from 15 to 5 minutes?
2. Suspended accounts allowed in the deletion flow: confirm.
3. Split v0.2.0 / v0.2.1: confirm.

---

## v0.3.0: Account lifecycle

- Password change (re-encrypt key backup, new SRP verifier, other sessions revoked).
- Account recovery without breaking E2E (e.g. recovery key saved at registration).
- No email enumeration on registration.
- Folder deletion to the recycle bin.

## v0.4.0: Sharing

- Share files and folders (file key encrypted for the recipient), read or read+edit, manage and revoke.
- "Shared with me", ownership transfer, notifications.

## v0.5.0: File versions

- New versions, list, download, restore. Keep the last N. Decide if old versions count toward the quota.

## v0.6.0: Organize

- Search by name, filters, sorting, favorites, copy.

## v1.0.0: Stable release

- Offsite DB backups to a private Azure container.
- Plans and quota from the ERP (quota endpoint, quota warning, customer linking).
- Monitoring: `/admin/system`, system events in the audit log, Prometheus + Grafana.
- Rate limits on authenticated endpoints.
- mTLS or WireGuard if the ERP leaves the VPS.
- Final decisions: refresh token lifetime, recycle bin vs quota, verification retry policy.
- Security review, load test.

---

## Code vs requirements (SRS rev 0.8)

| Topic | SRS says | Code / reality |
|---|---|---|
| Hosting | k3s, NetworkPolicy, Traefik | Docker Compose, Nginx + Certbot |
| Object storage | Garage + S3 replica | Azure Blob + Azure Function |
| Admin API auth | mTLS | Role keys with scopes, private Docker network, Nginx block |
| Deletion grace | 7 days | 30 days |
| Refresh token | 30 days | 6 hours |
| Email | Amazon SES | Resend |
| Invite codes | not specified | One code, managed from the ERP |
| Quota warning | 90% | Later, with plans |