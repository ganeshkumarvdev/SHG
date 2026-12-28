# NammaSHG user manuals

Edition 1.0 | Reviewed 7 December 2026 | English

Application: **https://shg.gkbuilds.in**. This edition describes the implemented first release, checked against its screens and server rules. It is an operating guide, not a statement of a bank's interest or settlement policy.

**Handover status:** the website is in staging. Use training records until your organization authorizes live use. Receipt scanning and off-server backup/restore acceptance remain go-live requirements. A visible payment form does not mean the environment is approved for real financial processing.

## Choose your manual

### Illustrated manuals for staff

These are the two shareable manuals. They contain actual application screenshots, simple numbered instructions, task navigation and role limitations.

| Manual | Share or print | Editable copy |
| --- | --- | --- |
| Admin | [Admin PDF](illustrated/NAMMASHG_ADMIN_MANUAL.pdf) | [Admin Word document](illustrated/NAMMASHG_ADMIN_MANUAL.docx) |
| All users including Leader, Assistant, CO and CRP | [All users PDF](illustrated/NAMMASHG_ALL_USERS_MANUAL.pdf) | [All users Word document](illustrated/NAMMASHG_ALL_USERS_MANUAL.docx) |

The shared guide also explains what members can ask staff to do. Member personal login is not enabled. Instructions are English; the application supports switching its interface to Tamil. Screenshots use synthetic training records, never customer data.

### Supporting text references

| Reader / task | Start here |
| --- | --- |
| Every staff user: login, navigation, language, mobile, forms | [Common user manual](COMMON_USER_MANUAL.md) |
| Admin: accounts, permissions, organization setup, controls | [Admin manual](ADMIN_USER_MANUAL.md) |
| SHG Leader: assigned groups, members, loans and payment intake | [SHG Leader manual](SHG_LEADER_USER_MANUAL.md) |
| Assistant: evidence checks, verification and corrections | [Assistant manual](ASSISTANT_USER_MANUAL.md) |
| CO / CRP / other operational staff | [CO, CRP and other staff manual](CO_CRP_AND_OTHER_STAFF_MANUAL.md) |
| SHG Member / someone asking for personal access | [Member access guide](MEMBER_ACCESS_GUIDE.md) |
| Authorized financial operators | [Financial operations manual](FINANCIAL_OPERATIONS_MANUAL.md) |

“User” in these manuals means a staff account using its assigned capabilities. A role name alone does not grant access. The SHG Member role exists in the system design, but member self-service/login assignment is currently deferred.

## Read these rules first

1. Use your own account. Do not share passwords or sign in as another staff member to pass an independence check.
2. Open the correct **group and loan** before recording anything. A group can have multiple independently approved loans.
3. A receipt image/PDF is mandatory before submitting a repayment. Security status **CLEAN** means a file scan passed; it is not financial verification.
4. Only an approved payment posts to the official ledger. Drafts, verification, previews and prepared allocation plans do not reduce dues.
5. Final payment approval is an independent, authorized Admin function. Recorders/editors, the verifier and retained allocation preparers cannot approve their own work.
6. Never change an approved transaction to correct it. Use the authorized full-reversal workflow and, when appropriate, a new corrected payment.
7. Scheduled unpaid amounts are not a bank-certified principal/settlement balance. Use bank evidence for reconciliation and closure.

## How to use this documentation

Button names are shown in **bold** using the English interface. The Tamil toggle translates supported on-screen labels; these manuals themselves are English. Every procedure assumes the action is included in your effective permissions and scope. If a button is absent or access is denied, ask Admin to check your assignment; do not try a different account or invent a record ID.

Each guide includes prerequisites, steps, the expected result and escalation points. Screen layouts can differ between desktop and mobile; use **Menu** or **More** on a small screen. The common **Review → Confirm** procedure applies unless a task explicitly describes a direct view or read action.

Examples beginning with `TRAIN-` are synthetic training records. Do not use sample references or dates for a real bank transaction. No example is an interest calculation rule.

For deployment, backups and server administration, use the separate [operations runbook](../../ops/production/README.md). Staff manuals do not grant server or database access.
