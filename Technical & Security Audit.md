**I would not launch this backend to production yet.** The main blockers are incomplete registration recovery, missing production email delivery, unrestricted public authentication endpoints, and storage paths that can leave unaccounted objects or exhaust resources.

Your example is correct: an account can become stuck during registration. There are actually several ways that can happen, described below.

This is a **static audit of the backend repository**. I excluded the missing test suite as requested. I did not run the application, inspect a frontend, examine a deployed environment, or perform penetration testing, so deployment protections and client behavior may already exist outside this repository. Severity reflects the impact if the backend is exposed as its code and included configuration suggest.

## Priority 1 — Fix before production

### 1. Incomplete registrations can permanently reserve an email and username

**Where:** [RegistrationService.java](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/src/main/java/com/cryfio/account/registration/application/RegistrationService.java:42>), [RegistrationTokenService.java](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/src/main/java/com/cryfio/account/registration/application/RegistrationTokenService.java:18>)

**What happens:**

- Registration creates the account immediately and reserves its email and optional username.
- If the user abandons registration before email verification, there is no pending-account expiration or cleanup.
- The user can resend a verification code only if they still know the account ID.
- Once email is verified, the registration token expires after 30 minutes. If it expires, Redis loses the token, or the response containing it is lost, verification cannot be repeated and resend is rejected because the email is already marked verified.
- Creating a new account with the same email is rejected.

An attacker can also start registrations with other people’s email addresses or desired usernames, causing those details to remain reserved.

**Changes to make:**

1. Add a recovery endpoint that accepts an email and sends a fresh verification challenge for a pending registration. Return the same generic response whether or not an account exists.
2. After the person proves control of the email again, issue a new short-lived registration token. Do not reissue it solely because someone knows an email address or account ID.
3. Add an expiration policy and cleanup job for abandoned pending accounts. Choose a retention period such as 24–72 hours according to your product needs.
4. Protect recovery, resend, and cleanup against concurrent requests using database locks and status checks.
5. Avoid permanently reserving a username for an unverified account. Decide when reservation becomes final, and handle collisions during completion.

This is the first change I would make.

### 2. There is no production verification-email implementation

**Where:** [ConsoleVerificationCodeSender.java](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/src/main/java/com/cryfio/account/registration/infrastructure/ConsoleVerificationCodeSender.java:12>)

The only `VerificationCodeSender` implementation I found is active in the `dev` and `test` profiles and logs the verification code. With a production profile and no other implementation, Spring will lack the required sender bean. Running the development profile in production would expose verification codes in logs.

**Changes to make:**

- Implement a production sender using your chosen email provider.
- Keep the console sender restricted to development and test.
- Configure sender identity, delivery timeouts, retry handling, and monitoring for failed messages.
- Do not log verification codes or registration tokens.

### 3. Registration messages are sent before the database transaction commits

**Where:** [RegistrationService.java](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/src/main/java/com/cryfio/account/registration/application/RegistrationService.java:67>)

Both initial registration and resend call the sender inside a database transaction. Once a real sender is added, an email can be delivered even if the database transaction later rolls back. The user could then receive a code that cannot work. A slow email provider also keeps the database transaction open.

**Changes to make:**

- Save the verification state and a delivery request together in PostgreSQL.
- Process the delivery request after commit using a durable outbox or job queue, with retries and an expiration check.
- Ensure retries do not send a superseded code as though it were current.

### 4. Public authentication and registration endpoints have no visible rate limits

**Where:** [SecurityConfig.java](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/src/main/java/com/cryfio/config/SecurityConfig.java>), [SrpAuthenticationService.java](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/src/main/java/com/cryfio/authentication/SrpAuthenticationService.java:44>)

I found no application-level rate limiting for registration, SRP login, refresh, or verification requests. Every SRP start performs expensive cryptographic work and stores a challenge in Redis. Attackers could repeatedly attempt logins or exhaust CPU, Redis, email capacity, or database connections.

The verification-code flow has a five-attempt limit per issued code and a resend cooldown, which helps, but it does not replace wider abuse controls.

**Changes to make:**

