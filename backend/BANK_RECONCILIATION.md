V18 seals bank import/match/unlink writes after formal loan closure; authorized historical reads and non-writing previews remain available. A separately verified bank closure document and independent final Admin attestation can support closure without claiming this payment-only CSV certifies a bank GL/principal balance. See [loan closure contract](LOAN_CLOSURE.md).

# Bank-statement payment matching — V13

V13 implements normalized loan-payment CSV preview/import, immutable bank facts and overlap provenance, duplicate/conflict checks, independent Admin matching, retained unlink/relink history, unmatched queues and period/timing summaries. **It never posts or adjusts money and never certifies a bank principal/closing balance.** Existing payment approvals, allocations, reversals and financial projections remain unchanged by reconciliation actions.

Java 17, Spring Boot 4 and JUnit 6 remain unchanged. No dependency or extension was added. V1–V12 migrations are unchanged.

## Supported source and limits

This is a versioned **application exchange template**, not a claim to understand an arbitrary bank's native export. Select the correct approved bank loan and explicitly attest that the statement belongs to it. The import pins the loan approval and retains the statement reference, original filename, source bytes/hash, period, uploader, time, reason and every source-record occurrence. Historical approved loans may be reconciled without reopening or changing their financial state.

Template header and synthetic example:

```csv
transaction_id,booking_date,value_date,kind,amount,currency,reference
BANK-TX-001,2026-11-23,2026-11-23,PAYMENT,1000.00,INR,Bank repayment reference
BANK-TX-002,2026-11-23,2026-11-23,PAYMENT_REVERSAL,1000.00,INR,Bank reversal reference
```

Replace the example with actual bank-issued facts. `transaction_id` must be a stable bank transaction identity unique within the loan, not an invented row number. Preserve case and identity; do not change IDs to evade conflicts. A lender export without stable unique IDs, or one reusing an ID for different movements, needs a reviewed adapter/key mapping before import.

- UTF-8 CSV, optional BOM, LF/CRLF/CR records, quoted fields/commas/escaped quotes and multiline references are supported. Blank records are ignored. Header names/order must match.
- Positive plain decimal amounts only, up to the existing MoneyAmount limit and two decimal places; no signs, grouping separators, currency symbols, exponents or silent rounding. Currency is INR.
- Explicit loan-payment directions are PAYMENT and PAYMENT_REVERSAL, both with positive amounts. Raw DEBIT/CREDIT, interest, fees, disbursement and other kinds are rejected rather than guessed or silently ignored.
- ISO dates YYYY-MM-DD are required. Booking date must fall within the declared historical/current statement period. Value date is preserved and may differ or fall outside that booking period.
- Nonempty source up to **2 MiB**, **2000 data records**. Transaction identity max 120 characters; reference/filename/statement reference max 200. Within-file repeated transaction identities are rejected.
- Only .csv text/csv, application/csv or text/plain parts are accepted. XLS/XLSX/PDF are unsupported. No spreadsheet engine, formula evaluator, macro loader or shell processes the input. Reference text, including formula-looking text, is retained literally; future exports must apply output protections without altering original facts.

Uploaded CSV bytes stay private in PostgreSQL and are not returned by public metadata/row APIs or a raw-download endpoint. These are the normalized file's bytes; an upstream native PDF/Excel/export is not archived by this endpoint. Preserve its reference and original evidence separately pending a bank adapter/evidence workflow. Metadata reads select no bytea content. SHA-256 is checked against source bytes in PostgreSQL using its built-in binary-string hash function; [PostgreSQL 17 documentation](https://www.postgresql.org/docs/17/functions-binarystring.html) describes this operation. This proves retained-byte consistency, not bank authenticity. Importer and independent matcher must check actual bank evidence.

## Authority and independence

Every read requires effective scoped **RECONCILIATION_VIEW + LOAN_VIEW + REPAYMENT_VIEW** for the loan. Import/preview/match/unlink additionally require organization-level **RECONCILIATION_MANAGE**, intended for Admin-side financial reconciliation. Group-only management cannot confer it. No existing role receives automatic grants and role names do not bypass checks.

The original importer of a canonical bank transaction cannot match that transaction. A different authorized Admin must explicitly confirm the bank source, identity, references and dates. Overlapping imports retain the original canonical provenance; reimporting cannot make the original importer eligible to self-match. An identical copy does not rewrite original facts or provenance.

Unlinking is a conservative, non-posting withdrawal with a reason; any currently authorized reconciliation Admin may do it, including the importer. It preserves the original match and restores unmatched state. A subsequent match appends a new revision and still requires an independent matcher. No bank/financial records are deleted.

## API

Base: `/api/v1/loans/{loan}`. Existing secure sessions and CSRF apply. Mutating import, match and unlink require Idempotency-Key. Authority/scope is rechecked before retry replay; replay acknowledges the original command rather than live state.

