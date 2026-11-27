V18 links each immutable closure request to one loan, one verifier decision and one final decision; verified evidence pins reference exact request/file/hash identities. Approved decisions uniquely close a loan; the group is not closed. See [closure contract](../../backend/LOAN_CLOSURE.md).

# Entity relationships

V13 preserves every imported occurrence while sharing immutable canonical bank facts. Match history may have multiple revisions, but locked guards allow only one active match per bank transaction and posted event; unlink events withdraw associations without deleting them.

```mermaid
erDiagram
    SHG_LOANS ||--o{ BANK_STATEMENT_IMPORTS : receives
    BANK_STATEMENT_IMPORTS ||--|{ BANK_STATEMENT_IMPORT_ROWS : retains
    BANK_STATEMENT_TRANSACTIONS ||--|{ BANK_STATEMENT_IMPORT_ROWS : appears_in
    BANK_STATEMENT_IMPORTS ||--o{ BANK_STATEMENT_TRANSACTIONS : originates
    BANK_STATEMENT_TRANSACTIONS ||--o{ BANK_RECONCILIATION_MATCHES : matches
    BANK_RECONCILIATION_MATCHES ||--o| BANK_RECONCILIATION_UNLINKS : withdraws
    FINANCIAL_LEDGER_BATCHES o|--o{ BANK_RECONCILIATION_MATCHES : payment_target
    FINANCIAL_LEDGER_REVERSALS o|--o{ BANK_RECONCILIATION_MATCHES : reversal_target
```

V12 retains supporting evidence and independent decisions for full compensating reversal. Original rows remain unchanged; exact original entry/allocation links are unique and restored availability is projected from net allocations.

```mermaid
erDiagram
    FINANCIAL_LEDGER_BATCHES ||--o{ PAYMENT_REVERSAL_REQUESTS : targets
    PAYMENT_REVERSAL_REQUESTS ||--o{ PAYMENT_REVERSAL_EVIDENCE : supports
    PAYMENT_REVERSAL_EVIDENCE ||--o| PAYMENT_REVERSAL_EVIDENCE_SCANS : clears
    PAYMENT_REVERSAL_REQUESTS ||--o| PAYMENT_REVERSAL_DECISIONS : resolves
    PAYMENT_REVERSAL_DECISIONS ||--o| FINANCIAL_LEDGER_REVERSALS : posts
    FINANCIAL_LEDGER_REVERSALS ||--|{ FINANCIAL_LEDGER_REVERSAL_ENTRIES : compensates
    FINANCIAL_LEDGER_ENTRIES ||--o| FINANCIAL_LEDGER_REVERSAL_ENTRIES : inverted_once
    REPAYMENT_ALLOCATIONS ||--o| REPAYMENT_ALLOCATION_REVERSALS : compensates_once
```

V11 final decisions and official posting bind exact source plans and schedules. Each positive final decision owns one balanced receipt batch; negative decisions own no allocations or batch.

```mermaid
erDiagram
    REPAYMENT_SUBMISSIONS ||--o| PAYMENT_APPROVALS : finally_reviews
    REPAYMENT_ALLOCATION_PLANS o|--o| PAYMENT_APPROVALS : selects
    PAYMENT_APPROVALS ||--o{ REPAYMENT_ALLOCATIONS : posts
    PAYMENT_APPROVALS ||--o| FINANCIAL_LEDGER_BATCHES : records
    FINANCIAL_LEDGER_BATCHES ||--|{ FINANCIAL_LEDGER_ENTRIES : balances
    LOAN_SCHEDULES ||--o{ REPAYMENT_ALLOCATIONS : applies
    USERS ||--o{ PAYMENT_APPROVALS : decides
```

V10 retains non-posting allocation plans against exact VERIFIED facts and approved loan sources. Composite FKs restrict every line to that loan's approved schedule; these are proposed amounts, not posted financial allocations.

