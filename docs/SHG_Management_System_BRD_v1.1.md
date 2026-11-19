# Business Requirements Document (BRD)

# SHG Management & Bank Loan Monitoring System

**Document version:** 1.1\
**Status:** Draft for client validation\
**Project type:** Web-based application\
**Initial capacity:** Up to 500 users\
**Future capacity:** Expandable as adoption grows\
**Languages:** Tamil and English\
**Currency:** Indian Rupee (INR)

------------------------------------------------------------------------

## 1. Technology Stack

  -----------------------------------------------------------------------
  Layer                               Technology
  ----------------------------------- -----------------------------------
  Backend language                    Java 17

  Backend framework                   Spring Boot 4.x, on a Java
                                      17-compatible supported release

  Backend security                    Spring Security

  Persistence                         Spring Data JPA / Hibernate

  Frontend                            Angular 20

  skills                             uses SWISS style  for frontend

  Frontend language                   TypeScript version compatible with
                                      Angular 20

  Database                            PostgreSQL

  Database migrations                 Flyway

  API style                           REST APIs using JSON

  Build tools                         Maven (backend), Angular CLI
                                      (frontend)

  Deployment                          Docker and Docker Compose

  Web server / reverse proxy          Nginx

  CI/CD                               GitHub Actions

  Hosting                             VPS

  Monitoring                          Application logs, health checks,
                                      and database monitoring(log4j)
  -----------------------------------------------------------------------

**Version constraints:** Pin the exact Spring Boot 4.x maintenance
release that supports Java 17, and pin Node.js and TypeScript versions
supported by Angular 20. Do not upgrade the project to Java 21 or
Angular 21 without an explicit project decision.

## 2. Project Overview

### 2.1 Purpose

The SHG Management & Bank Loan Monitoring System is a centralized web
application for managing Self-Help Groups (SHGs), group leaders,
members, field staff, bank loans, repayment schedules, payment
submissions, verification, approval, overdue follow-up, and loan
closure.

Administrators will have organization-wide visibility. SHG leaders will
access only their assigned groups. Members, when member login is
enabled, will access only their own permitted information. COs,
Assistants, and CRPs will receive configurable permissions and access
only the groups or operational areas assigned to them.

### 2.2 Business Objectives

1.  Maintain a centralized register of SHG groups and members.
2.  Assign leaders and field staff to groups or geographical areas.
3.  Record bank loans taken by SHG groups.
4.  Maintain loan terms, installment schedules, due dates, and balances.
5.  Record repayments and supporting evidence.
6.  Separate payment submission, verification, and approval.
7.  Identify upcoming and overdue installments.
8.  Maintain follow-up and reminder history.
9.  Verify and record loan settlement and closure.
10. Provide dashboards, reports, and audit history.
11. Support Tamil and English interfaces.
12. Provide a secure foundation that can scale beyond the initial 500
    users.

## 3. Scope

### 3.1 Initial Release Scope

-   Authentication and user management.
-   Dynamic role and permission management.
-   SHG group management.
-   Member management.
-   Geographical and staff assignments.
-   Bank and bank-loan registration.
-   Loan repayment schedule management.
-   Repayment submission, verification, and approval.
-   Outstanding and overdue tracking.
-   Follow-up and in-app notifications.
-   Loan closure workflow.
-   Dashboards and operational reports.
-   Audit logging.
-   Tamil and English localization.

### 3.2 Proposed Later Enhancements

-   Individual member login.
-   SHG savings and contribution ledger.
-   Internal loans issued by an SHG to its members.
-   SMS and WhatsApp notifications.
-   Bank statement import and reconciliation.
-   Offline data capture and synchronization.
-   Mobile application.
-   Advanced analytics and external integrations.

These later features should be considered in the data model where
practical, but should not be assumed to be part of the first release
until the client confirms them.

## 4. User Roles and Access Control

The initial role categories are:

