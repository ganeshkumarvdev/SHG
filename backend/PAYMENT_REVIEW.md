# Repayment submission and independent verification

V11 update: verified claims may now receive [independent Admin final decisions and atomic posting](PAYMENT_POSTING.md). The verifier cannot be the final approver. Admin may approve, return/correct or reject; APPROVED is terminal and posted with exact plan allocations and balanced receipt-control entries. Verification alone remains non-posting; its original decision is never overwritten.

V8 extends corrections: explicitly scoped `REPAYMENT_MANAGE` plus `REPAYMENT_VIEW` permits Admin/Leader managers to revise another author's DRAFT or RETURNED_FOR_CORRECTION facts. Ownership, previous facts and editor provenance remain retained. Submission/upload still belongs to the original author. Every facts contributor is excluded from verification, including a manager who edited facts later submitted by the original author. Service and database enforce this. See [client allocation and loan approval requirements](../docs/architecture/CLIENT_WORKFLOW_CLARIFICATIONS.md) for confirmed requirements and features still planned.

Continuation was approved on 2026-11-21. This increment implements the next **non-posting** stage after intake and mandatory receipt upload. It enforces independent review: the same user ID cannot submit and then verify, return or reject that payment, including an administrator holding every permission. This is the secure implementation baseline; no self-review exception is inferred from approval to continue development.

The client-selected operating verifier categories are Admin, SHG Leader and Assistant. They need explicit scoped permissions; role names never bypass authorization and no automatic financial grants are introduced. Final approval authority, bank allocation rules and loan activation/settlement policy remain separate decisions. **VERIFIED is not APPROVED or paid in the official ledger.** No approval/ledger/allocation/balance/reversal endpoint or table is added here.

## Workflow

```mermaid
stateDiagram-v2
    [*] --> DRAFT
    DRAFT --> SUBMITTED: author submits exact revision and clean proof
    SUBMITTED --> VERIFIED: independent verification
    SUBMITTED --> RETURNED_FOR_CORRECTION: independent return with reason
    SUBMITTED --> REJECTED: independent rejection with permission and reason
    RETURNED_FOR_CORRECTION --> DRAFT: author creates a retained correction
    DRAFT --> CANCELLED: author cancels unsubmitted intake
    RETURNED_FOR_CORRECTION --> CANCELLED: author abandons returned intake
```

Submitted facts and the proof selection are frozen. A return requires a new intake revision before resubmission; the new revision requires its own clean uploaded receipt, not silent reuse of the earlier revision's file link. The old request, receipt hashes and review decision remain immutable. Each facts revision can be submitted only once. A new corrected revision creates a new submission ID and requires a fresh decision. Rejected requests remain terminal in this increment; replacement/linking policy and later approver returns are future workflow work. Verified requests await the future approval/posting stage and are not editable through intake APIs.

This review stage operates on captured DRAFT or ACTIVE bank-loan records, **without changing loan status or obligations**. It can validate a payment claim during registration but does not activate the loan or establish an official bank balance. Settled/closed loans block new submission/review. Submission and positive verification require the captured bank context to remain current. Positive verification rechecks every selected receipt's clean verdict and actual size/hash. Return/rejection can record a negative decision when bank context changed or a receipt is unavailable/tampered; otherwise the author could not correct the problem. Such a negative decision does not certify the receipt.

## Permissions and scope

| Operation | Required authority |
|---|---|
| Submit | Original intake author with continuing scoped REPAYMENT_RECORD |
| Read own submitted history | Submitter with scoped REPAYMENT_RECORD |
| Read group queue/history/proof | Scoped REPAYMENT_VIEW |
| Verify or return | Scoped REPAYMENT_VIEW and REPAYMENT_VERIFY; a different user from the submitter |
| Reject | The same plus scoped REPAYMENT_REJECT |

Each permission is paired with its own effective role grant and target-group/area assignment. A permission in group B cannot borrow another role's group-A scope. Multiple role names do not let the same account evade separation. View permission does not permit changing another author's intake. Group/geography/organization assignments remain server-enforced; SQL scopes detail, count and paging. Inaccessible IDs return 404, self-review returns 403 `SELF_REVIEW_DENIED`, stale/conflicting state returns 409, invalid fields/enums return 400. Roles receive no grants through V7; use existing guarded role administration within the operator's delegation ceiling.

## API

All routes use `/api/v1`, secure sessions and the existing CSRF lifecycle. Every command requires `X-CSRF-TOKEN`, `Idempotency-Key` (8–128 letters/digits/underscore/hyphen), a mandatory reason and current draft `expectedVersion`. Actors, group/loan identity and timestamps are server-derived. Unknown fields are rejected; callers cannot supply approved status, reviewer identity, amounts for allocation or balances.

| Method/path | Result |
|---|---|
| `POST /repayment-drafts/{draft}/submissions` | 201 and Location; freezes selected current facts/proof |
| `GET /repayment-submissions` | Scoped paginated queue/history; optional status filter |
| `GET /repayment-submissions/{id}` | Exact submitted revision, pinned proof and decision |
| `GET /repayment-drafts/{draft}/submissions` | Scoped retained attempts, including an empty authorized history |
| `POST /repayment-submissions/{id}/verification-decisions` | 200 retained review result |