```mermaid
erDiagram
    REPAYMENT_SUBMISSIONS ||--o{ REPAYMENT_ALLOCATION_PLANS : proposes
    PAYMENT_VERIFICATIONS ||--o{ REPAYMENT_ALLOCATION_PLANS : pins
    LOAN_APPROVALS ||--o{ REPAYMENT_ALLOCATION_PLANS : pins
    REPAYMENT_ALLOCATION_PLANS ||--o{ REPAYMENT_ALLOCATION_PLAN_LINES : contains
    LOAN_SCHEDULES ||--o{ REPAYMENT_ALLOCATION_PLAN_LINES : proposes_amount
    USERS ||--o{ REPAYMENT_ALLOCATION_PLANS : prepares
```

V9 adds the following retained loan approval relationships. Same-loan composite foreign keys bind all source snapshots; an SHG can retain multiple independently approved loans.

```mermaid
erDiagram
    SHG_GROUPS ||--o{ SHG_LOANS : contains
    SHG_LOANS ||--o{ LOAN_ALLOCATION_SETTINGS : versions
    SHG_LOANS ||--o| LOAN_APPROVALS : receives
    LOAN_TERM_VERSIONS ||--o{ LOAN_APPROVALS : pins
    LOAN_SCHEDULE_VERSIONS ||--o{ LOAN_APPROVALS : pins
    LOAN_ALLOCATION_SETTINGS ||--o| LOAN_APPROVALS : pins
    USERS ||--o{ LOAN_APPROVALS : approves
    USERS ||--o{ LOAN_ALLOCATION_SETTINGS : selects
```

## Implemented non-posting review (V7)

```mermaid
erDiagram
    REPAYMENT_DRAFTS ||--o{ REPAYMENT_SUBMISSIONS : retains
    REPAYMENT_DRAFT_REVISIONS ||--o| REPAYMENT_SUBMISSIONS : freezes
    REPAYMENT_SUBMISSIONS ||--|{ REPAYMENT_SUBMISSION_EVIDENCE : pins
    REPAYMENT_EVIDENCE_FILES ||--o{ REPAYMENT_SUBMISSION_EVIDENCE : references
    REPAYMENT_SUBMISSIONS ||--o| PAYMENT_VERIFICATIONS : decides
```

Composite foreign keys bind exact draft/revision/file/hash context. Each request has required proof and at most one independent review decision. Returned corrections create another request; old rows never change. VERIFIED does not create an official financial posting. [Workflow details](../../backend/PAYMENT_REVIEW.md).

## Implemented repayment intake and proof (V5–V6)

```mermaid
erDiagram
    SHG_LOANS ||--o{ REPAYMENT_DRAFTS : captures
    REPAYMENT_DRAFTS ||--|{ REPAYMENT_DRAFT_REVISIONS : retains
    REPAYMENT_DRAFTS ||--o| REPAYMENT_DRAFT_CANCELLATIONS : records
    LOAN_TERM_VERSIONS ||--o{ REPAYMENT_DRAFT_REVISIONS : captured_context
    LOAN_SCHEDULE_VERSIONS o|--o{ REPAYMENT_DRAFT_REVISIONS : captured_context
    REPAYMENT_DRAFT_REVISIONS ||--o{ REPAYMENT_EVIDENCE_FILES : pins
    REPAYMENT_EVIDENCE_FILES ||--o| REPAYMENT_EVIDENCE_SCAN_RESULTS : security_check
```

Composite foreign keys enforce same-loan bank context and exact draft-revision ownership; scan results pin the immutable file hash. Deferred header constraints require the initial revision. Proof availability belongs to the current facts revision and cannot imply business verification. These are intake tables, not official payments/ledger postings. [Runtime contracts](../../backend/REPAYMENT_INTAKE.md).