- Apply distributed rate limits at the edge and/or application for registration, verification, resend, SRP start and finish, and refresh.
- Use a combination of source and normalized-account identifiers; do not depend exclusively on IP addresses.
- Limit concurrent expensive SRP operations and cap Redis memory and challenge creation.
- Add monitoring and alerts for repeated failures. Avoid account-lockout rules that let an attacker permanently lock out a victim.
- Bound request size before JSON parsing, and bound individual fields such as SRP values, challenge IDs, refresh tokens, encrypted backups, and envelopes.

If a gateway already provides these controls, verify its actual configuration before launch.

### 5. Presigned upload URLs do not visibly enforce the reserved upload size

**Where:** [GarageUploadUrlService.java](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/src/main/java/com/cryfio/storage/GarageUploadUrlService.java:143>), [UploadService.java](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/src/main/java/com/cryfio/resource/services/UploadService.java:40>)

The quota check reserves the client-declared `encryptedSizeBytes`. The presigned PUT and multipart requests shown in the code do not include a content-length restriction. The backend verifies the final object size at completion, but by then data has already reached storage.

A user with valid upload URLs may therefore be able to upload more temporary data than was reserved, subject to Garage and infrastructure limits. The size returned to the client is an instruction, not by itself a storage-side enforcement.

**Changes to make:**

- Verify exactly what Garage enforces for signed PUTs and multipart parts.
- Enforce per-object and per-part sizes at the storage or upload gateway where possible. If direct storage uploads cannot enforce your required limits, use a controlled upload proxy or another supported mechanism.
- Limit concurrent uploads and total temporary storage per account.
- Monitor actual storage use independently of database quota.
- Put an explicit upper bound on `encryptedSizeBytes` and `chunkCount` consistent with the file format and product limits.

### 6. Temporary objects can survive successful uploads and are not reliably reconciled

**Where:** [UploadService.java](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/src/main/java/com/cryfio/resource/services/UploadService.java:121>)

After a successful upload, the backend changes the database record to point to the verified object and tries to delete the temporary object in an `afterCommit` callback. If the process stops or deletion fails, the code logs a warning but does not persist a retry request. The cleanup job looks for pending or cleanup-pending versions, so it does not recover this successful-upload case.

There is also a window where a still-valid single-part presigned PUT URL could recreate the temporary object after deletion.

**Impact:** storage costs can grow while the database quota does not account for those orphaned objects.

**Changes to make:**

- Persist temporary-object cleanup work and retry it after successful activation.
- Keep the temporary key and expiry available until cleanup is confirmed.
- Add storage lifecycle rules or a reconciliation job for temporary objects and abandoned multipart uploads. Use separate, clearly defined temporary and final prefixes so the cleanup policy cannot delete active files.
- Delay final cleanup until the last issued upload URL has expired, or otherwise account for possible late writes.

### 7. Cleanup is disabled by default

**Where:** [application.yaml](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/src/main/resources/application.yaml:17>), [UploadCleanupService.java](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/src/main/java/com/cryfio/resource/services/UploadCleanupService.java:30>)

The cleanup implementation exists, but the scheduler is disabled in the default configuration. Without a separately configured scheduler or job, abandoned uploads remain pending and continue to reserve quota.

**Changes to make:**

- Explicitly enable the scheduler in the production configuration **or** deploy a reliable external job that invokes the cleanup workflow.
- Monitor the age and count of `PENDING_UPLOAD` and `CLEANUP_PENDING` records, cleanup failures, and actual Garage usage.
- Decide how to remove or retain `CLEANED` metadata records; the current cleanup changes status but does not remove the associated resource rows.
- Review old migrated records separately: cleanup intentionally requires `upload_url_expiry_tracked = true`, so excluded legacy records need an explicit policy.

### 8. Upload verification holds a database transaction while processing the entire file

**Where:** [UploadService.java](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/src/main/java/com/cryfio/resource/services/UploadService.java:102>), [GarageUploadUrlService.java](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/src/main/java/com/cryfio/storage/GarageUploadUrlService.java:210>)

Completion locks the file-version row, copies the object, then streams the entire ciphertext through the backend to calculate SHA-256—all within the transaction. Multiple large uploads or a slow Garage instance can tie up request threads, database connections, and locks for a long time.

