# Admin user manual

Read the [common guide](COMMON_USER_MANUAL.md) first. Admin duties require the actual management permissions and scope; the account name or role label alone is insufficient. This manual covers application administration. Server provisioning, bootstrap and backup operations belong to the deployment operator and the [operations runbook](../../ops/production/README.md).

## 1. Set up the organization in the right order

Use this sequence: geography → groups → staff permissions/assignments → members → banks/branches → loans/approved schedules → repayment operations. Have bank source documents and independent staff available before starting financial processing. On staging, use only training data.

## 2. Create geography

1. Open **Geography → Create area**.
2. Enter a unique **Code**, **Name** and **Type**.
3. Create the hierarchy in order: **STATE → DISTRICT → BLOCK → PANCHAYAT → VILLAGE**. Select the appropriate **Parent area** for each child; a root state has no parent.
4. Enter a reason, then **Review → Confirm**.
5. Verify the saved area. Use **Open → Edit area** for a permitted correction, preserving its current record version.

Codes use 2–60 letters/numbers/underscores/hyphens, begin with a letter or number and contain no spaces. A group/member village selector accepts areas of type **VILLAGE**, not an arbitrary district or block. If no village is offered, create it before the group.

## 3. Create and maintain an SHG

1. Open **Groups → Create group**.
2. Enter **Code**, **Name** and **Village**. Enter the registration reference and formation date if available. The formation date cannot be in the future.
3. Review and confirm. The initial group is a draft.
4. Open the group and select **Change status → ACTIVE** when authorized to activate it. Confirm the reason.
5. Verify the correct group before using its **Members**, **Membership history**, **Loans** or **Assigned staff** links.

Use **Edit group** to correct editable group details. **Change status** offers ACTIVE/INACTIVE; it does not provide formal group closure or a return to DRAFT. Inactivating a group does not settle its loans. Closing one loan leaves the group and its other loans separate.

## 4. Create a staff account

1. Open **Users → Create user**.
2. Enter a unique **Login**: 3–150 characters, starting with a letter/number; no spaces; `.`, `_`, `@`, `+`, `-` are allowed after the first character.
3. Enter a privately generated **Temporary password** meeting the password policy: at least 12 characters and at most 72 UTF-8 bytes.
4. Add a reason, review and confirm.
5. Deliver the login and temporary password through your approved confidential channel.
6. Assign the intended role/scope using the next section. Account creation alone does not grant business access.

Expected result: the new user must change the temporary password at first login. Do not use a shared Admin account for all operators, and do not put credentials into a reason, ticket or uploaded receipt.

## 5. Configure roles and permissions

1. Open **Roles** and inspect the target role's current permissions.
2. For a custom role, choose **Create role**. Use a code of 3–60 uppercase letters/numbers/underscores, beginning with a letter; provide a name and reason.
3. Open the role and choose **Set permissions**.
4. Select the complete intended permission set. This operation replaces the set; it is not an “add one permission” operation.
5. Keep the current record version, review the full selection and confirm.
6. Use **Edit role** to change its name or **Enabled** state, when allowed.

Use the actual permission list in the role form to choose capabilities. Grant only duties the staff member is authorized to perform. Loan activation, final payment approval, financial reconciliation and final closure require their organization-side capabilities; a group-scoped approval grant cannot replace these.

Important controls:

- You cannot edit the permissions/name/enabled state of a role you currently hold. Use an authorized operator who does not hold the target role. Another person holding the same role is also subject to that rule.
- You cannot delegate permissions beyond your own organization-level authority.
- Changing a role may invalidate affected sessions. Ask users to sign in again.
- The last effective administrator is protected. Do not try to bypass this by renaming roles or sharing an account.

## 6. Assign a role and scope

1. Open **Users**, select the target user and follow **Role assignments**.
2. Select **Assign role** and choose the enabled role.
3. Select **Scope** and complete the fields below.
4. Leave **Valid from** empty to begin at the server's current time, or enter an approved future UTC ISO timestamp. Do not enter a past start time. An optional **Valid until** must be later than the start.
5. Review and confirm. Ask the user to sign in again and verify their visible groups.

| Scope | Entry |
| --- | --- |
| ORGANIZATION | For authorized organization administration. Leave **Group or geography ID** empty; do not select descendants. |
| GROUP | Copy the group's exact **Id** from **Groups → Open** into **Group or geography ID**. Do not select descendants. |
| GEOGRAPHY | Copy the area's exact **Id** from **Geography → Open**. Select **Include geographical descendants** only when the grant should cover child areas too. |

Built-in restrictions: SHG_LEADER assignments are group-only. CO, ASSISTANT and CRP can use group/geographical scope, but not organization scope. SHG_MEMBER assignment is deferred. Use multiple explicit assignments when a staff member legitimately serves multiple groups.

You cannot assign or revoke your own role grants. Choose a different authorized target user. A role with no permissions or no effective assignment still grants no useful access.

To end access to a grant: open the relevant assignment, select **Revoke assignment**, enter the reason and confirm. The historical grant remains recorded. Do not revoke every role when only one group's assignment should end.

## 7. Activate/deactivate accounts

Use **Users → Open → Deactivate user**, verify the current version and record a reason. Use **Activate user** when legitimately restoring the account. Deactivation blocks access; it does not delete the person's historical actions or transfer their pending work.

You cannot deactivate your own account through this workflow. Account activation does not recreate expired/revoked scope assignments or clear all other access restrictions. Check the assignment history separately.

## 8. Assist with password recovery

This needs both organization-level user-management and password-reset authority. Verify the person's identity through your approved process first.