Implemented subset (2026-11-19): V1–V4 implement identity, geography/groups/members and bank capture. Banks have branches; branches and groups have loans; loans retain term versions and schedule versions; schedule versions reference terms of that same loan and own installments. Composite foreign keys enforce ownership, and a deferred constraint requires initial terms. Users own actor/operation/resource-scoped idempotency records. Payment/ledger relationships in the target diagrams below remain proposed.

[Current bank/loan contracts](../../backend/BANKS_AND_LOANS.md); [validation evidence](../../backend/VALIDATION.md).

Original proposal status: logical design. Refer to [database design](DATABASE_DESIGN.md) for fields, constraints and supporting entities. Diagrams describe cardinality, not permission inheritance. Implemented migrations/mappings are identified above; the remaining target entities are planned.

## Current financial capture subset

```mermaid
erDiagram
    BANKS ||--o{ BANK_BRANCHES : contains
    BANK_BRANCHES ||--o{ SHG_LOANS : lends
    SHG_GROUPS ||--o{ SHG_LOANS : registers
    SHG_LOANS ||--|{ LOAN_TERM_VERSIONS : retains
    SHG_LOANS ||--o{ LOAN_SCHEDULE_VERSIONS : captures
    LOAN_TERM_VERSIONS ||--o{ LOAN_SCHEDULE_VERSIONS : sources
    LOAN_SCHEDULE_VERSIONS ||--|{ LOAN_SCHEDULES : contains
    USERS ||--o{ IDEMPOTENCY_RECORDS : owns
```

The database requires initial terms on registration commit and same-loan references for schedule terms, installment headers and latest pointers. Capture APIs require at least one installment. Latest pointers mean captured versions; they do not denote approval. The remaining diagrams describe the broader target.

## Identity and organizational scope (target)

```mermaid
erDiagram
    USERS ||--o{ USER_ROLES : receives
    ROLES ||--o{ USER_ROLES : defines
    ROLES ||--o{ ROLE_PERMISSIONS : grants
    PERMISSIONS ||--o{ ROLE_PERMISSIONS : catalogues
    USERS ||--o{ USER_GROUP_ASSIGNMENTS : holds
    ROLES ||--o{ USER_GROUP_ASSIGNMENTS : bounds
    SHG_GROUPS ||--o{ USER_GROUP_ASSIGNMENTS : scopes
    USERS ||--o{ USER_GEOGRAPHY_ASSIGNMENTS : holds
    ROLES ||--o{ USER_GEOGRAPHY_ASSIGNMENTS : bounds
    GEOGRAPHICAL_UNITS ||--o{ USER_GEOGRAPHY_ASSIGNMENTS : scopes
    USERS ||--o{ USER_ORGANIZATION_ASSIGNMENTS : holds
    ROLES ||--o{ USER_ORGANIZATION_ASSIGNMENTS : bounds
    GEOGRAPHICAL_UNITS o|--o{ GEOGRAPHICAL_UNITS : parents
    GEOGRAPHICAL_UNITS ||--o{ SHG_GROUPS : locates
    MEMBERS o|--o| USERS : optionally_links
    MEMBERS ||--o{ GROUP_MEMBERSHIPS : joins
    SHG_GROUPS ||--o{ GROUP_MEMBERSHIPS : contains
```

A user may have many roles and scoped grants, but each grant binds one role to one scope and validity interval. Every access requires an effective user-role assignment as well as a scope grant for that role. A member can exist with no account; an account may have no member link. Parentless geographical roots are permitted, cycles are forbidden, and exact State/Panchayat inclusion awaits confirmation. Membership and assignment histories are independent of current group staff displays.

## Loans and approved repayment history