| Method/path suffix | Contract |
|---|---|
| GET `/bank-statement-template` | Header-only CSV attachment; no-store/nosniff. |
| POST `/bank-statement-previews` | Multipart validation and fresh/overlap/conflict counts; persists nothing. |
| POST `/bank-statements` | Same multipart fields, append import/facts/occurrences atomically; returns import ID, revision and counts. |
| GET `/bank-statements` | Paged import metadata/history. |
| GET `/bank-statements/{import}` | Retained metadata/hash; no source bytes. |
| GET `/bank-statements/{import}/rows` | Source order, each `{rowNumber, transaction}`. Number is the logical data-record position, excluding header/blank records. |
| GET `/bank-transactions?unmatchedOnly=true` | Paged canonical bank transactions, current matching state and match revision. |
| GET `/bank-transactions/{transaction}/candidates` | Same-loan/kind/exact-amount posted events, reference/value-date hints and any existing matched transaction. Suggestions never match automatically. |
| POST `/bank-transactions/{transaction}/matches` | Confirm an exact posted event independently. |
| GET `/bank-transactions/{transaction}/matches` | Retained match and unlink history, newest revision first. |
| POST `/bank-transactions/{transaction}/matches/{match}/unlinks` | Append withdrawal of the current match; never changes financial rows. |
| GET `/reconciliation-unmatched-events?from=...&to=...` | Paged internal payment/reversal events lacking a bank match. |
| GET `/reconciliation-summary?from=...&to=...` | Bank/internal counts, unmatched items, timing differences and signed period movements. |

All collection page sizes default to 20 and cap at 100. Import multipart fields:

```text
file: loan-payments.csv
periodFrom: 2026-11-01
periodTo: 2026-11-23
expectedImportRevision: 0
statementReference: Bank statement/document reference
bankIdentityConfirmed: true
reason: Stage bank-issued loan payment records
```

`expectedImportRevision=0` means no prior import for the loan. Use current revision thereafter. Preview returns current revision, new/reused transaction counts, `canImport` and conflict row numbers/codes. It does not return raw error record contents.

Matching body:

```json
{
  "eventId": "<posted-payment-or-reversal-event-uuid>",
  "expectedMatchRevision": 0,
  "bankEvidenceConfirmed": true,
  "reason": "Checked bank transaction and independent system posting"
}
```

Event kind is derived from the immutable bank transaction, never caller-selected. Original PAYMENT matches the payment ledger batch; PAYMENT_REVERSAL matches the separate compensating batch. Match amounts/currency/loan must agree exactly. Bank booking/value dates and internal dates can legitimately differ, so they are review hints, not a guessed date-tolerance rule. Matcher must resolve evidence manually before attestation.

One active bank transaction matches one exact internal event, and one internal event cannot cover two active bank transactions. Partial/split/aggregated matching is not supported; discrepancies remain visible. Identical amounts/references on different stable bank transaction IDs are **not** blanket-rejected as duplicates. Candidate counts and already-matched IDs expose ambiguity for review.

Unlink body: `expectedMatchRevision` (current match revision) and `reason`. Relink uses the next revision after withdrawal; old keys/events never reactivate a withdrawn match. A payment later reversed remains a historical bank PAYMENT event; its counter-event is matched separately as PAYMENT_REVERSAL. Reversal does not erase the original match or pretend the original bank movement never occurred.

## Duplicate handling, transactions and integrity

Exact source bytes/hash for a loan cannot be imported twice with different keys. Overlap is supported: identical facts under an existing loan/transaction ID reuse one canonical row and append a new import occurrence. Changed date, kind, amount, currency or reference under that ID produces BANK_TRANSACTION_ID_CONFLICT; the entire import is rejected, never partly committed or overwritten. Corrections to wrong staged facts need a later retained supersession workflow, not renamed identities.

Imports lock current authority and loan, validate current revision and all source facts, then commit source bytes, canonical facts, row provenance, audit and idempotency together. Matching/unlinking lock the loan and bank transaction; database guards serialize event reuse and enforce independent current authority. Audit failure rolls every stage back. Safe changes contain IDs/counts/hashes, not filename, bank reference, statement contents or amounts copied as raw source text.

V13 adds append-only import/transaction/occurrence/match/unlink tables. Exact source/loan/kind/amount/currency FKs, unique identities/revisions/hashes, byte-hash checks, creation-transaction row windows and deferred source/origin completeness checks protect provenance. Matches require exact original or compensating ledger events; current-active uniqueness is enforced under loan/transaction locks. Unlinks are unique and immutable. All history rejects update/delete/truncate.

Read projections `active_bank_reconciliation_matches` and `reconciliation_ledger_events` receive runtime **SELECT only** through the grant job, not view DML. Financial tables are never written by this module.

## What the summary proves

Bank periods use **booking date**. Internal original payments use retained **payment date**; reversals use application **posting date** in the configured business zone. Date basis is exposed. A cross-period match creates a timing-difference count instead of silently backdating financial records.

Bank/internal net movement is PAYMENT minus PAYMENT_REVERSAL. Period movement difference is bank minus internal net; it is informational and never posts an adjustment. Matching states are NO_DATA, UNMATCHED, PAYMENTS_MATCHED_ONLY and PAYMENTS_MATCHED_WITH_TIMING_DIFFERENCES. Even a fully matched payment set returns **bankBalanceCertified=false**. Existing financial-summary `bankReconciled` remains false.

This payment-only format has no authoritative opening/closing balances, principal/interest/charges, settlement adjustments or bank closure proof. Native bank adapters, statement corrections/supersession, many-to-one matching and full bank-balance review/signoff remain pending. Do not use a payment-matching status alone to close a loan or claim an outstanding principal balance.

PostgreSQL tests cover exact import/matching/reversal history, conflict/duplicate/retry handling, scope, independence, amount/confirmation checks, one-to-one races, timing, source completeness, immutability and audit rollback. Parser tests cover quoted/BOM/malformed/oversized inputs. Positive source posting/reversal fixtures use the existing deterministic scanner protocol fixture. HTTPS smoke imports a normalized row, reads source-order provenance/unmatched projections and checks view privileges using the restricted runtime login; it does not claim real-bank adapter or bank-balance certification acceptance.
