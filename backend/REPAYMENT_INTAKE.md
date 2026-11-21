# Repayment intake and mandatory private proof

Client confirmation on **2026-11-21**: each repayment needs a payment screenshot, image, PDF or receipt. **Admin, SHG Leader and Assistant** are the intended business-verifier categories, subject to explicit permission and group/geographical assignment. Continuation was approved; the new [submission/review contract](PAYMENT_REVIEW.md) now enforces independent verification with no self-review. No automatic permission grant or bank calculation/allocation/final-approval policy is inferred.

This document describes intake, retained corrections/cancellation and private revision-bound evidence. The subsequent V7 increment now adds **non-posting submission and independent verification/return/rejection**; see [PAYMENT_REVIEW.md](PAYMENT_REVIEW.md). A successful security scan remains separate from human verification, and VERIFIED never means APPROVED or posted. Bank-loan activation, approval/ledger/allocation, official balances, reversal and closure remain unimplemented. No interest or repayment-allocation formula was invented.

## Permissions and ownership

- `REPAYMENT_RECORD` plus a current group/area/organization scope permits creating intake and reading **the author's own drafts** in that scope. Only that author, with continuing record scope, can correct/cancel it, upload proof or request its security scan.
- V5 adds `REPAYMENT_VIEW` without grants. It explicitly permits reading all intake drafts/history/evidence in the assigned group/area. It does not permit editing another author's draft. A role name or `LOAN_VIEW` alone grants no repayment-draft access.
- Permission and scope are paired on the same dated role grant; one role's permission cannot borrow another group's assignment. SQL filters counts, paging and details. Inaccessible records/nested IDs return 404. Account revocation and CSRF apply to these routes.
- Admin/Leader/Assistant business review now requires scoped `REPAYMENT_VIEW` and `REPAYMENT_VERIFY`, with a different account from the submitter. Rejection additionally needs `REPAYMENT_REJECT`. Scanner clearance never invokes that business permission or establishes a human decision.

## Draft API

All paths start with `/api/v1`. JSON unknown fields are rejected. Unsafe requests need a current `X-CSRF-TOKEN`. Draft creation, revision, cancellation and upload additionally require `Idempotency-Key` (8–128 letters/digits/underscore/hyphen). Replays reauthorize first; same decoded data/key returns the original small result, changed data conflicts. Replay occurs before lifecycle/version checks, so a committed response can be recovered after a later correction/cancellation. Retry records never retain receipt bytes, raw references, remarks or filenames in result payloads.

| Method/path | Behavior |
|---|---|
| `POST /loans/{loan}/repayment-drafts` | Author-owned unverified intake, 201 with Location |
| `GET /repayment-drafts` | SQL-scoped author/view list |
| `GET /loans/{loan}/repayment-drafts` | Scoped loan intake list |
| `GET /repayment-drafts/{id}` | Current retained revision and any cancellation |
| `POST /repayment-drafts/{id}/revisions` | Append correction, 201 with Location |
| `GET /repayment-drafts/{id}/revisions` | Newest revision first |
| `GET /repayment-drafts/{id}/revisions/{revision}` | Owned nested version |
| `POST /repayment-drafts/{id}/cancellation` | Retained author cancellation; never deletion |

Creation body:

```json
{
  "facts": {
    "paymentDate": "2026-11-21",
    "amount": "1250.00",
    "paymentMode": "As reported by the recorder",
    "bankReference": "Optional bank transaction reference",
    "receiptNumber": "Optional receipt reference",
    "remarks": "Unverified intake notes"
  },
  "reason": "Initial payment details captured"
}
```

Correction adds required nonnegative `expectedVersion`; cancellation supplies `{expectedVersion,reason}`. Result: `{draftId,revisionId,revision,version,status}`. Initial draft version is 1. Read lists use `{items,page,size,totalElements}`, default page 0/size 20, maximum size 100.

Payment date, positive amount, nonblank mode and reason are required. Money remains exact decimal-string `BigDecimal` / `NUMERIC(19,2)` with two-place output, max 17 integer digits and at most two input fractional places. Zero, negatives, JSON numeric tokens, exponents, overflow and extra scale fail. Currency is server-derived INR. No payment-mode enum, bank-reference normalization/uniqueness, actual-date cutoff, allocation priority, excess-payment limit or cashbook behavior is invented. These are preliminary facts requiring later validation; draft capture is not evidence that the money was paid.

Capture/correction is allowed only while the loan is DRAFT or ACTIVE. This permits preliminary intake without activating a loan. Closed/settled loans reject new capture/correction. Author cancellation may still clear an unsubmitted draft after loan closure without changing financial state. Group/loan/author/provenance cannot be reassigned. Loan terms/schedule are pinned from the current captured bank context on every intake revision; this is capture provenance, not a determination of which terms govern a historical payment. `captureContextChanged` flags a later change to either bank pointer. Correction creates a new revision and never rewrites prior facts. Draft capture does not increment the bank-loan version or change obligations.

## Evidence API and mandatory proof gate

| Method/path | Behavior |
|---|---|
| `POST /repayment-drafts/{id}/evidence` | Multipart `file`, `expectedVersion`, `reason`; 202 with generated IDs and QUARANTINED status |
| `GET /repayment-drafts/{id}/evidence` | Scoped paginated metadata/history |
| `POST /repayment-drafts/{id}/evidence/{file}/security-scan` | Request a configured malware scan; no caller-supplied verdict |
| `GET /repayment-drafts/{id}/evidence/{file}/content` | Authorized CLEAN attachment download only |
| `GET /repayment-drafts/{id}/evidence-requirement` | `{required:true,currentRevisionId,cleanEvidenceCount,uploadRequirementSatisfied}` |

