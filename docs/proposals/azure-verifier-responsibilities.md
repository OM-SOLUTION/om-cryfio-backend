# Should the Azure Function own upload integrity verification?

**Status** — Proposal for discussion. No runtime changes.

The [roadmap](../ROADMAP.md) describes the Azure Function as verifying size and SHA-256. Today a worker result of `VERIFIED` can still lead to a hash mismatch in the API. Should the worker compare the digest itself, or should we give its current result a more precise name?

## Current behavior

1. The API checks the uploaded size and records the blob ETag. [VerificationRequestQueue.send](../../src/main/java/com/omcryfio/resource/services/VerificationRequestQueue.java) sends the job ID, claim token, blob name, expected ETag and expected size. The expected ciphertext digest stays in the database.
2. [BlobSha256Verifier.calculate](../../azure-verifier/src/main/java/com/omcryfio/verifier/BlobSha256Verifier.java) reads the blob with `If-Match`, checks the streamed byte count and computes SHA-256. [VerifyBlobFunction.verifyBlob](../../azure-verifier/src/main/java/com/omcryfio/verifier/VerifyBlobFunction.java) returns `VERIFIED` with the measurements.
3. [FileVerificationJobService](../../src/main/java/com/omcryfio/resource/services/FileVerificationJobService.java) checks the current claim and compares all three measurements with the stored values before activating the file. The existing flow catches a digest mismatch.

## Proposed division of responsibilities

Keep the API's initial size check for fast feedback. Have the Function decide whether the stored ciphertext matches the upload declaration. Keep job ownership, retries, cleanup and file state transitions in the API.

```mermaid
sequenceDiagram
    participant API
    participant Q as Azure Queue Storage
    participant F as Azure Function
    participant B as Blob Storage
    API->>Q: Enqueue v2 job with expected ETag, size and digest
    Q->>F: Deliver verification request
    F->>B: Read ciphertext with If-Match
    B-->>F: Stream ciphertext
    F->>F: Check byte count and compare SHA-256
    F->>Q: Publish v2 result with job ID and claim token
    Q->>API: Deliver result
    API->>API: Check version, current claim and file state
    alt Current claim and verified
        API->>API: Activate file and complete job
    else Current claim and terminal failure
        API->>API: Fail job and follow cleanup policy
    else Stale or duplicate result
        API->>API: Leave file state unchanged
    end
```

## Queue contract

- **Request** — Keep all existing fields. Add `contractVersion: 2` and `expectedSha256Base64`, populated from the stored ciphertext digest. Require exactly 32 decoded bytes. The worker needs no encryption keys or database access.
- **Result** — Return `contractVersion`, `jobId`, `claimToken` and `outcome`. Bind the claim to the file version and expected metadata used when dispatching the job. Only accept a verdict while that same claim is current and the version is still verifying.

| Outcome | Meaning |
| --- | --- |
| `VERIFIED` | The ETag condition held, the byte count matched and the computed digest matched the expected digest. |
| `BLOB_UNAVAILABLE` | The blob was missing or its ETag changed. |
| `SIZE_MISMATCH` | The stream exceeded the expected size or ended early. |
| `HASH_MISMATCH` | The byte count matched but the digest differed. |
| `VERIFICATION_FAILED` | Processing failed after bounded retries. Keep this distinct from a confirmed mismatch. |

Stop on a definitive mismatch. Retry transient storage failures within a bounded policy. Malformed or unknown messages must never activate a file.

## Trade-off and alternative

This gives the worker a single integrity verdict and simplifies the API result handler. It also makes the API trust the worker's comparison and the expected values delivered through the queue. Restrict who can publish requests and results. A current claim alone cannot establish that the worker compared the right digest.

If independent comparison against the database is valuable, keep the existing split and rename the worker's success outcome to `HASH_COMPUTED`. Update the diagrams to show the Function's ETag and size checks and the API's final comparison. Coordinate that rename with consumers too.

## Rolling deployment

A legacy `VERIFIED` result carries **no assurance of digest equality**. Never interpret it as a v2 verdict.

1. Introduce separate v2 request and result queues. Deploy the v2 worker and result consumer before switching producers. Keep the existing queues and consumers running with their current checks.
2. Record the contract version for each dispatched claim. Route new claims to v2 and reject results with a mismatched version. Keep unversioned results on the legacy comparison path.
3. Retire the legacy path once old claims, queued messages and retries have settled. During rollback, route new claims to the old path while outstanding v2 claims finish on v2.

## Tests for a future implementation

- Verify a matching blob. Change one byte without changing the length and expect `HASH_MISMATCH`.
- Cover short and oversized streams, a missing blob, an ETag change and an invalid digest encoding.
- Simulate a storage timeout followed by recovery and a failure that exhausts retries.
- Confirm duplicate, expired and superseded claims cannot change file state.
- Deliver a legacy `VERIFIED` result with the wrong digest during migration and confirm the API refuses activation.