**Changes to make:**

- Introduce a durable `VERIFYING` state or job.
- Use a short transaction to claim verification, perform storage operations outside the database transaction, then use another short transaction to activate the verified object.
- Make the workflow recoverable after a crash, and define idempotent retry behavior.
- Set explicit timeouts and limits on concurrent verification work.

### 9. Upload completion and refresh are difficult to recover after lost responses

**Where:** [UploadService.java](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/src/main/java/com/cryfio/resource/services/UploadService.java:102>), [SessionRefreshService.java](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/src/main/java/com/cryfio/authentication/session/SessionRefreshService.java:24>)

Two examples:

- If upload completion succeeds but the response is lost, retrying completion returns a conflict because the upload is already active. There is no obvious upload-status endpoint to tell the client what happened.
- If refresh-token rotation commits but its response is lost, the client holds an invalid old refresh token and cannot recover the new one. Concurrent refresh requests can produce a similar user experience.

**Changes to make:**

- Add an authorized upload-status endpoint and make completion retries return the existing result when the same upload was already completed.
- Have the client coordinate refresh so only one refresh runs per session at a time.
- Decide whether losing a refresh response should require login or whether you want a carefully designed retry mechanism. Any retry grace period must account for refresh-token theft and replay; do not simply allow the old token indefinitely.

### 10. Production deployment, backup, and restore are not defined in this repository

**Where:** [compose.yaml](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/compose.yaml), [Dockerfile](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/Dockerfile)

The provided Compose file looks like a local setup: single-node Garage, local volumes, and services bound to localhost. I did not find a production profile, production email provider, backup/restore procedure, or infrastructure configuration for TLS, monitoring, and disaster recovery.

This does not prove those do not exist elsewhere. It does mean they cannot be verified from this repository.

**Changes to make before launch:**

- Define production configuration and secret management separately from `dev` and `test`.
- Use HTTPS for the API and for client-facing presigned storage URLs.
- Restrict database, Redis, and Garage access to trusted network paths. Use appropriate encryption and authentication for your actual deployment.
- Back up **both PostgreSQL and Garage**, document how they are restored together, and practice restoration before accepting important files.
- Configure alerts for disk capacity, failed uploads, cleanup backlog, database health, Redis availability, and backup failures.
- Establish least-privilege storage credentials and a rotation procedure.
- Review the runtime container and run it as a non-root user where your deployment supports it.

## Priority 2 — Important product and security gaps

### 11. No password change or account recovery flow

I found no password-change, password-reset, recovery-key, or account-recovery endpoint. In an encrypted storage product, authentication recovery and file-key recovery are separate problems: proving control of an email does not automatically recover a private key encrypted under a forgotten password.

**Changes to make:**

- Decide and document what happens if a user forgets their password.
- If users should recover encrypted files, design a client-side recovery-key or equivalent mechanism before launch.
- Design password changes to update both the SRP verifier and the encrypted private-key backup consistently, without sending plaintext passwords or keys to the server.
- If recovery is intentionally impossible, communicate this clearly during registration.

Do not add an email-only reset that gives an attacker a false impression that old encrypted data remains recoverable.

### 12. No account or file deletion workflow

The account model contains deletion-related states, but I found no user-facing file deletion, folder deletion, account deletion, or storage-purge implementation.

**Impact:** users cannot reclaim active-file quota through the current API or remove their account and stored data through the application.

**Changes to make:**

- Implement file deletion with durable object deletion and retries.
- Define recursive folder deletion and how it interacts with concurrent uploads.
- Implement account deletion as a stateful process that revokes sessions, prevents new work, deletes object storage data, and then removes or anonymizes database records according to your retention policy.
- Account for existing presigned URLs until they expire.

### 13. Session revocation does not revoke already-issued storage URLs

**Where:** [DownloadService.java](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/src/main/java/com/cryfio/resource/services/DownloadService.java>), [GarageUploadUrlService.java](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/src/main/java/com/cryfio/storage/GarageUploadUrlService.java:27>)

Storage URLs remain usable until their own expiration even after the application session is revoked. The code currently signs them for approximately 15 minutes.

