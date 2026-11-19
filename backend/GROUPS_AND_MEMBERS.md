# Geography, SHG groups and members

Implemented backend slice on Java 17 / Spring Boot 4.1.2 / JUnit 6. No frontend, bank/loan workflows or production deployment is included. The BRD remains unchanged.

## Permissions and setup

V3 adds **GEOGRAPHY_MANAGE** and **MEMBER_CONTACT_VIEW** to the supported permission catalogue, without granting them automatically to any role/account. Existing permissions control group/member view, create and update. GROUP_ASSIGN at organization scope is additionally required to relocate a group to another village.

For a fresh database, deliberately select the desired initial administration/delegation ceiling through the local bootstrap described in [AUTHENTICATION.md](AUTHENTICATION.md). A non-financial setup example is:

```text
--shg.bootstrap.additional-permissions=GEOGRAPHY_MANAGE,GROUP_VIEW,GROUP_CREATE,GROUP_UPDATE,MEMBER_VIEW,MEMBER_CREATE,MEMBER_UPDATE,MEMBER_CONTACT_VIEW
```

Default bootstrap still grants only USER_MANAGE, ROLE_MANAGE and GROUP_ASSIGN. An already bootstrapped administrator does not silently gain the new capabilities; expansion beyond every administrator's existing ceiling requires a separately reviewed operator change. Do not rerun bootstrap against an existing user register.

All new APIs require an authenticated, active, credential-ready account. CSRF applies to writes. Services derive the actor from the server-side session, recheck its version/status inside the transaction and enforce permission plus effective role-bound scope. Role names, residence and membership alone never confer access.

## Geography

| Method / route under `/api/v1` | Contract |
|---|---|
| GET /geographical-units | Scoped, paged units; optional `parentId` |
| GET /geographical-units/{id} | Scoped unit; inaccessible ID returns 404 |
| POST /geographical-units | `{code,name,type,parentId?,reason}`; organization GEOGRAPHY_MANAGE |
| PATCH /geographical-units/{id} | Same fields plus `expectedVersion`; organization GEOGRAPHY_MANAGE |

Supported API types: STATE, DISTRICT, BLOCK, PANCHAYAT, VILLAGE. Parent levels remain flexible because the exact optional hierarchy needs client validation. Cycles are rejected by PostgreSQL triggers, including direct writes; groups must reference a VILLAGE, and a referenced village cannot be retyped. No delete endpoint exists.

Geography readers see the ancestors needed for their assigned groups/areas, plus explicitly included area descendants. They do not automatically see sibling villages or groups. Organization-scoped GEOGRAPHY_MANAGE/GROUP_CREATE/GROUP_VIEW/MEMBER_VIEW can read the corresponding master hierarchy. Geography write authority is organization-scoped in this increment.

Hierarchy and group-location changes take effect immediately and are audited. They can change area-based record visibility; they do not rewrite dated staff assignments or grant permissions from a job title. There is no historical hierarchy editor or scheduled relocation API yet.

## SHG groups

| Method / route | Contract |
|---|---|
| GET /groups | Scoped paged metadata, optional `search` on code/name |
| GET /groups/{id} | Scoped group DTO |
| POST /groups | `{code,name,registrationReference?,formationDate?,villageId,reason}` |
| PATCH /groups/{id} | Same editable fields plus `expectedVersion` |
| POST /groups/{id}/status-changes | `{status,expectedVersion,reason}` |
| GET /groups/{id}/staff | Scoped paged current staff identities/role codes |
| GET /groups/{id}/members | Scoped member profiles, including retained historical people |
| GET /groups/{id}/memberships | Scoped dated membership periods |

Creation currently requires organization-scoped GROUP_CREATE and starts in DRAFT. Scoped GROUP_UPDATE permits profile/status changes in assigned groups. Group relocation also requires explicit organization GROUP_ASSIGN. Formation date cannot be in the future. Status changes can activate/inactivate a DRAFT/ACTIVE/INACTIVE group. Formal CLOSURE_PENDING/CLOSED transitions are blocked until obligations/closure policy is defined; records in those states are read-only through these write APIs. DRAFT/ACTIVE accept enrollment; inactive/closure groups do not.

These are documented implementation defaults for client validation, not an assumed formal group-closure policy. No membership-size cap or minimum leader count is imposed. Typical 10–12 membership is sizing information. Loan lifecycle is not coupled to group status.

Staff is derived from effective direct group or geographical grants for the seeded SHG_LEADER/CO/ASSISTANT/CRP categories, not duplicated group columns. The read projection exposes only user IDs and role codes, not login identifiers, passwords or staff contacts. Custom role/category display expansion, multiple-leader rules and whether leaders must be members remain client questions. Existing guarded role-assignment APIs manage the grants.

## Persons, contacts and memberships

Registering a member creates a person plus a dated membership in one transaction. It does **not** create a login account. No date of birth, national identity or new universal identity key is collected. Mobile is optional and is not unique; names/mobile alone cannot reliably deduplicate people. Use scoped name search to review potential matches and the explicit existing-person enrollment route where appropriate. Automatic duplicate-person identity/merge rules remain unresolved.