Submission body:

```json
{
  "expectedVersion": 1,
  "evidenceIds": ["UUID-of-clean-proof-for-current-revision"],
  "reason": "Send the recorded payment and receipt for review"
}
```

Select one to ten distinct evidence IDs. All must belong to the current facts revision, have matching immutable clean scan results, and pass actual blob/hash validation. Missing/uncleared proof cannot create a request. An earlier readiness response is never trusted instead of rechecking. A successful first submission increments draft version 1 → 2.

Review body:

```json
{
  "verdict": "VERIFIED",
  "expectedVersion": 2,
  "reason": "Receipt, payment date, amount and reference checked"
}
```

Allowed verdicts: `VERIFIED`, `RETURNED_FOR_CORRECTION`, `REJECTED`. Each submission has at most one immutable verification decision. A successful review increments the draft version again (2 → 3). Return → correction → new submission continues the version sequence and creates a new request, never overwrites the first. The reason records the human review, not an automated assertion that the bank transaction actually occurred. No bank lookup or receipt-authenticity guarantee is implemented.

Command result: `{submissionId,draftId,draftVersion,status,decisionId}`. Submission has a null decision ID; review returns the new immutable ID. Retry with the same key/data returns the original small result after current authorization; changed data conflicts. Replays precede lifecycle/version checks to recover committed outcomes after later state changes. Cache results do not contain receipt bytes/names, bank references or remarks. Refresh the detail resource to get current state rather than treating an old replay as the latest status.

Read detail includes `id,draftId,loanId,revisionId,submittedBy,submittedAt,status,currentDraftVersion,currentRequest,revision,proof,decision`. `revision` is the exact submitted snapshot, with its original bank context and current `captureContextChanged` flag. `proof` contains `{evidenceId,sha256}` pins; download through the existing scoped attachment endpoint. `decision` includes reviewer/time/verdict/reason. Old returned attempts retain their own facts and outcome even after a later attempt is verified; `currentRequest` distinguishes the latest attempt. A stored VERIFIED outcome with later changed bank context is historical verification, not permission to post it without revalidation.

Lists use `{items,page,size,totalElements}`, default page 0/size 20 and max size 100. `status` accepts SUBMITTED, VERIFIED, RETURNED_FOR_CORRECTION or REJECTED. There is no APPROVED filter/state. Human review can operate only with the granted view/verification scope; authors do not gain access to other authors' submissions merely by recording payments in a group.

## Persistence and concurrency

Flyway V7 adds immutable `repayment_submissions`, exact `repayment_submission_evidence` and `payment_verifications`. Composite foreign keys bind every proof to the same draft, revision and hash. A deferred constraint requires proof and the correct intake author before a submission commits. Proof links require matching clean scan results and can only be inserted while that exact revision is being submitted; the selection cannot be extended later. Header status is widened to fit RETURNED_FOR_CORRECTION and checked against the retained request/decision. Database self-review and transition guards backstop service checks. Existing V1–V6 migrations are unchanged.

Lock order remains policy guard → loan → draft. Expected versions, unique draft/revision submission and unique submission decision prevent duplicate requests, lost corrections and competing reviews. Scope/status/proof are rechecked inside the service transaction. Required audit, decision/request/proof rows, parent status/version and idempotency result commit together; audit failure rolls back all of them. File/hash reads are bounded local IO; malware networking stays in its existing separate transaction-free scan stage.

Module graph stays acyclic: `submissions` orchestrates repayment/loan/attachment contracts; `verification` owns human decisions and calls `submissions.contract.SubmissionReviewDirectory` plus the proof contract. Intake and attachments do not call verification. Read projections join decision metadata under the same scope; no mutable entity crosses modules.

## Limits and next phase

HTTP idempotency and one attempt per revision do not prove real-world payment uniqueness across separate intake records. Bank-reference namespace/normalization, duplicate review and final posting uniqueness still need the bank policy; there is no invented universal reference tuple. No interest, repayment allocation, overpayment/refund, grace or settlement rule is introduced. Verified submissions cannot affect official balances until the future authorized approval transaction creates its ledger and allocations atomically with those checks.

Existing receipt transport limitations remain: JPEG/PNG/PDF validation and bounded decoding, private hashes/quarantine and configured scanner; protocol tests use a deterministic fixture. Real-engine acceptance, production restore/retention/quotas and private evidence operational controls remain release gates. See [intake/evidence contract](REPAYMENT_INTAKE.md) and [validation evidence](VALIDATION.md).

Next implement the reviewed loan activation and approval/ledger boundary after the client/bank confirms allocation, duplicate namespace, final approvers, staged disbursement and reconciliation policy. Revalidate exact facts/proof/bank context at every future financial transition. Never use VERIFIED as a shortcut to paid balance or formal closure.