```mermaid
erDiagram
    BANKS ||--o{ BANK_BRANCHES : contains
    BANK_BRANCHES ||--o{ SHG_LOANS : lends
    SHG_GROUPS ||--o{ SHG_LOANS : borrows
    SHG_LOANS ||--o{ LOAN_TERM_VERSIONS : retains
    SHG_LOANS ||--o{ LOAN_SCHEDULE_VERSIONS : retains
    LOAN_TERM_VERSIONS ||--o{ LOAN_SCHEDULE_VERSIONS : informs
    LOAN_SCHEDULE_VERSIONS ||--o{ LOAN_SCHEDULES : contains
    SHG_LOANS ||--o{ REPAYMENT_SUBMISSIONS : receives
    REPAYMENT_SUBMISSIONS ||--o{ REPAYMENT_SUBMISSION_REVISIONS : retains
    REPAYMENT_SUBMISSION_REVISIONS ||--o{ PAYMENT_VERIFICATIONS : reviewed
    REPAYMENT_SUBMISSION_REVISIONS ||--o{ PAYMENT_APPROVALS : decided
    PAYMENT_VERIFICATIONS ||--o{ PAYMENT_APPROVALS : supports
    PAYMENT_APPROVALS ||--o| FINANCIAL_LEDGER_ENTRIES : posts
    FINANCIAL_LEDGER_ENTRIES ||--o{ REPAYMENT_ALLOCATIONS : distributes
    LOAN_SCHEDULES ||--o{ REPAYMENT_ALLOCATIONS : receives
    FINANCIAL_LEDGER_ENTRIES o|--o| FINANCIAL_LEDGER_ENTRIES : compensates
    FINANCIAL_LEDGER_ENTRIES ||--o{ PAYMENT_REVERSALS : requested
    SHG_LOANS ||--o{ LOAN_CLOSURES : reviewed
    LOAN_CLOSURES ||--o{ LOAN_CLOSURE_REVIEWS : retains
    SHG_LOANS ||--o{ BANK_BALANCE_OBSERVATIONS : evidences
    BANK_BALANCE_OBSERVATIONS ||--o{ RECONCILIATION_REVIEWS : reviewed
```

Approval decisions include rejects/returns, so many have no posting. Exactly one original posting exists for an approved submission; a compensating posting references the original and an authorized reversal decision, not a second payment approval. The diagram's approval-to-posting relation applies to original payment postings. Full reversal is the proposed initial model; partial reversal requires a different cap/uniqueness design and client confirmation.

Each allocation references one installment and one ledger posting of the same loan. Many payments may fund one installment, and one approved payment may fund many installments. All allocations preserve principal/interest/charge components. No allocation algorithm is implied by this relationship. Schedule revisions do not mutate referenced historical installments.

## Evidence and operational records

```mermaid
erDiagram
    REPAYMENT_SUBMISSION_REVISIONS ||--o{ REPAYMENT_EVIDENCE : attaches
    ATTACHMENTS ||--o{ REPAYMENT_EVIDENCE : stores
    LOAN_CLOSURES ||--o{ CLOSURE_EVIDENCE : attaches
    ATTACHMENTS ||--o{ CLOSURE_EVIDENCE : stores
    SHG_GROUPS ||--o{ FOLLOW_UP_ACTIVITIES : tracks
    SHG_LOANS o|--o{ FOLLOW_UP_ACTIVITIES : concerns
    USERS ||--o{ NOTIFICATIONS : receives
    USERS ||--o{ AUDIT_LOGS : acts
```

System-originated audit events may have no human actor and must carry an explicit system identity/action source. Audit entity identifiers are descriptive references rather than a polymorphic integrity mechanism; authoritative financial relationships use real FKs. Attachment links are typed, immutable when used as approved evidence, and never imply public access. Notifications contain minimal text and reauthorize the target record on navigation.

## Aggregate boundaries

Users, groups, members, bank branches, loans, repayment submissions, closure requests and role definitions are independently versioned aggregates. Financial concurrency is coordinated through the loan row even across submission aggregates. Approval is a use case across aggregates within one database transaction. Financial rows survive account deactivation, member exit, scope expiry and loan closure. Relationships must not use cascading removal across these histories.