| Method / route | Contract |
|---|---|
| GET /members | Scoped profiles; optional `groupId`, `search` on name |
| GET /members/{id} | Scoped profile with conditional contacts |
| GET /members/{id}/memberships | Only membership periods in groups visible through MEMBER_VIEW |
| POST /groups/{id}/members | `{name,mobile?,alternateMobile?,address?,villageId?,startDate,endDate?,reason}` |
| POST /groups/{id}/memberships | `{memberId,startDate,endDate?,reason}` for an existing visible person |
| PATCH /members/{id} | `{name,status,expectedVersion,reason}`; no contact fields |
| PUT /members/{id}/contacts | `{mobile?,alternateMobile?,address?,villageId?,expectedVersion,reason}`; full contact replacement |
| POST /groups/{id}/memberships/{membershipId}/exit | `{endDate,expectedVersion,reason}` |

Registration/enrollment returns `{memberId,membershipId,memberVersion,membershipVersion}`. MEMBER_CREATE must cover the destination group. Entering contact data also requires MEMBER_CONTACT_VIEW in that group. Attaching an existing person additionally requires existing MEMBER_VIEW visibility; a guessed UUID cannot attach an inaccessible person to an assigned group and reveal their data.

### Visibility and personal-data isolation

- Lists and totals are filtered in SQL before pagination. Out-of-scope detail and nested group/member IDs return 404. No frontend filtering is relied on.
- Basic visibility requires MEMBER_VIEW in a linked group. A group roster/profile search cannot reveal another group's members or their count. Member history omits inaccessible groups and their totals.
- Contacts are returned only where MEMBER_VIEW and MEMBER_CONTACT_VIEW both cover a currently effective membership context. A contact permission in another role/group cannot borrow the view role's scope. Historical/future-only records have `contactsVisible:false` and `contacts:null`, even for a broad reader under this conservative baseline.
- Names/status/contact data belong to one person, possibly shared across group histories. Profile edits require MEMBER_UPDATE over **all** that person's linked group contexts, including historical ones. This prevents an assigned leader from mutating personal data used by another, unassigned group.
- Contact edits additionally require MEMBER_CONTACT_VIEW across all linked contexts and currently visible contacts. Contact values are excluded from general operational audit snapshots; the event records that contacts changed. Personal names/status changes retain safe before/after values in restricted audit storage.
- Person states are ACTIVE, INACTIVE and EXITED. Ending one membership does not globally exit/deactivate the person. Marking a person EXITED requires no current/future membership period; new enrollment requires ACTIVE. These constraints do not invent a financial settlement rule.

### Dates and unresolved concurrent membership

Membership uses date intervals **[startDate,endDate)**: start included, end is the first non-member day. A null end is open-ended. `endDate` must follow `startDate`; adjacent periods are permitted. History derives CURRENT, UPCOMING or EXITED from Asia/Kolkata business dates (`shg.business-zone`, default). Approved client date/retention conventions should validate these defaults before production.

PostgreSQL's `btree_gist` extension and a UUID/date-range exclusion constraint prevent overlapping periods for the **same person/group pair**, even through direct inserts or concurrent requests. The migration identity needs permission to install that trusted extension. Production runtime identity does not need migration privileges.

Cross-group overlapping membership is a separate, unanswered business policy. The default configuration is:

```text
shg.membership.concurrent-groups-policy=UNCONFIRMED
```

When another group's period overlaps, UNCONFIRMED rejects new enrollment with 409 `MEMBERSHIP_POLICY_UNCONFIRMED`. After explicit client confirmation, deployment can choose ALLOW or DENY. Non-overlapping historical memberships remain supported. This gate does not overwrite legacy/imported shared-person histories, which still receive the same strict data isolation.

Exiting sets the membership end date once and preserves the row, person and audit history. Corrections to already-ended periods, cancellation of future enrollments, person merging, destructive deletion and savings/internal loans are not enabled.

## Transactions, versions and scope changes

Domain writes acquire the same exclusive policy lock as privileged administration, then enforce current scope and expected row version. Required audit failure rolls the entire operation back, including person-plus-membership registration. Data reads use a shared policy lock so page rows/counts and contact projections cannot race a permission/assignment change or group relocation. These read transactions are intentionally not marked database read-only because PostgreSQL shared row locks require a writable transaction; they do not mutate business records.

This is an initial modular-monolith concurrency strategy, not a claim of unlimited throughput. Measure lock waits under representative load before scaling. No financial posting/concurrency behavior is implemented by this module.

All lists use `{items,page,size,totalElements}`, default 20 and maximum 100, stable server-side ordering. Codes are unique database references; code format is ASCII letters/digits/hyphens/underscores, while names support Tamil/English. Update bodies are explicit DTOs; unknown fields are rejected globally. Registration/profile/contact request entities are never serialized directly. Audit actor IDs come from authentication; no request `createdBy`/status injection is accepted.

## Validation and next phase

Latest clean verification: **63 tests passed (19 unit/service/password/MVC + 44 PostgreSQL-backed), no failures/errors/skips** on Java 17 / Boot 4.1.2 / JUnit 6 and PostgreSQL 17.12. New checks cover list/count/detail isolation, sibling geography privacy, role/scope contact redaction, Tamil data, duplicate phones, retained exits, hidden-person attachment, shared-person edits, exclusion constraints, simultaneous joins, hierarchy cycles, relocation, state/version checks, mass assignment, audit rollback, successful profile/contact edits and scoped staff projection.

See [VALIDATION.md](VALIDATION.md). No live accounts or production databases were created or migrated. Next business slice is bank/branch and bank-loan registration with retained bank terms and bank-issued schedules. Interest/allocation, payment authority and financial closure rules still require confirmation before calculation/posting code.
