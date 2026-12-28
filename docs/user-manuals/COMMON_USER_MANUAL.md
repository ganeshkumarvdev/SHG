# Common user manual

For all enabled staff accounts. Read your [role guide](README.md#choose-your-manual) afterward.

## 1. Before you start

You need an active account, an assigned role with the required permissions, the correct group/geographical scope and an internet connection. Obtain credentials privately from an authorized Admin. Open **https://shg.gkbuilds.in** and verify the address before entering a password. The current environment is staging; confirm live-use approval with your organization.

## 2. First login and password change

1. Enter **Login** and the temporary **Password** supplied by Admin.
2. Select **Sign in**.
3. If the application opens **Change password**, enter the temporary password in **Current password**.
4. Enter and confirm a new password. Use at least 12 characters and no more than 72 UTF-8 bytes. Tamil and other non-ASCII characters can use multiple bytes; the form explains a length failure.
5. Select **Save password**. You return to the sign-in page.
6. Sign in with the new password.

Expected result: the dashboard opens. A newly created account may still have no operational access until Admin assigns its permissions and scope. A wrong-password message does not prove an account exists or reveal its status.

## 3. Normal login, password changes and logout

Use **Change password** in the sidebar to change your current password. Changing a password returns you to sign-in. Use **Sign out** when finished, especially on shared devices. Closing a tab alone is not a reliable way to sign out.

If a session expires, the server restarts or Admin changes your permissions, the application may return to sign-in. Sign in again and reload the record. Do not assume an unsaved form was saved.

## 4. Forgotten password

This release uses **Admin-assisted recovery**, not an email/SMS reset request.

1. Contact an authorized Admin and follow your organization's identity-check process.
2. Receive a reset token privately. Do not put it in a group chat, screenshot or support ticket.
3. On the login page select **Have a reset token?**
4. Enter **Reset token**, **New password** and **Confirm new password**.
5. Select **Save password**, then sign in normally with the new password.

Tokens are short-lived and single-use. A replacement grant invalidates the old one; account/permission changes can also invalidate it. If it fails, ask Admin for a new authorized recovery grant rather than repeatedly retrying. Recovery does not activate a disabled account or add permissions. A sole Admin cannot use the assisted workflow to issue their own recovery token; escalate to the deployment operator's approved recovery process.

## 5. Navigation

The sidebar contains only the workspaces your current capabilities allow. Common entries include **Dashboard**, **Groups**, **Members**, **Loans**, **Payments**, **Verification**, **Final approvals**, **Loan report**, **Payment report**, **Banks**, **Geography**, **Users** and **Roles**. Missing items are not proof of a system defect: access depends on assignment and permission.

1. Open a list, locate the correct row and select its **Open** button.
2. Read **Record details**, especially the group, loan reference, amount, dates and status.
3. Use the related links on that record to open its child workflow. For example: **Loans → Open → Payments**, or **Payments → Open → Receipt files**.
4. Select **Close** to dismiss record details when finished.

Child links carry the correct record selection. If a page says **Select a record to continue**, return to the parent record and use its link. If an authorized support procedure requires a record ID, copy the exact **Id** from record details. A group code/name is not the same as its internal ID.

## 6. Search, filters, lists and lookups

Where available, enter a search term or choose filters, then select **Apply filters**. Selecting a filter alone does not apply it. Use **Refresh** for current results. **Previous** and **Next** move between pages; an empty first page is not evidence that no record exists outside the current filters or scope.

For banks/branches, **Include inactive → Apply filters** makes inactive records available for an authorized reactivation. Clear a search/filter when a known record is missing. Dropdowns can show **Load more options**; use it if the required permitted option is on a later page.

## 7. Saving a form

Most create/edit/decision forms follow this sequence:

1. Complete required fields marked `*` and read any guidance below them.
2. Enter a factual **Reason** describing why you are making the change. Do not enter passwords, reset tokens or unnecessary personal information in reasons.
3. Select **Review**. This does **not** save the record.
4. Check the review details. Use **Edit** to correct the form or **Cancel** to abandon it.
5. Select **Confirm** once and wait.
6. Check **Saved successfully** and any returned record/revision identifiers, then select **Close**.
7. Refresh/reopen the saved record to verify the intended state.

Read previews show **Preview loaded** and do not themselves approve, import or post anything. Export/download actions save a file instead of creating a financial entry. A successful scan does not mean a payment was submitted or approved.

If the network fails after confirmation, first reopen the record/history to see whether the action completed. Do not immediately create a second payment or new bank reference. Use the unchanged dialog's retry only when appropriate; if the result is uncertain, ask Admin to inspect history.

## 8. Amounts, dates, IDs and version fields

| Field | How to use it |
| --- | --- |
| Amount | Enter plain decimals such as `1000.00`. Do not type `Rs`, commas, negative signs or scientific notation. Use no more than two decimal places. |
| Date | Use the date picker and the actual bank/membership/business date. Reports show an **as-of** business date; do not change a device clock to change dues. |
| Record version / revision | A concurrency check, not a business value to invent. Use the current displayed/prefilled value. On conflict, refresh and reopen the form. |
| Terms/schedule/plan selection | Select the version that belongs to this exact loan/submission. Compare its identifier/revision with record details. |
| First current revision | Some new workflows use `0` when no record exists yet; use the task-specific guide. This is not the version for every subsequent operation. |
| Reason | Explain the actual action using concise business language. It becomes retained history. |

Do not bypass a conflict by increasing a version number until it saves. Another operator may have changed material facts.

## 9. Language, theme and mobile

Use the language button, showing **தமிழ்** or **English**, to switch supported interface text. Use **Dark/Light** in the workspace; the login page uses **Dark mode/Light mode**. These preferences are remembered on that browser; they do not translate saved bank references, member names or uploaded documents.

On a phone, use **Menu** or bottom-navigation **More** to reach other permitted screens. Scroll record details and form dialogs to read all fields before confirming. If **Install app** is offered, follow the browser prompt. Browser/device installation options vary; the website remains usable without installation.

## 10. Online-only operation and updates

When the app shows **Offline**, reconnect before viewing current financial data or saving. The installed PWA may display its public application shell offline, but does not queue financial commands or provide an offline financial record store.

When an update banner appears, finish or deliberately cancel your current form, then use **Reload**. After a deployment you may need to sign in again. Do not repeatedly confirm a payment while the application is reloading or in maintenance.

## 11. Viewing private evidence

Open the relevant **Receipt files** or **Bank evidence** list, choose a CLEAN record and select **View evidence**. JPEG/PNG receipts preview inside the app. For PDF evidence use **Download evidence** or the record's download action, then open it in your PDF reader. Do not expect an embedded PDF viewer.

Downloaded proof and CSV files can contain private information. Store them only in approved locations and remove unnecessary local copies according to your organization's policy. A downloaded file is not evidence that a payment was approved; check the submission and ledger state separately.

## 12. Notifications and daily closing

Open **Notifications**, read a message and use **Open → Mark read** when appropriate. Marking a notification read does not verify a receipt, approve a loan, post a payment or settle dues.

Before signing out, confirm submitted actions in their histories, hand over pending reviews to the appropriate independent staff, and report unexpected balances or access. For errors use the final task in the [illustrated shared guide](illustrated/NAMMASHG_ALL_USERS_MANUAL.pdf).