**Changes to make:**

- Treat presigned URLs as bearer credentials: require HTTPS, avoid logging them, and return `Cache-Control: no-store` on responses containing them.
- Decide whether a 15-minute residual access window is acceptable.
- If immediate download revocation is a requirement, use an authorization layer that can check access on each download rather than relying solely on a previously issued direct URL.

### 14. Authentication responses need consistent sensitive-data handling

The profile and encryption-material endpoints use `Cache-Control: no-store`, and refreshed upload URLs do too. I did not find equivalent explicit handling on every response containing access tokens, refresh tokens, registration tokens, or presigned URLs.

**Changes to make:**

- Add `Cache-Control: no-store` consistently to sensitive responses, including login, refresh, registration-token issuance, initial upload, and download preparation.
- Ensure reverse proxies, application logs, error reporting, and analytics do not record authorization headers, tokens, verification codes, or complete presigned URLs.
- Define secure client storage for tokens and private keys according to the client platform.

### 15. Email enumeration is possible through registration responses

**Where:** [RegistrationService.java](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/src/main/java/com/cryfio/account/registration/application/RegistrationService.java:44>)

The registration endpoint explicitly returns an `EMAIL_ALREADY_REGISTERED` error when the email exists. The fake-salt behavior in SRP does not prevent enumeration through this separate endpoint.

**Changes to make:**

- Decide whether revealing account existence is acceptable for your product.
- If not, use generic registration and recovery responses and rely on email to communicate the next step.
- Combine this with rate limiting; generic messages alone do not eliminate all enumeration signals.

### 16. The cryptographic contract needs to be specified and independently reviewed

**Where:** [UploadEncryptionMaterialRequest.java](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/src/main/java/com/cryfio/account/registration/dto/UploadEncryptionMaterialRequest.java), [SrpAuthenticationService.java](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/src/main/java/com/cryfio/authentication/SrpAuthenticationService.java>)

The backend stores client-generated keys, backup metadata, and SRP verifiers. It checks formats and selected parameters, but cannot establish from those fields alone that the private-key backup is decryptable, the public and private keys correspond, the file key is wrapped correctly, or the client uses the intended password derivation.

The manual registration helper generates placeholder encryption material and creates the SRP verifier from the raw supplied password while labeling the KDF parameters as Argon2id. That is useful as a development helper, but it must not become the production client’s cryptographic specification.

**Changes to make:**

- Write a versioned protocol specification covering password derivation, SRP inputs and proofs, key generation, key wrapping, backup encryption, chunk format, and decryption.
- Ensure the client validates the server’s SRP proof before trusting the session.
- Have a security specialist review the complete client–server design, especially the relationship between authentication and encryption key derivation.
- Clearly label or restrict development payload generators so their placeholder material cannot be mistaken for production encryption.

### 17. Refresh-token replay and session activity need explicit policies

**Where:** [SessionRefreshService.java](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/src/main/java/com/cryfio/authentication/session/SessionRefreshService.java>), [AccountSession.java](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/src/main/java/com/cryfio/account/domain/AccountSession.java:125>)

Refresh tokens rotate, but once an old token is replaced, the current lookup cannot identify it as a previously used token belonging to a particular session. A stolen old token therefore does not visibly trigger session-family revocation. Also, `lastActivityAt` is updated on entity updates, such as rotation, rather than on every authenticated request; the name could be misleading in the session UI.

**Changes to make:**

- Define whether refresh-token reuse detection is required, and if so retain enough securely stored token-family history to identify replay and revoke the affected session.
- Make the client serialize refresh requests.
- Either update activity with a controlled write frequency or rename/document the field to reflect what it actually records.
- Schedule retention cleanup for expired and revoked session records.

### 18. Browser integration and CORS need deployment-specific configuration

I did not find a CORS configuration in the backend. If the frontend and API use different origins, browser requests may require one; direct browser uploads to Garage also need appropriate storage CORS settings.

**Changes to make:**

- Configure explicit allowed frontend origins and the minimum methods and headers needed.
- Configure Garage CORS for direct uploads/downloads and expose multipart response headers needed by the client, such as ETags, if required by the chosen flow.
- Do not use permissive wildcard settings for authenticated browser traffic without understanding the implications.