1.  Admin
2.  SHG Leader
3.  SHG Member
4.  CO (Community Organizer --- confirm the organization's definition)
5.  Assistant
6.  CRP (Community Resource Person --- confirm the organization's
    definition)

### 4.1 Admin

Admin has organization-wide access, subject to the permissions assigned
to their account.

Responsibilities:

-   View all SHG groups and associated records.
-   Create and manage groups.
-   Register and manage users.
-   Assign roles and permissions.
-   Assign leaders and field staff.
-   Register and manage bank-loan records.
-   View repayment schedules and transaction history.
-   Review payment submissions.
-   Approve, reject, or return verified transactions when authorized.
-   Review overdue groups and follow-up activities.
-   Review reports and audit history.
-   Approve loan closure requests when authorized.
-   Configure operational settings.

The system should support more than one administrative role. A user with
a limited administrative role must not automatically receive every admin
permission.

### 4.2 SHG Leader

-   View assigned SHG group(s) only.
-   View members belonging to assigned groups.
-   View group bank-loan information.
-   View repayment schedules, payment history, and outstanding amounts.
-   View upcoming and overdue installments.
-   Submit repayment information if granted permission.
-   View group-level reports and notifications.

A leader cannot access another group's data by changing an ID in a URL
or API request. A leader cannot approve their own payment submission.

### 4.3 SHG Member

Member login is proposed for a later phase unless the client confirms it
is required in the first release.

When enabled, a member can:

-   View their own profile.
-   View permitted group information.
-   View their own savings or loan information, if those modules are
    enabled.
-   View their own payment history and due information, where
    applicable.

Members must not see other members' personal or financial information.

### 4.4 CO --- Community Organizer

Proposed responsibilities:

-   View assigned geographical areas or groups.
-   Monitor group and loan status.
-   Review upcoming and overdue repayments.
-   Coordinate with leaders and Assistants.
-   Record follow-up activities.
-   View permitted operational reports.

The exact CO workflow and approval authority must be confirmed with the
client.

### 4.5 Assistant

Proposed responsibilities:

-   View assigned groups.
-   View loan and installment details.
-   Record repayments and payment details.
-   Enter transaction references and receipt information.
-   Upload supporting proof.
-   Submit payments for verification.
-   View submission, verification, and approval status.
-   Record follow-up activity if permitted.

An Assistant must not approve their own submitted payment. Whether
Assistants can verify payments submitted by other users must be
configurable and confirmed.

### 4.6 CRP --- Community Resource Person

Proposed responsibilities:

-   View assigned groups or geographical areas.
-   Monitor repayment progress.
-   Identify groups requiring follow-up.
-   Record field visits and follow-up outcomes.
-   View permitted group-level operational information.

The exact CRP responsibilities and access scope must be confirmed with
the client.

## 5. Dynamic Role-Based Access Control (RBAC)

The system shall support configurable roles and permissions through an
Admin interface.

### 5.1 Permission Examples

-   `GROUP_VIEW`
-   `GROUP_CREATE`
-   `GROUP_UPDATE`
-   `GROUP_ASSIGN`
-   `MEMBER_VIEW`
-   `MEMBER_CREATE`
-   `MEMBER_UPDATE`
-   `LOAN_VIEW`
-   `LOAN_CREATE`
-   `LOAN_UPDATE`
-   `REPAYMENT_RECORD`
-   `REPAYMENT_VERIFY`
-   `REPAYMENT_APPROVE`
-   `REPAYMENT_REJECT`
-   `REMINDER_SEND`
-   `FOLLOWUP_RECORD`
-   `REPORT_VIEW`
-   `REPORT_EXPORT`
-   `LOAN_CLOSURE_REQUEST`
-   `LOAN_CLOSURE_APPROVE`
-   `USER_MANAGE`
-   `ROLE_MANAGE`

### 5.2 Authorization Requirements

-   Permissions must be enforced by Spring Security and backend
    service-layer checks.
-   Frontend route guards and hidden menu items are usability controls,
    not security boundaries.
-   Authorization must check both the permission and the user's assigned
    data scope.
-   Group and geographical assignments must be represented explicitly.
-   Privileged role or permission changes must be audited.
-   Users must be deactivated without deleting their historical actions.
-   Sensitive actions should require a reason or supporting reference
    where appropriate.
-   The system must prevent a user from approving a transaction they
    submitted, unless an explicitly approved business policy allows it.
    The recommended default is to prohibit self-approval.

## 6. Geographical and Staff Assignment

The proposed organizational hierarchy is:

**District → Block → Village → SHG Group**

The system should maintain master data for the applicable geographical
levels.

Admin can:

-   Create or maintain geographical master records.
-   Assign COs, Assistants, and CRPs to permitted areas or groups.
-   Assign leaders to SHG groups.
-   Change assignments with an effective date and audit history.

A user may be assigned to multiple groups where business rules permit.
The system must not infer access from a job title alone; access must
come from explicit role permissions and assignments.

## 7. SHG Group Management

### 7.1 Group Registration

Proposed fields:

  Field                 Description
  --------------------- ------------------------------------------
  Group ID              System-generated unique identifier
  Group Code            Human-readable unique reference
  Group Name            SHG group name
  Registration Number   Optional external registration reference
  Formation Date        Date the group was formed
  Village               Village
  Panchayat             Panchayat, if applicable
  Block                 Block
  District              District
  State                 State
  Group Leader          Assigned leader
  Assigned CO           Assigned Community Organizer
  Assigned Assistant    Assigned Assistant
  Assigned CRP          Assigned CRP
  Group Status          Draft, Active, Inactive, or Closed
  Created By            User who created the record
  Created At            Creation timestamp

### 7.2 Group Details Screen

The group details page should provide:

-   Group profile and geographical details.
-   Leader details.
-   Member list and contact details, subject to permissions.
-   Assigned field staff.
-   Bank-loan records.
-   Repayment schedules.
-   Approved repayment history.
-   Outstanding and overdue amounts.
-   Pending payment workflow items.
-   Follow-up history.
-   Loan closure history.
-   Relevant audit events.

### 7.3 Group Status

Suggested group statuses:

-   Draft
-   Active
-   Inactive
-   Closure Pending
-   Closed

Loan status must be managed separately from group status. Closing one
bank loan must not automatically close or deactivate the SHG group.

## 8. Member Management

### 8.1 Member Registration

Proposed fields:

  Field              Description
  ------------------ --------------------------------------------
  Member ID          System-generated unique identifier
  Member Name        Full name
  Mobile Number      Primary contact
  Alternate Mobile   Optional
  Address            Residential address
  Village            Village
  Date of Birth      Only if necessary for the business purpose
  Joining Date       Date joined the group
  Member Status      Active, Inactive, or Exited
  Group              Associated SHG group
  Created By         User who registered the member
  Created At         Creation timestamp

### 8.2 Membership Rules

-   A person and their login account must be separate concepts.
-   A member does not need a login account merely to be registered in a
    group.
-   Membership must have a start date and, where relevant, an end date.
-   The application must preserve historical transactions when a member
    exits.
-   Member contact and identity information must be visible only to
    authorized users.
-   Duplicate member and membership checks must be defined using
    suitable business identifiers. Mobile number alone should not be
    treated as a universally reliable identity key.

## 9. Bank and Loan Management

### 9.1 Bank Master

Maintain bank and branch information separately so that loan records can
reference a consistent bank master.

### 9.2 Loan Registration

When an SHG group receives a bank loan, an authorized user can register
the loan.

Proposed fields:

  Field                         Description
  ----------------------------- -----------------------------------------
  Loan ID                       System-generated loan identifier
  Group ID                      Borrowing SHG group
  Bank                          Lending bank
  Branch                        Lending branch
  Bank Loan Account Reference   External bank reference
  Sanctioned Amount             Amount sanctioned
  Disbursed Amount              Amount actually disbursed
  Sanction Date                 Loan sanction date
  Disbursement Date             Actual disbursement date
  Tenure                        Loan duration
  Installment Frequency         Monthly or other agreed frequency
  Installment Amount            Scheduled installment amount
  Interest Rate                 Applicable interest rate
  Interest Method               As stated in bank terms
  First Due Date                First installment due date
  Final Due Date                Expected final due date
  Loan Status                   Draft, Active, Overdue, Settled, Closed

### 9.3 Loan Rules

-   One SHG group may have multiple loans, including multiple active
    loans if the client permits.
-   Sanctioned amount and disbursed amount must be separate.
-   Loan terms must be retained as agreed at registration.
-   Changes to loan terms must be authorized, effective-dated, and
    audited.
-   The bank's official repayment schedule or statement should be the
    source of truth for external bank obligations.
-   The system must support different interest and repayment methods
    rather than hard-coding one formula.

## 10. Repayment Schedule Management

The application should store the expected installments for each loan.

Each installment should contain:

-   Loan reference.
-   Installment number.
-   Due date.
-   Scheduled principal.
-   Scheduled interest.
-   Other permitted charges, if applicable.
-   Total scheduled amount.
-   Amount allocated from approved repayments.
-   Remaining amount due.
-   Installment status.

Suggested statuses:

-   Upcoming
-   Due
-   Partially Paid
-   Paid
-   Overdue
-   Rescheduled, where authorized

The schedule must support partial payments, multiple payments against an
installment, and advance payments only according to the agreed bank
terms.

### 10.1 Example

  ---------------------------------------------------------------------------
  Installment   Due Date            Scheduled       Allocated       Remaining
                                       Amount         Payment 
  ------------- ------------- --------------- --------------- ---------------
  1             05-Jan-2027            ₹5,000          ₹5,000              ₹0

  2             05-Feb-2027            ₹5,000          ₹2,000          ₹3,000

  3             05-Mar-2027            ₹5,000              ₹0          ₹5,000
  ---------------------------------------------------------------------------

This is an illustrative example only. Actual allocation must follow the
bank's repayment rules.

## 11. Repayment Recording, Verification, and Approval

### 11.1 Payment Submission

An authorized Assistant or other permitted user records a repayment.

Required information:

-   SHG group.
-   Loan.
-   Payment date.
-   Amount.
-   Payment mode.
-   Bank transaction reference, where available.
-   Receipt number, where available.
-   Supporting proof or document, where applicable.
-   Remarks.
-   Submitted by.
-   Submission timestamp.

Initial status: `SUBMITTED`.

### 11.2 Verification

The assigned verifier checks:

-   Group and loan reference.
-   Payment date and amount.
-   Transaction or receipt reference.
-   Supporting proof.
-   Whether the payment has already been recorded.

The verifier can:

-   Verify.
-   Reject with a mandatory reason.
-   Return for correction.

Verification does not itself update the official loan balance.

### 11.3 Approval

An authorized approver reviews verified transactions.

The approver can:

-   Approve.
-   Reject with a mandatory reason.
-   Return for clarification.

On approval, the system must atomically:

1.  Mark the repayment as approved.
2.  Create the official financial ledger entry.
3.  Allocate the payment to the relevant installment or installments.
4.  Recalculate the outstanding amount.
5.  Update installment status.
6.  Record the approver and timestamp.
7.  Create an audit event.
8.  Generate relevant notifications.

### 11.4 Payment Status Lifecycle

Recommended lifecycle:

`DRAFT → SUBMITTED → VERIFIED → APPROVED`

Alternative transitions:

-   `SUBMITTED → RETURNED_FOR_CORRECTION`
-   `SUBMITTED → REJECTED`
-   `VERIFIED → RETURNED_FOR_CORRECTION`
-   `VERIFIED → REJECTED`
-   `APPROVED → REVERSED`, through a separate authorized reversal
    process.

Approved transactions must not be silently edited or deleted.

### 11.5 Duplicate and Concurrent Submission Protection

-   Use unique internal transaction identifiers.
-   Apply idempotency controls to payment submission and approval
    operations.
-   Check external bank references for possible duplicates.
-   Handle concurrent approvals safely using database transactions and
    appropriate locking or optimistic concurrency controls.
-   Preserve the original transaction and its reversal/correction
    references.

A bank reference may be unavailable for some payment methods, so
duplicate detection must support more than one validation rule.

## 12. Outstanding and Overdue Calculations

The system should calculate the remaining scheduled amount from approved
payment allocations.

At a minimum:

**Installment outstanding = Scheduled installment amount − Approved
amount allocated**

An installment is overdue when its due date has passed and an amount
remains outstanding, subject to any approved grace-period policy.

The system must distinguish:

-   Scheduled installment amount.
-   Approved amount paid.
-   Remaining installment amount.
-   Outstanding principal.
-   Outstanding interest.
-   Other charges.
-   Total bank-reported outstanding amount, where imported or manually
    reconciled.

The application must not treat the sum of remaining installments as
necessarily identical to the bank's current loan settlement balance. The
bank's statement is required for authoritative reconciliation.

## 13. Reminder and Follow-up Management

### 13.1 Reminder Events

-   Upcoming installment.
-   Installment due.
-   Overdue installment.
-   Payment awaiting verification.
-   Payment awaiting approval.
-   Rejected payment requiring correction.
-   Loan closure pending.

### 13.2 Follow-up Records

Maintain:

-   Group and loan reference.
-   Follow-up date.
-   Assigned staff member.
-   Contact or visit method.
-   Outcome.
-   Remarks.
-   Next follow-up date.
-   Created timestamp.

### 13.3 Notification Channels

Initial release:

-   In-app notifications.
-   Dashboard alerts.

Later enhancements:

-   SMS integration.
-   WhatsApp Business integration, subject to provider requirements and
    user consent.

Reminder frequency, escalation rules, quiet hours, and notification
history must be configurable.

## 14. Loan Settlement and Closure

### 14.1 Closure Eligibility

A loan can be submitted for closure review when:

-   All required installments and charges are settled.
-   No unresolved repayment transactions remain.
-   The outstanding balance has been reconciled.
-   Required bank settlement or closure evidence is available.

A calculated zero balance alone is not sufficient proof of formal bank
closure.

### 14.2 Closure Workflow

1.  Authorized staff initiates a closure request.
2.  Supporting bank statement or closure document is uploaded.
3.  Authorized verifier reviews the evidence.
4.  Admin or authorized approver approves or rejects the request.
5.  On approval, the loan status becomes `CLOSED`.
6.  Closure reference, date, evidence, and approver are retained.

### 14.3 Group and Loan Status Separation

A group may have multiple loans or continue operating after one loan is
closed.

Therefore:

-   Loan status: Active, Overdue, Settled, Closed.
-   Group status: Draft, Active, Inactive, Closure Pending, Closed.

Closing a loan must not automatically close the group.

## 15. Dashboards

### 15.1 Admin Dashboard

Organization-wide metrics:

-   Total SHG groups.
-   Active groups.
-   Groups with active bank loans.
-   Groups with overdue installments.
-   Groups awaiting verification.
-   Groups awaiting approval.
-   Total sanctioned amount.
-   Total disbursed amount.
-   Total approved repayments.
-   Total outstanding amount.
-   Loans closed in the selected period.

Filters:

-   District.
-   Block.
-   Village.
-   CO.
-   Assistant.
-   CRP.
-   Group status.
-   Loan status.
-   Date range.

Group list columns:

-   Group code and name.
-   Village.
-   Leader.
-   Bank and loan reference.
-   Installment amount.
-   Outstanding amount.
-   Next due date.
-   Overdue amount.
-   Loan status.

### 15.2 SHG Leader Dashboard

-   Assigned group profile.
-   Member count.
-   Active loans.
-   Installment schedule.
-   Approved payment history.
-   Outstanding amount.
-   Overdue amount.
-   Pending workflow items.
-   Recent group activity.

### 15.3 Assistant Dashboard

-   Assigned groups.
-   Upcoming installments.
-   Payments to record.
-   Submitted payments.
-   Pending verification.
-   Rejected or returned payments.
-   Recent activity.

### 15.4 CO and CRP Dashboards

-   Assigned groups.
-   Upcoming and overdue installments.
-   Repayment performance.
-   Follow-up tasks.
-   Group-level operational summaries.

### 15.5 Member Dashboard

If enabled:

-   Personal profile.
-   Permitted group information.
-   Personal savings information, if available.
-   Personal loan information, if applicable.
-   Personal payment history.
-   Upcoming personal dues, if applicable.

## 16. Reports and Exports

### Group Reports

-   All groups.
-   Active and inactive groups.
-   Group member lists.
-   Group loan details.
-   Group repayment history.

### Loan Reports

-   Active loans.
-   Closed loans.
-   Upcoming installments.
-   Overdue loans.
-   Outstanding balances.
-   Disbursement history.

### Payment Reports

-   Daily and monthly repayments.
-   Pending verification.
-   Pending approval.
-   Approved payments.
-   Rejected and reversed transactions.

### Operational Reports

-   CO-wise group reports.
-   Assistant-wise payment activity.
-   CRP-wise group monitoring.
-   Follow-up history.
-   User activity reports.

Reports should support appropriate PDF and spreadsheet/CSV exports.
Export permissions and sensitive-data restrictions must be enforced on
the backend.

## 17. Audit and Financial Controls

Audit records should capture:

-   Actor user ID.
-   Role at the time of action.
-   Action.
-   Entity type and identifier.
-   Previous and new values where appropriate.
-   Timestamp.
-   Reason or remarks.
-   Approval or reversal reference.

Audit events should cover:

-   User and permission changes.
-   Group and member changes.
-   Loan creation and term changes.
-   Repayment submission.
-   Verification and approval.
-   Rejection and reversal.
-   Loan closure.

The application should use an append-only audit approach for important
financial events. Database and operational controls should restrict
unauthorized modification of audit records.

## 18. Proposed Database Entities

The following is the initial conceptual entity list. The final ER
diagram and schema must be validated against confirmed business
workflows.

  Entity                     Purpose
  -------------------------- ---------------------------------------------
  users                      Login accounts
  roles                      Role definitions
  permissions                Available permissions
  role_permissions           Role-to-permission mapping
  user_group_assignments     Explicit user-to-group assignments
  geographical_units         District, block, and village hierarchy
  shg_groups                 SHG group profiles
  members                    Individual member profiles
  group_memberships          Member-to-group relationship and history
  banks                      Bank master
  bank_branches              Branch master
  shg_loans                  SHG bank loan accounts
  loan_schedules             Expected installments
  repayment_submissions      Submitted repayment information
  repayment_allocations      Approved payment allocation to installments
  payment_verifications      Verification decisions and history
  payment_approvals          Approval and rejection history
  financial_ledger_entries   Official financial postings and reversals
  loan_closures              Loan closure requests and decisions
  follow_up_activities       Field follow-up records
  notifications              In-app notification history
  attachments                Payment and closure documents
  audit_logs                 Administrative and financial audit events

Potential future entities, if confirmed:

-   savings_accounts
-   savings_transactions
-   internal_member_loans
-   internal_loan_schedules
-   cashbook_entries
-   bank_reconciliations

### 18.1 Database Design Principles

-   Use relational foreign keys and constraints.
-   Use `NUMERIC`/decimal types for monetary values, never
    floating-point types.
-   Use unique references for financial transactions.
-   Preserve historical membership and assignment records.
-   Use appropriate indexes for group, member, loan, status, and date
    filters.
-   Use Flyway for version-controlled schema migrations.
-   Use database transactions for financial operations.
-   Use optimistic locking or appropriate row locking for concurrent
    financial updates.
-   Store timestamps consistently and define the business-date and
    timezone policy.
-   Do not rely solely on a cached balance field; provide reconciliation
    against the financial ledger.

## 19. Non-Functional Requirements

### 19.1 Performance

-   Support at least 500 registered users initially.
-   Support expected concurrent usage, to be established through load
    testing.
-   Use pagination and server-side filtering for large lists.
-   Optimize reporting queries and database indexes.
-   Establish measurable API response-time targets and validate them
    under representative load.

### 19.2 Security

-   HTTPS for all public application traffic.
-   Secure password hashing.
-   Backend-enforced authorization.
-   Role and group-level data isolation.
-   Secure session or token lifecycle.
-   Login rate limiting.
-   Input validation.
-   Secure file upload validation and access control.
-   Restricted exports.
-   Secrets excluded from source control.
-   Security and dependency checks in CI/CD.

### 19.3 Reliability

-   Automated database backups.
-   Backup storage separate from the VPS.
-   Regular restore tests.
-   Application health checks.
-   Centralized logs.
-   Documented deployment rollback.
-   Documented incident and recovery procedures.

### 19.4 Scalability

The initial architecture will use one Spring Boot modular monolith and
one PostgreSQL database.

Future scaling options:

-   Increase VPS CPU, RAM, and storage.
-   Optimize database queries and indexes.
-   Introduce connection pooling.
-   Move attachments to object storage.
-   Move scheduled notification workloads to background processing.
-   Add backend instances behind a load balancer.
-   Introduce read replicas or additional infrastructure only when
    measured workload requires them.

Microservices and Kubernetes are not required for the initial release.

### 19.5 Localization

-   Tamil and English interface.
-   Per-user language preference.
-   Unicode-compatible text storage.
-   Localized validation and error messages.
-   Consistent date and INR currency formatting.
-   Reports available in the required language where feasible.

## 20. Deployment Architecture

The initial deployment target is a VPS.

Proposed deployment flow:

1.  Angular 20 production build is served as static content by Nginx.
2.  Nginx terminates HTTPS and reverse-proxies API requests.
3.  Spring Boot 4.x application runs on Java 17.
4.  PostgreSQL stores application and financial data.
5.  Docker Compose manages application services.
6.  GitHub Actions builds, tests, and deploys approved releases.
7.  Database backups are stored outside the VPS.
8.  Monitoring covers application health, disk space, database
    availability, and backup success.

### 20.1 Initial VPS Planning

A VPS around 2 vCPU and 4 GB RAM may be a starting point for a small
deployment, subject to load testing and the database hosting
arrangement.

The production design must account for:

-   CPU and RAM.
-   Persistent disk capacity.
-   Database resource requirements.
-   Firewall and SSH security.
-   HTTPS certificates.
-   Environment-specific secrets.
-   Backup retention.
-   Recovery time and recovery point objectives.
-   Monitoring and alerts.

The target monthly hosting budget is ₹1,000--₹2,000. Actual feasibility
must be checked against current provider prices, taxes, storage,
backups, and whether PostgreSQL is hosted on the VPS or separately.

## 21. Development Phases

### Phase 1 --- Requirements and Foundation

-   Validate business rules.
-   Confirm roles and permissions.
-   Confirm geographical hierarchy.
-   Define database architecture.
-   Establish backend and frontend project structure.
-   Implement authentication and authorization foundation.

### Phase 2 --- Group and Member Management

-   Group registration and management.
-   Member registration and management.
-   Leader assignment.
-   CO, Assistant, and CRP assignment.
-   Group details and member listing.
-   Group-level data isolation.

### Phase 3 --- Bank and Loan Management

-   Bank and branch master.
-   Loan registration.
-   Loan terms and schedule.
-   Installment generation.
-   Outstanding calculation.

### Phase 4 --- Repayment Workflow

-   Payment submission.
-   Supporting proof upload.
-   Verification.
-   Approval and rejection.
-   Allocation and ledger posting.
-   Reversal and correction.
-   Audit history.

### Phase 5 --- Monitoring and Reporting

-   Upcoming and overdue tracking.
-   Reminders and follow-up.
-   Dashboards.
-   Operational reports.
-   Loan closure workflow.
-   Export controls.

### Phase 6 --- Production Readiness

-   Tamil and English localization.
-   Security testing.
-   Financial calculation testing.
-   Authorization and isolation testing.
-   Concurrent transaction testing.
-   Backup and restore testing.
-   VPS deployment.
-   Monitoring and operational handover.

## 22. Acceptance Criteria

The first production release is acceptable when:

1.  Admin can create and manage SHG groups.
2.  Admin can register members and assign leaders.
3.  Admin can create roles and assign permissions.
4.  Field staff can access only assigned groups or areas.
5.  Leaders can access only their assigned groups.
6.  Member access, when enabled, is restricted to permitted personal
    data.
7.  Authorized users can register bank loans.
8.  Repayment schedules can be maintained and displayed.
9.  Authorized Assistants can submit repayment records.
10. Authorized verifiers can verify, reject, or return submissions.
11. Authorized approvers can approve or reject verified payments.
12. Official financial balances change only after approval and ledger
    posting.
13. Duplicate and concurrent payment processing is controlled.
14. Outstanding and overdue amounts are calculated correctly.
15. Reminders and follow-up history are maintained.
16. Loan closure requires settlement evidence and authorized approval.
17. Closed loans remain available for historical reporting.
18. Financial actions are auditable.
19. Tamil and English interfaces work correctly.
20. Database backups can be restored successfully.
21. The application passes security, access-isolation, and financial
    reconciliation tests.

## 23. Assumptions and Open Questions

The following items require client confirmation before final database
and API design:

1.  Exact organizational meaning and responsibilities of CO, Assistant,
    and CRP.
2.  Whether a group can have multiple leaders.
3.  Whether member login is required in the first release.
4.  Whether the system tracks only bank loans or also internal SHG
    member loans.
5.  Whether savings and contributions are in scope.
6.  Bank interest methods and repayment allocation rules.
7.  Whether repayments are paid directly to the bank or collected by
    field staff.
8.  Which documents or references establish proof of payment.
9.  Who can submit, verify, approve, reject, and reverse payments.
10. Whether partial and advance payments are permitted.
11. Whether multiple active loans per group are permitted.
12. Required bank closure evidence.
13. Whether offline operation is required.
14. Whether SMS or WhatsApp reminders are required.
15. Required government, bank, or organization-specific report formats.
16. Whether a group can be formally closed while other loans or
    obligations remain.
17. Applicable privacy, consent, data retention, and access policies.

## 24. Final Architecture Decision

The first release will use:

-   **Java 17**
-   **Spring Boot 3.x compatible with Java 17**
-   **Angular 20**
-   **PostgreSQL**
-   **Spring Security**
-   **Spring Data JPA / Hibernate**
-   **Flyway**
-   **REST APIs**
-   **Docker and Docker Compose**
-   **Nginx**
-   **GitHub Actions**
-   **VPS hosting**
-   **Modular monolithic architecture**
-   **Dynamic RBAC with explicit group and geographical data scope**
-   **Tamil and English localization**

The system's core design principles are financial correctness,
controlled approval workflows, secure group-level data isolation,
complete auditability, and operational simplicity.

**Document status:** Draft for client validation.\
**Next deliverable:** System Architecture Document (SAD), ER diagram,
detailed database schema, and API specification.\
**Implementation status:** No application code is included in this BRD.