1. Open the active target account in **Users**.
2. Select **Issue password reset**.
3. Use the current account version, enter **Your current password** (the Admin's password) and a non-secret reason.
4. Review and confirm.
5. Record the returned **grant ID**, expiry and **one-time reset token** securely. The token disappears when the dialog is closed and cannot be retrieved later.
6. Privately give the token to the verified user. They use **Have a reset token?** on the login page.

Default validity is short (15 minutes unless deployment configuration changes it); use the actual expiry returned by the app. A newer grant replaces earlier ones. If you close the token without handing it over, issue a new authorized grant rather than looking for a token-history screen.

To cancel a grant: **Revoke password reset**, enter its saved **Reset grant ID**, the current account version, your password and a reason. Revocation does not disable normal login. Reactivate a legitimately disabled account separately before recovery. Self-reset, takeover of more privileged accounts and the sole-Admin shortcut are not supported.

## 9. Members and membership history

1. From the correct group open **Members → Register member**, or open Members and explicitly choose the correct group in the form.
2. Enter the member's name, membership start date and permitted contact/village information. Add an end date only when recording the intended dated membership.
3. Review and confirm; inspect the saved member and membership.
4. Use **Edit member** for name/status changes and **Update contacts** for contact changes. Contacts require additional visibility permission; blank/restricted contact data must not be treated as verified absence.

To end a membership, use the **group's Membership history → Open → End membership**, choosing the correct dated membership. To rejoin, use **Add existing member** with the existing member ID and the new start date. Do not register a duplicate person merely because a previous membership ended. Member ACTIVE/INACTIVE status is separate from membership dates.

## 10. Banks and branches

1. Open **Banks → Create bank**, enter the bank code/name and reason, then confirm.
2. Open that bank and follow **Branches → Create branch**. Enter code/name and available routing/address information.
3. Use **Edit bank** or **Edit branch** to correct details or change **Active**.
4. To recover an inactive entry, select **Include inactive → Apply filters**, open it and set **Active** appropriately.

Check lender/branch identity before loan activation. Deactivating a directory entry is not a transaction reversal or a way to change an existing bank source.

## 11. Loans and financial duties

Follow [Financial operations](FINANCIAL_OPERATIONS_MANUAL.md) for full procedures. Your operating sequence is:

1. Register the loan from bank facts or review the staff-recorded draft.
2. Capture/check its bank-supplied schedule and current terms version.
3. Explicitly **Select allocation mode → MANUAL**, then **Activate loan** against the current versions.
4. Have the recorder upload/scan/submit the repayment; have an independent verifier review it.
5. Prepare or inspect a bank-supported allocation plan. An Admin who prepares a plan cannot give final approval for that draft, including after another preparer replaces the plan.
6. An independent authorized Admin gives the **Final Admin decision**; approved decisions post the ledger.
7. Reconcile imported bank payments/reversals through a different importer/matcher arrangement.
8. Resolve closure eligibility and obtain independent request, verification and final Admin closure decisions.

Registering a loan, recording disbursement facts or activating it is not a repayment posting. Do not count pending payments as official paid amounts. An Admin is also bound by source immutability, scope, version and independence checks.

## 12. Follow-ups and in-app reminders

From **Loans → Open → Follow-ups**, record/assign a contact activity and revise it when necessary. Keep factual outcomes and next-contact dates. **No payment reported** documents an observation; it does not reduce or waive an installment.

From a loan's **Reminders** link:

1. Open **Configure reminders**. Use **Current policy revision = 0** for the first policy; otherwise use the current returned revision.
2. Set **Enabled**, **Minimum interval (hours)**, **Upcoming days** and any approved quiet hours. The policy shows the relevant timezone. Review and confirm.
3. For a manual message use **Send installment reminder** or **Send payment-review reminder**, choosing the permitted recipient and current policy revision.
4. For scheduled delivery open **Scheduled reminders → Configure scheduled reminder**. Select recipient/category, current enrollment revision (`0` for a new enrollment), current policy revision, enabled state and poll interval.
5. Inspect **Reminder history**, **Attempt history** and **Revisions**. Enabling an enrollment does not itself prove a message was delivered.

Scheduled delivery also needs the server worker to be enabled. Changing a policy can require enrollment revisions to reference the new policy. An interval/quiet-hours/no-work/permission check can prevent a delivery; do not bypass cooldowns by repeatedly changing recipients or policies. Only in-app notifications are implemented; no email/SMS is sent by these actions.

## 13. Reports, history and daily checks

Use **Loan report** and **Payment report**, apply permitted filters, then inspect the result. **Export CSV** requires export authority and a reason; it is a retained export action. Store exports privately. Report periods, scope and status filters matter; a filtered total is not the whole organization's total.

Use retained histories for terms, schedules, payments, plans, approval decisions, reversals, bank matches, follow-ups and closure. There is no general user-facing financial-history delete function or standalone audit-log editing screen. Operational audit inspection belongs to an authorized support process; do not ask staff to edit database audit rows.

Daily checks: pending verification/approval, returned claims, overdue scheduled dues, unresolved bank matches, rejected/quarantined evidence, reminder attempts and unusual access reports. The dashboard totals come from approved schedules/net postings, not a lender-certified principal balance.

## 14. Handover and escalation

Keep at least one valid administration path and enough independent staff for financial review. Reassign access through reviewed grants when staff move; do not share a departing user's account. Escalate scanner outages, missing proof, uncertain posting outcomes, contradictory bank sources, unavailable independent approvers and unexplained reconciliation differences. Do not invent interest, allocation priority, discounts or write-offs to make a balance reach zero.