This is conditional on the frontend’s deployment model.

### 19. Resource naming and pagination behavior need product decisions

The schema does not enforce unique names within a folder, so duplicate file and folder names are possible. Browsing uses offset-style pagination while resources can be created, moved, or renamed, which can cause items to shift between pages during concurrent changes.

**Changes to make:**

- Decide whether duplicate names are allowed. If not, enforce the rule with appropriate database constraints that also handle root folders and concurrency.
- Define how names are normalized and displayed across clients.
- For large or frequently changing folders, consider cursor-based pagination with stable ordering.

## What I would do first

| Order | Work |
|---|---|
| 1 | Fix pending-registration recovery and expiration; add the real email sender. |
| 2 | Add rate limits, request-size limits, and production secret/TLS/network configuration. |
| 3 | Enforce actual upload limits and implement reliable cleanup/reconciliation for temporary storage. |
| 4 | Move upload verification out of long database transactions and add retry/status handling. |
| 5 | Define recovery, deletion, backups, restore procedures, and the encryption protocol. |
| 6 | Address session replay policy, sensitive-response caching, browser CORS, and remaining product decisions. |

The existing [Technical & Security Audit.md](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/Technical & Security Audit.md>) is older than the current code in several areas, so its findings should not be applied without rechecking them.

No files were changed. This audit identifies changes and their intended behavior; the exact implementation will depend on choices such as your email provider, deployment platform, frontend, and desired recovery policy.

























You’re right. I was treating this like a system with deployed data, even though you explained that this is the first development environment and the database is empty. We’ll use **Azure only**, with no Garage compatibility layer or storage-provider field. We’ll remove Garage after its code paths have been replaced.

I reviewed the current code, the migrations, the storage configuration, and the upload requirements. Here is the complete plan.

### What the code does today

The project is currently halfway through the switch:

| Area | Current code |
|---|---|
| Upload initialization and completion | Still uses Garage and S3 multipart operations |
| Upload verification | Still copies the file in Garage and reads it through the backend |
| Upload cleanup | Still deletes from Garage |
| Download links | Already changed to Azure |
| Recycle-bin storage deletion | Already changed to Azure |
| Azure verification jobs | Database model and claim/result methods exist, but nothing calls the Azure Function |
| Upload status endpoint | Exists, but the current upload flow doesn’t yet use the new verification process |

The main class that needs replacement is [UploadService.java](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/src/main/java/com/omcryfio/resource/services/UploadService.java>). The existing Azure helper is [AzureBlobStorageService.java](<C:/Users/mossa/Desktop/Study/GL/The project/om-cryfio-backend/src/main/java/com/omcryfio/storage/AzureBlobStorageService.java>).

### One issue I found in my earlier guidance

I recommended Azure SDK BOM `1.2.19`. I checked the actual dependency it installed: it uses **`azure-storage-blob` 12.25.1**, whose supported Azure service versions go only through **2023-11-03**.

