# OM-Cryfio Backend

**The REST API behind OM-Cryfio, an end-to-end encrypted file storage service.**

Files are encrypted on the user's device before they are uploaded. This backend handles accounts, sessions, folders and storage links. It never receives a password, an unencrypted private key or the contents of a file.

[Security model](#security-model) · [Architecture](#architecture) · [Quick start](#quick-start) · [Configuration](#configuration) · [API](#api) · [Testing](#testing) · [Deployment](#deployment) · [Contributing](#contributing)

**Related repositories:** [om-cryfio-mobile](https://github.com/OM-SOLUTION/om-cryfio-mobile) (Android app) and [om-cryfio-admin](https://github.com/OM-SOLUTION/om-cryfio-admin) (administration platform).

## Features

- **Registration** with email verification and an optional invite code
- **Password login without sending the password**, using SRP-6a
- **Device-bound sessions** that users can list and revoke
- **Encrypted uploads and downloads** sent directly to Azure Blob Storage, up to 2 GiB per file
- **Integrity checks** on every upload before the file becomes available
- **Folders**, rename, move and a 7-day recycle bin for files
- **Storage quota**, 5 GiB per account by default
- **Account deletion** with a 30-day grace period
- **Maintenance mode**, switched on and off with an admin key
- **Rate limits** on public endpoints

Sharing, file versions and search are not available yet. See the [roadmap](docs/ROADMAP.md).

## Security model

| Data | What the server has |
|---|---|
| Password | Never sent. The server stores an SRP verifier. |
| Private key | A backup encrypted on the device, which the server cannot open. |
| File contents | Ciphertext only, stored in Azure Blob Storage. |
| File keys | Encrypted for the account that owns the file. |
| **File and folder names, file sizes** | **Readable by the server.** |
| Email, name, username, device names | Readable by the server. |

How accounts and sessions are protected:

- **Login:** SRP-6a proves the password without revealing it. Unknown emails get realistic fake data, so the login does not reveal which accounts exist.
- **Sessions:** each session is tied to a P-256 key held by the device. Logging in and refreshing both need a signature from that key.
- **Tokens:** access tokens last 15 minutes. Refresh tokens are replaced on each use, and a session ends after 6 hours. Reusing an old refresh token revokes the session, after a 30-second allowance for retries.
- **Revocation:** every request checks that the session and account are still active, so revoking a session takes effect at once.
- **Storage links:** uploads and downloads use links that expire after 15 minutes.

## Architecture

```mermaid
flowchart LR
    App["Mobile app<br/>encrypts and decrypts"]
    API["Backend API<br/>Spring Boot"]
    PG[("PostgreSQL<br/>accounts, sessions,<br/>file metadata")]
    Redis[("Redis<br/>login challenges, codes,<br/>rate limits")]
    Blob[("Azure Blob Storage<br/>encrypted files")]
    Queue[["Azure Queue Storage"]]
    Fn["azure-verifier<br/>Azure Function"]

    App -->|JSON over HTTPS| API
    App <-->|encrypted bytes| Blob
    API --> PG
    API --> Redis
    API <--> Queue
    Queue <--> Fn
    Fn -->|reads and hashes| Blob
```

File bytes never pass through the API. An upload works like this:

```mermaid
sequenceDiagram
    participant App
    participant API
    participant Blob as Azure Blob
    participant Fn as Azure Function

    App->>API: Start upload (size, SHA-256, encrypted file key)
    API-->>App: Temporary upload link
    App->>Blob: Upload encrypted blocks
    App->>API: Complete upload
    API->>API: Check the size, mark as VERIFYING
    API-->>App: 202 Accepted
    API->>Fn: Verification request (queue)
    Fn->>Blob: Read and hash the file
    Fn-->>API: Result (queue)
    API->>API: Mark as ACTIVE if ETag, size and SHA-256 match
    App->>API: Check the upload status
```

A file can be browsed and downloaded only once it is `ACTIVE`. Abandoned and failed uploads are cleaned up in the background.

### Tech stack

| Area | Technology |
|---|---|
| Language and framework | Java 21, Spring Boot 4.1, Spring Security, Maven |
| Data | PostgreSQL 17 with Flyway migrations, Redis 7.4 |
| File storage | Azure Blob Storage, Azure Queue Storage, Azure Functions |
| Email | Resend |
| API documentation | springdoc OpenAPI with Swagger UI |

## Quick start

You need **JDK 21** and **Docker** with Compose. Maven is included through the wrapper.

**1. Clone the repository and create your `.env` file**

```bash
git clone https://github.com/OM-SOLUTION/om-cryfio-backend.git
cd om-cryfio-backend
cp .env.example .env
```

**2. Fill in the secrets**

In `.env`, set `DB_PASSWORD` to any password, then generate one value for `AUTH_JWT_SECRET` and another for `AUTH_FAKE_SALT_SECRET`.

Linux or macOS:

```bash
openssl rand -base64 32 | tr '+/' '-_' | tr -d '='
```

Windows PowerShell:

```powershell
$b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b).TrimEnd('=').Replace('+','-').Replace('/','_')
```

**3. Start PostgreSQL and Redis**

```bash
docker compose up -d
```

**4. Run the backend with the `dev` profile**

Linux or macOS:

```bash
sh mvnw spring-boot:run -Dspring-boot.run.profiles=dev
```

Windows PowerShell:

```powershell
.\mvnw.cmd spring-boot:run "-Dspring-boot.run.profiles=dev"
```

**5. Check that it works**

Open <http://localhost:8080/api/v1/status> or the API documentation at <http://localhost:8080/swagger-ui.html>.

In development, verification codes are written to the application log instead of being emailed, and no invite code is needed.

### Azure access

Uploads, downloads and file verification need Azure. The `dev` profile uses the team's development storage account, so sign in with `az login` using an account that has access, or set the `AZURE_*` variables to your own storage account.

Without Azure access, everything else still works. Turn off the verification job to avoid repeated Azure sign-in errors in the log:

```bash
sh mvnw spring-boot:run -Dspring-boot.run.profiles=dev -Dspring-boot.run.arguments=--omcryfio.verification.scheduler-enabled=false
```

On Windows, use `.\mvnw.cmd` and put each `-D` option in double quotes.

## Configuration

The `dev` profile reads these from `.env`. In production they come from `.env.prod`; see [`.env.prod.example`](.env.prod.example).

| Variable | Required | Purpose |
|---|---|---|
| `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD` | Yes | PostgreSQL database and login |
| `DB_HOST`, `DB_HOST_PORT` | Dev | PostgreSQL address, `localhost:5433` in the example |
| `REDIS_HOST`, `REDIS_PORT` | Dev | Redis address, `localhost:6379` in the example |
| `REDIS_PASSWORD` | Production | Redis password |
| `AUTH_JWT_SECRET` | Yes | Signs access tokens. Must be 32 bytes in Base64URL. |
| `AUTH_FAKE_SALT_SECRET` | Yes | Generates the fake login data for unknown emails |
| `AZURE_BLOB_ENDPOINT`, `AZURE_BLOB_CONTAINER`, `AZURE_QUEUE_ENDPOINT` | For files | Azure storage locations |
| `AZURE_STORAGE_ACCOUNT_NAME`, `AZURE_STORAGE_ACCOUNT_KEY` | Production | Azure storage login |
| `RESEND_ENABLED`, `RESEND_API_KEY` | For email | Sends email through Resend. Always on in production. |
| `REGISTRATION_INVITE_ONLY`, `REGISTRATION_INVITE_CODE` | No | Restricts registration. Always on in production. |
| `ADMIN_API_KEY` | No | Admin key, at least 32 characters. Without it, the admin endpoints are disabled. |

## API

All endpoints are under `/api/v1`. Swagger UI lists every request and response.

| Path | Purpose | Access |
|---|---|---|
| `/status` | Maintenance status | Public |
| `/registrations` | Create and verify an account | Public |
| `/auth` | Login and token refresh | Public |
| `/account-deletion` | Request and confirm account deletion | Public |
| `/account` | Profile, encryption material and sessions | User |
| `/folders`, `/resources` | Create folders, browse, rename and move | User |
| `/uploads` | Start, track and complete uploads | User |
| `/files` | Downloads and the recycle bin | User |
| `/admin` | Maintenance mode on and off | Admin key |

User endpoints need an `Authorization: Bearer <access token>` header. Admin endpoints need an `X-Admin-Key` header.

Every endpoint returns the same structure:

```json
{
  "timestamp": "2026-01-01T12:00:00Z",
  "success": false,
  "status": 404,
  "code": "RESOURCE_NOT_FOUND",
  "message": "Folder was not found",
  "errors": []
}
```

Successful responses put their result in `data`. Clients should rely on `code`, not on `message`.

## Testing

Linux or macOS:

```bash
sh mvnw test "-Dtest=*Test"
```

Windows PowerShell:

```powershell
.\mvnw.cmd test "-Dtest=*Test"
```

These are unit tests and need no database, Redis or Azure access. They do not cover SQL queries, migrations, Redis scripts or Azure calls, so check changes to those against real services.

## Project structure

```text
src/main/java/com/omcryfio/
├── account/          Registration, profiles and account deletion
├── authentication/   SRP login, sessions and tokens
├── common/           Response format and error handling
├── config/           Spring, security and Azure configuration
├── mail/             Email sending
├── maintenance/      Maintenance mode and status
├── resource/         Folders, files, uploads and recycle bin
├── security/         Rate limits and admin keys
└── storage/          Azure Blob Storage
src/main/resources/db/migration/   Flyway migrations
azure-verifier/                    Azure Function that verifies uploads (separate Maven project)
docs/ROADMAP.md                    Roadmap and version plans
```

## Deployment

Create `.env.prod` from [`.env.prod.example`](.env.prod.example), then run:

```bash
docker compose --env-file .env.prod -f compose.prod.yaml up -d --build
```

This starts the backend, PostgreSQL and Redis. The API listens only on `127.0.0.1:8080`, so it needs an HTTPS reverse proxy in front of it. Database migrations run at startup. The Azure Function in `azure-verifier/` is deployed separately.

## Contributing

1. Create a feature branch from the current `release/vX.Y.Z` branch.
2. Add tests and make sure the unit tests pass.
3. Open a pull request into the release branch. The release branch is merged into `main` and tagged when the version is ready.

Keep in mind:

- **Database changes** need a new Flyway migration. Never edit one that has already been applied.
- **New public endpoints** must be added to the allowlist in `SecurityConfig`, and need a rate limit.
- **Secrets** stay in `.env` files, which Git ignores.