A draft can be captured before its upload completes; it is not a submitted repayment. Proof readiness is always required. Missing/quarantined/rejected evidence cannot satisfy the upload requirement. At least one clean, hash-verified file must belong to the **current** intake revision. An earlier receipt is retained with its earlier facts and is not silently reused after a correction. Re-upload the appropriate proof for the new revision. V7 submission re-enforces this requirement and pins the selected evidence IDs/hashes; a readiness query alone never authorizes a later state change. Receipt authenticity, amount/date/reference agreement and bank reconciliation are human business checks, not scanner outcomes.

Supported transport formats: PDF, PNG and JPEG, maximum **10 MiB** each, at most **10 files per revision** (technical storage/request bounds). The application validates filename length/path/control characters, MIME/extension/signature agreement, PDF header/EOF markers and decoded image structure, limiting images to 16 million pixels before decoding. PDF checks are transport checks, **not full PDF syntax validation or content disarm**. Files are never rendered by the backend or served inline. SVG, executable/archive and other formats are rejected. Server multipart caps are 10 MiB per file/11 MiB per request; the local Nginx request cap is 12 MiB.

Original names never choose filesystem paths. Private blobs use server UUID names, recorded SHA-256/size and revision-bound foreign keys. New POSIX directories use mode 0700 and blobs mode 0600; existing roots and Windows ACLs must be operator-private. Content is flushed before metadata commit; a confirmed transaction rollback removes the uncommitted blob. If commit outcome is unknown, retain the blob and log its ID for reconciliation because the database may already reference it. There is no delete/update/replace endpoint. File and scan records reject UPDATE/DELETE/TRUNCATE. Downloads recheck authorization, scan status and actual size/hash, force `Content-Disposition: attachment`, `nosniff`, `Cache-Control: no-store`, and append a safe access audit. Raw file bytes, names, bank/receipt references and remarks are absent from general financial-change audit snapshots. Do not put sensitive values into audit reasons.

Default scan state is QUARANTINED. With no configured scanner, the scan request returns 503 and no clearance is persisted. Only the server's configured ClamAV INSTREAM connection can yield CLEAN/REJECTED; unknown/error/timeout responses remain quarantined. Connect/read waits are bounded and a 15-second socket deadline closes stalled writes; DNS lookup follows the runtime resolver's behavior. Scanner IO happens outside database/policy/loan locks. After it finishes, current account/ownership/scope are checked again before recording its result. One immutable initial result is retained per exact file/hash; controlled rescanning/version policy remains future security work. A rejected file never becomes downloadable through a repeat request. Security clearance cannot establish a human verifier or an approval.

## Storage and scanner configuration

- `SHG_EVIDENCE_ROOT`: required private filesystem directory for uploads. Absent storage fails closed with 503; normal startup does not create a public file directory.
- `SHG_EVIDENCE_SCANNER_HOST`, optional `SHG_EVIDENCE_SCANNER_PORT` (default 3310): a trusted private ClamAV endpoint. Do not expose its unauthenticated TCP port publicly. Connect/read/whole-operation timeouts are bounded, including stalled writes.
- Local Compose mounts a named private evidence volume owned by backend UID 10001. Files survive application replacement. It provides an optional pinned `clamav` service in profile `evidence` on a separate unpublished scanner network. For local scanning, set `SHG_EVIDENCE_SCANNER_HOST=clamav` and start the full profile with `docker compose --profile evidence up -d`. Wait for signatures/daemon readiness. Signature downloads and scanner memory/storage add to the local workload; the default smoke does not download/run this optional engine.
- Backups must include the evidence volume and database references together. A crash before DB commit can leave an unreferenced blob; reconciliation/orphan-retention jobs, evidence manifests, production ACL/encryption, real-engine EICAR acceptance, PDF content-disarm policy, quotas/rate limits, capacity and restore drills remain release gates. Never silently delete a referenced receipt to reclaim space.

The integration suite uses a deterministic local **ClamAV protocol fixture**, not a real malware engine, for clean/rejected/unavailable cases and revocation during a scan. The real Docker HTTPS smoke additionally exercises actual multipart parsing, runtime-volume writes and fail-closed quarantine without a scanner. These checks do not certify virus-free documents or production readiness.

Protocol framing is checked against the [official ClamD protocol](https://docs.clamav.net/manual/Usage/ClamdProtocol.html): NUL-framed INSTREAM, network-order chunk lengths and a zero-length terminator. The fixture exercises this transport; real-engine acceptance remains a separate release requirement.

## Database, concurrency and next phase

Flyway V5 adds draft headers, immutable revisions/cancellations and explicit REPAYMENT_VIEW. V6 adds private evidence and immutable scan results. Same-loan/draft/version composite foreign keys prevent nested-ID substitution; deferred constraints require the initial retained revision. Parent loan locks precede draft locks. Expected draft versions and durable retries prevent lost updates/duplicate HTTP capture. The existing exclusive policy guard serializes writes conservatively; scanner networking holds none of those locks. Audits, version pointers and retry results commit together.

Real-world duplicate payments are not solved by HTTP retry keys. Bank-reference namespace/normalization and duplicate-review policy are still required before any official payment submission/approval. There is no ledger or allocation table in these migrations.

The next approved increment is implemented in [PAYMENT_REVIEW.md](PAYMENT_REVIEW.md): independent non-posting submission/verification, return/correct/resubmit and rejection. Next financial work remains validated loan activation and authorized approval with confirmed bank allocations, posting, reversal and reconciliation. Re-enforce exact current facts/proof on each future financial transition and preserve permission/scope checks without role-name authority.