That is too old for the create-only **block upload** behavior we planned. Microsoft says create permission for block upload and block-list commit requires service version **2026-04-06 or later**. We must update the SDK and ensure both the SAS and upload requests use a compatible version before relying on that behavior. [Microsoft’s service-version notes](https://learn.microsoft.com/en-us/rest/api/storageservices/version-2026-04-06).

### The flow we will implement

```text
1. Phone encrypts the file and calculates its SHA-256
2. Phone → backend: request upload with size and hash
3. Backend → phone: create-only Azure upload link
4. Phone → Azure: upload encrypted blocks and commit the blob
5. Phone → backend: upload finished
6. Backend → Azure: check blob size and ETag
7. Backend → Azure Function: request SHA-256 verification
8. Function → Azure: read encrypted blob and calculate SHA-256
9. Function → backend: return the verification result
10. Backend: activate the file only if the checks succeed
```

The backend exchanges metadata and verification results, but it **does not receive the encrypted file bytes**. The Azure Function reads the encrypted bytes inside Azure and does not save another file copy.

### Detailed work plan

**1. Finish Azure configuration and SDK compatibility**

- Update the Azure SDK to a version that supports the required service version.
- Configure the Azure client and SAS generation consistently.
- Keep Entra authentication: your Azure CLI identity for local development and a managed identity for the hosted Function.
- The current Azure classes are restricted to the `dev` profile. We need to adjust configuration when we define the hosted environment.

**2. Replace upload initialization**

In `UploadService` and its DTOs:

- Keep the existing account ownership and quota checks.
- Keep the current **5 GiB account quota**. The current request DTO also limits the original file size to **2 GiB**.
- Store the declared encrypted size, SHA-256, and encrypted key envelope.
- Create a unique Azure blob name and return one create-only SAS for that blob.
- Define the Azure block-upload information the phone needs. The existing response returns **S3-specific part URLs**, so it must change.
- Continue tracking the latest SAS expiry when a link is renewed.

Azure SAS cannot enforce our chosen maximum upload size during transfer. We’ll check the actual size after upload, as agreed.

**3. Replace upload completion**

The current completion method copies the Garage object and reads it through the backend. We’ll replace that entire section:

- The phone finishes committing its Azure blocks.
- The backend reads the blob’s **size and ETag**, not its bytes.
- It rejects a size mismatch.
- For a valid size, it changes the file from `PENDING_UPLOAD` to `VERIFYING` and creates the verification job in the same database transaction.
- The API returns **verification in progress**, rather than claiming the file is already active.
- Repeated completion requests return the existing state where appropriate.

The status endpoint already exists; we’ll connect it to this actual flow.

**4. Complete the Azure Function verification**

We’ll create a separate Azure Function that:

- Receives a request from the backend for a specific verification job.
- Reads only the intended encrypted blob, using the expected ETag.
- Streams the bytes through SHA-256 without saving another blob.
- Returns the calculated hash and blob identity.
- Uses an Azure identity with permission to read the necessary blobs.

The backend must authenticate communication with the function. A claim token prevents an old attempt from completing a newer job, but **the claim token alone is not authentication**.

The job code we already wrote provides a starting point, but we still need the worker that dispatches jobs, handles timeouts, retries failures, and processes results.

**5. Finish failure and cleanup behavior**

This is the part that needs to change most carefully:

- A hash or size mismatch must keep the file unavailable and create Azure cleanup work.
- Abandoned uploads must also use **Azure**, not the current S3 multipart-abort logic.
- Cleanup must preserve enough information to retry a failed Azure deletion.
- We must account for a create-only SAS that remains valid after a blob is deleted, and for uploads that began before expiration. We should not claim one deletion immediately solves every in-flight case.
- Azure has uncommitted blocks; its behavior differs from Garage multipart uploads and must be handled accordingly.

The current result handler marks the verification job `FAILED`, but the file remains `VERIFYING` and isn’t yet sent to Azure cleanup. We’ll complete that transition.

**6. Complete download and recycle-bin integration**

These paths already call Azure methods, but we’ll review them as part of the full flow:

- Downloads issue a read-only SAS for an `ACTIVE` file.
- Recycle-bin purge deletes the Azure blob before deleting metadata.
- Failed storage deletion remains retryable.
- The existing seven-day recycle-bin rules remain.

**7. Remove Garage completely**

Once the Azure paths are connected, you will remove:

- `GarageUploadUrlService`, `GarageStorageConfiguration`, and `GarageStorageProperties`.
- AWS SDK dependencies and S3 imports.
- Garage settings from development configuration and `.env.example`.
- The Garage service from the local Compose setup and remaining Garage references.
- S3-specific code such as `multipartUploadId`, using a **new Flyway migration** where needed rather than rewriting migrations that already ran.

We’ll also update the repository’s documentation and configuration to describe Azure. The requirements document still describes Garage/S3; that is now an outdated architectural decision, not the direction we’re implementing.

### Order we’ll follow

We’ll work in this order: **SDK and Azure upload contract → upload initialization → completion and verification → cleanup → downloads and deletion review → remove Garage**. We’ll keep changes reviewable and leave the full test phase for later, as agreed.

The immediate next step is to fix the **Azure SDK/service-version issue** and define the block-upload response before rewriting `UploadService`. I haven’t changed any files.