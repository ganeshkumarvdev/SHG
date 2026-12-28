"""Build the two illustrated training manuals from reviewed first-release procedures.

Screenshots must come from the isolated acceptance application, never customer data.
Run with Python containing python-docx and Pillow. Export DOCX with Word or LibreOffice.
"""
import json
import re
from pathlib import Path
from PIL import Image, ImageChops
from docx import Document
from docx.shared import Inches, Pt, RGBColor
from docx.oxml import OxmlElement
from docx.oxml.ns import qn

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / 'docs/user-manuals/illustrated'
ASSETS = OUT / 'screenshots'
STATE = json.loads((ROOT / '.local/full-cycle-state.json').read_text())
SOURCE = Path(STATE['report']) / 'screenshots'
OLD = ROOT / 'docs/testing/full-cycle-20261207T020221Z/screenshots'
OUT.mkdir(parents=True, exist_ok=True)
ASSETS.mkdir(exist_ok=True)

def item(title, path, steps, result, image=None, note=None):
    return dict(title=title, path=path, steps=steps, result=result, image=image, note=note)

LOGIN = item('Sign in and change your password', 'Open https://shg.gkbuilds.in', [
    'Get your own login and temporary password privately from Admin. Enter Login and Password, then select Sign in.',
    'On your first visit, enter the temporary password under Current password. Enter and confirm a new password, then select Save password.',
    'Use at least 12 characters. The maximum is 72 UTF-8 bytes; some Tamil characters use more than one byte.',
    'Sign in again with the new password. Use Sign out when you finish, especially on a shared phone.'
], 'The dashboard opens after successful sign in. Ask Admin if no workspaces are available.', 'login',
    'Never give another person your password. Closing a browser tab is not the same as signing out.')

NAV = item('Find a record and save a change', 'Sidebar or mobile Menu or More', [
    'Choose the workspace. Enter a search or filter, then select Apply filters. Use Previous or Next for more records.',
    'Select Open on the correct row. Check the group, loan reference, amount and status in Record details.',
    'Choose the action or a related link. Complete the required fields and write a clear Reason.',
    'Select Review and check the details. Use Edit if needed. Select Confirm once and wait for Saved successfully, then Close.',
    'Reopen or refresh the record to check the saved result. Use Load more options when a dropdown has further choices.'
], 'A saved change appears in the record or its history. Review alone does not save.', 'groups',
    'After a connection failure, check the record and history before retrying. Do not create a second payment to replace a slow response.')

MOBILE = item('Use Tamil and the mobile app', 'Top bar language and theme buttons', [
    'Use the language button to switch between English and Tamil. Use Dark or Light to change the screen appearance.',
    'On a phone, select Menu or More to open other permitted workspaces. Scroll inside a form to reach all fields and its buttons.',
    'If Install app is offered, follow the browser prompt. You can also continue using the website without installing it.',
    'Reconnect whenever Offline is shown. Finish or cancel your current form before using Reload for an application update.'
], 'Your browser remembers the language and appearance choices.', 'mobile-tamil-dark',
    'Internet is required. The installed app does not store financial records for offline work or queue payments. Saved names and bank documents are not translated.')

RECOVER = item('Recover a forgotten password', 'Sign in page then Have a reset token', [
    'Contact Admin and complete your organization\'s identity check. There is no email or SMS password reset in this release.',
    'Receive the one-time reset token privately. On the sign-in page select Have a reset token?',
    'Enter Reset token, New password and Confirm new password. Select Save password, then sign in normally.',
    'If the token is expired, already used or replaced, ask Admin for a new token. Do not send it in a group chat or a support screenshot.'
], 'You can sign in with the new password. Recovery does not add permissions or activate a disabled account.', 'login')

GROUP = item('Create and activate an SHG group', 'Groups then Create group', [
    'Create the correct village in Geography first. Choose Create group and enter Code, Name and Village.',
    'Add the real registration reference and formation date if available. The formation date cannot be in the future.',
    'Use a unique code with 2 to 60 letters, numbers, underscores or hyphens and no spaces. Add a reason, then Review and Confirm.',
    'Open the saved DRAFT group. Choose Change status and ACTIVE when authorized. Check the saved result.',
    'Use Edit group for permitted corrections. Related links open Members, Membership history, Loans and Assigned staff.'
], 'The group is ACTIVE and available for permitted operations.', 'manual-groups-Create-group',
    'Changing a group to INACTIVE does not settle a loan. Closing one loan does not close the SHG or its other loans.')

MEMBER = item('Register a member and maintain membership', 'Groups then Open then Members', [
    'Check the selected SHG. Select Register member and enter the person\'s name, membership start date and permitted contact or village details.',
    'Review and confirm. Open the saved person to check the details. Use Edit member for permitted name or status changes and Update contacts for contact changes.',
    'To end membership, return to the group\'s Membership history. Open the correct dated membership and use End membership.',
    'To rejoin, use Add existing member with the same person\'s existing ID and the new start date. Do not register the person twice.'
], 'The person and dated membership remain available in history.', 'manual-members-Register-member',
    'A member record is not a login account. Personal member login is not enabled. Contact visibility requires separate permission.')

LOAN = item('Register a loan using the bank documents', 'Groups then Open then Loans then Register loan', [
    'Choose the correct Group, Bank and Branch. A group may have several loans; check the exact loan registration reference.',
    'Enter the actual Effective from date, Sanctioned amount, Disbursed amount, Sanction date, Bank tenure, repayment frequency and Bank source reference.',
    'Add available disbursement date, account reference and bank-supplied interest or installment facts. Sanction and disbursement are different amounts.',
    'Add a reason and review all figures against the bank source. Confirm and reopen the new DRAFT loan.',
    'Use Revise bank terms only while the loan is DRAFT. Admin must approve each loan separately before repayment work starts.'
], 'The draft loan retains the bank facts. It is not yet an approved active loan.', 'manual-loans-Register-loan',
    'Copy actual bank terms. Do not invent interest, installment amounts or allocation rules. Scroll down inside this long form for the remaining fields.')

SCHEDULE = item('Enter the bank repayment schedule', 'Loans then Open then Schedules then Capture bank schedule', [
    'Have the bank schedule and latest loan terms ready. The loan must still be DRAFT.',
    'Select the matching Terms version. Enter Effective from, Bank source reference and the latest Record version.',
    'Use Add row for each bank installment. Enter its number, due date and total. Add principal, interest or charges only when supplied by the bank.',
    'Remove accidental blank rows. Check dates, numbering and totals, then Review and Confirm.',
    'Open Installments to check all saved rows, including later pages. If terms change, check or capture a schedule matching the new terms.'
], 'The bank schedule is retained for Admin review and activation.', 'manual-schedules-Capture-bank-schedule')

ACTIVATE = item('Approve and activate a loan', 'Loans then Open the DRAFT loan', [
    'As an authorized organization Admin, check the bank, branch, loan terms and schedule.',
    'Select Select allocation mode and choose MANUAL. Use the current loan version and confirm a factual reason.',
    'Reopen the loan to load its new version. Select Activate loan.',
    'Select the latest matching Bank terms version, Schedule version and Allocation setting. Keep the fresh Record version.',
    'Review and confirm. Check ACTIVE status and the Activation decision.'
], 'The approved loan can receive permitted repayment submissions.', 'manual-loans-Activate-loan',
    'Automatic allocation is not operational in this release. Loan activation does not post a repayment or confirm that money was received.')

PAYMENT = item('Record a payment draft', 'Loans then Open then Payments then Record payment', [
    'Check that this is the correct active loan. If opening Payments directly, choose the correct Loan in the form.',
    'Enter the actual Payment date, positive Amount and Payment mode. Add the real bank reference, receipt number and relevant remarks.',
    'Use plain decimals such as 1000.00. Do not include commas or currency symbols.',
    'Enter a reason, Review and Confirm. Open the saved draft and check the amount, reference, current revision and Record version.',
    'Keep the actual receipt ready. The original recorder will upload evidence and submit the payment.'
], 'The payment is DRAFT. It has not reduced the official amount due.', 'manual-payments-Record-payment',
    'Admin, Leader or Assistant can record only when granted the permission for that group. Never submit invented payment facts to clear a due amount.')

PROOF = item('Upload the mandatory payment receipt', 'Payments then Open then Receipt files', [
    'Choose Upload receipt. Use the current draft Record version, select the actual receipt and enter a reason. Review and confirm.',
    'Use PNG, JPEG or PDF, no larger than 10 MB per file. Ensure the amount, date and bank or receipt reference are readable.',
    'Open the uploaded file, initially QUARANTINED. Select Scan receipt and confirm the scan action.',
    'Wait for CLEAN. View or download the file to check that it is complete and belongs to this exact payment.',
    'If scanning fails, is unavailable or returns REJECTED, stop and ask Admin for help.'
], 'A current-revision CLEAN receipt is available for submission.', 'manual-evidence-Upload-receipt',
    'CLEAN means the security scan passed. It does not mean the payment was verified. Scanning is not yet enabled on the current staging server.')

SUBMIT = item('Submit the payment for checking', 'Payments then Open the draft then Submit payment', [
    'Use the same account that originally recorded this payment. Another editor does not become its original recorder.',
    'Refresh and reopen the draft. Choose its current-revision CLEAN receipt file or files and keep the fresh Record version.',
    'Check the payment amount and loan again. Enter a reason, Review and Confirm.',
    'Open Submission history and confirm that the claim is SUBMITTED. Hand it over to an independent verifier.'
], 'The payment waits for checking. Submission alone has no effect on official dues.', 'manual-payments-Submit-payment',
    'A picture is mandatory. An old receipt attached before a correction cannot replace fresh proof for the new revision.')

CORRECT = item('Correct or cancel a payment before approval', 'Payments then Open then Correct payment', [
    'Corrections are available only for DRAFT or RETURNED_FOR_CORRECTION payments, when you have the required permission.',
    'Read the review reason and check the existing facts. Correct the intended fields, keep the current version and explain the change.',
    'Review and confirm. A new payment revision is retained.',
    'Upload and scan fresh proof for the new revision. The original recorder must submit again.',
    'For an abandoned eligible draft, the original recorder may use Cancel draft. A terminal REJECTED payment is not reopened by editing.'
], 'The correction is traceable. No money posts before final approval.', 'manual-payments-Correct-payment',
    'An approved payment cannot be corrected with this form. Ask Admin about a supported full reversal and a new corrected payment.')

VERIFY = item('Check a submitted payment independently', 'Verification then Open then Review payment', [
    'Use a permitted verifier who did not record, submit or edit the payment facts.',
    'Check the group, loan, amount, payment date, references and current revision. Open Receipt files and inspect the actual CLEAN proof.',
    'Choose Review payment. Select VERIFIED if correct, RETURNED_FOR_CORRECTION for a fixable problem, or REJECTED to end the claim.',
    'Keep the current Record version and give a clear reason. State exactly what needs correction when returning it.',
    'Review, confirm and check the resulting submission status or history.'
], 'A VERIFIED payment can move to allocation and final Admin review. It has not posted yet.', 'manual-verification-Review-payment',
    'You cannot verify your own contribution. Final approval belongs to an eligible independent Admin, even when a Leader or Assistant verifies.')

PLAN = item('Prepare the bank supported allocation', 'Verified submission then Allocation plans', [
    'Check the current VERIFIED payment and the bank\'s actual instruction for distributing it to installments.',
    'Choose Preview allocation. Use Current draft version and Current plan revision. Use 0 only before the first plan; otherwise use the latest revision.',
    'Use Add row to choose each exact installment and its amount. Enter any Unapplied amount, the Bank allocation source reference and a reason.',
    'The installment amounts plus unapplied money must equal the payment exactly. Mark Advance payment requested only with bank support.',
    'Check the preview. Use Prepare allocation plan with the checked values. Open Plan detail and hand the plan and its revision to an independent Admin.'
], 'A plan is retained for final review. Preview and preparation post no money and reserve no installment.', 'manual-plans-Prepare-allocation-plan',
    'Any retained plan preparer for this payment is excluded from final approval. Do not assume oldest installment first or invent an interest split.')

APPROVE = item('Give the final Admin payment decision', 'Final approvals then Open then Final Admin decision', [
    'Use an authorized organization Admin who did not create, submit, edit, verify or prepare any retained allocation plan for this payment.',
    'Read the receipt, verification and latest plan. For APPROVED select that exact Allocation plan and its Current plan revision, plus the refreshed Current draft version.',
    'Confirm Bank allocation confirmed only after checking the bank support. Approve an advance only when justified by the plan and evidence.',
    'Enter a reason, Review and Confirm once. Check the Approval decision and Posted ledger.',
    'Instead choose RETURNED_FOR_CORRECTION or REJECTED when appropriate. Those decisions do not post money; a missing plan does not require an invented one.'
], 'Only APPROVED posts the receipt and allocations to the official ledger together.', 'manual-approvals-Final-Admin-decision',
    'If a review is returned or rejected without any plan, use plan revision 0 where required. Never approve your own work through a different role.')

BALANCE = item('Understand the amount still due', 'Loans then Open then Financial summary or Installment balances', [
    'Scheduled total comes from the approved bank schedule. Applied amount is the net approved money allocated to installments.',
    'Scheduled unpaid is the approved schedule less those net allocations. Draft, submitted and verified payments do not reduce it.',
    'Unapplied amount is approved money not clearing an installment. Gross receipts and reversed receipts are separate; net receipts deduct approved reversals.',
    'Overdue scheduled means unpaid installments due before the displayed business date. An installment due today is not overdue yet.',
    'Example only: an installment of 400.00 with an approved allocation of 150.00 has 250.00 unpaid. A draft for 250.00 does not clear it.'
], 'Read each figure by its label before reporting that a loan is paid.', 'approved-ledger',
    'These are scheduled dues, not a bank-certified principal or settlement amount. Ask Admin about unexplained balances; do not change bank facts to force zero.')

REVERSAL = item('Reverse an approved payment in full', 'Approved submission then Posted ledger then Request full reversal', [
    'An authorized Admin checks the original ledger batch and requests full reversal using its batch ID, current reversal revision, real bank reversal reference and reason.',
    'Use revision 0 for the first request. Open Reversal requests then Reversal evidence.',
    'Upload the actual bank evidence for the request revision and use Scan evidence. Check CLEAN and inspect the document.',
    'A different authorized Admin opens Decide reversal. Select the decision, current request revision and CLEAN proof; confirm the bank reversal only when checked.',
    'On APPROVED, inspect Reversal ledger and updated dues. The original entries remain and compensating entries restore net dues.'
], 'A full approved reversal is retained in history. A rejection posts nothing.', 'manual-reversals-Decide-reversal',
    'Partial reversal and reopening closed loans are not available. A replacement payment follows the complete normal payment process.')

IMPORT = item('Import the normalized bank statement', 'Loan then Bank reconciliation', [
    'Select Download CSV template. Prepare the supported UTF-8 CSV using actual stable bank transaction IDs.',
    'Keep the exact header: transaction_id,booking_date,value_date,kind,amount,currency,reference.',
    'Use YYYY-MM-DD dates, positive plain decimal amounts, INR and kind PAYMENT or PAYMENT_REVERSAL. Keep booking dates within the declared period.',
    'Use Preview statement with the CSV, period, statement reference, bank identity confirmation and current import revision. Use 0 only before the first import.',
    'Check duplicates, conflicts and eligibility. If correct, choose Import statement and inspect Statement rows. Give matching work to someone independent of the importer.'
], 'Bank rows are retained for reconciliation. Importing a statement does not approve a payment.', 'manual-statements-Import-statement',
    'Maximum 2 MiB and 2000 rows. Arbitrary bank PDF or Excel exports, fees and disbursement rows are not supported. Do not invent IDs or silently omit unexplained movements.')

MATCH = item('Match bank transactions and resolve differences', 'Bank reconciliation then Bank transactions', [
    'A permitted operator other than the original importer opens the bank transaction and checks its loan, kind, amount, dates and reference.',
    'Choose Match bank transaction and the exact Internal event. Use the current match revision, confirm checked evidence and give a reason.',
    'Review and confirm, then inspect Match history. One bank movement must match one exact posted payment or reversal event.',
    'To correct a wrong match, use Match history then Open then Unlink match. History remains; unlinking changes no money.',
    'Open Reconciliation summary. Enter from and to dates and select Apply filters. Investigate Unmatched internal events and unmatched bank movements.'
], 'Checked bank movements are associated with their posted internal events.', 'manual-transactions-Match-bank-transaction',
    'No split or combined matching is available. A zero period difference is not a bank zero-balance certificate. Reimporting does not change who the original importer was.')

CLOSE = item('Close a fully settled loan', 'Loans then Open then Loan closure', [
    'Choose Check eligibility. Resolve unpaid installments, unapplied money, pending claims or reversals and missing bank matches or statement sources.',
    'The requester uses Request closure with the latest loan version, current request revision, real bank closure reference and date, bank outstanding 0.00 and a reason.',
    'Upload the actual zero-balance or closure letter through Bank closure evidence, scan it and check CLEAN.',
    'A different verifier uses Verify closure and checks the proof, zero balance, charges and reconciliation. Confirm only facts supported by the bank.',
    'A third, independent authorized Admin uses Final Admin closure decision. Check the revision and confirmations, approve and verify CLOSED status.'
], 'Only this loan closes. Its group and other loans remain separate. Closure posts no money.', 'manual-closure-Final-Admin-closure-decision',
    'Requester, verifier and final Admin must be different people. Discounts, write-offs, partial settlement and reopening a closed loan are not implemented.')

FOLLOW = item('Record follow ups and no payment reports', 'Loan then Follow-ups then Record follow-up', [
    'Check the group and loan. Enter the assigned staff member, contact date, method, outcome and factual remarks.',
    'Add the next contact date when needed. Use No payment reported only when that is the actual observation.',
    'Use current revision 0 for a new activity, or the displayed current revision when revising it. Give a reason, Review and Confirm.',
    'Use Revise follow-up for a permitted correction and Revisions to read earlier entries.'
], 'The contact outcome and history are retained for follow-up work.', 'manual-followups-Record-follow-up',
    'No payment reported does not clear a due amount, create a payment, waive a charge or replace a receipt.')

REMIND = item('Read notifications and manage reminders', 'Notifications or Loan then Reminders', [
    'Open Notifications to read your in-app messages. Select Open then Mark read after reading one.',
    'Authorized staff use Configure reminders for the loan policy: enabled state, minimum interval, upcoming days and quiet hours. Use revision 0 only for a new policy.',
    'For a permitted manual message, use Send installment reminder or Send payment-review reminder with the recipient and current policy revision.',
    'For scheduled delivery, open Scheduled reminders and Configure scheduled reminder. Check the recipient, category, current enrollment and policy revisions, enabled state and poll interval.',
    'Read Reminder history and Attempt history. A server worker and eligible recipients are required; quiet hours and cooldowns can prevent delivery.'
], 'Delivered reminders appear inside the app. Read status does not approve or settle anything.', 'manual-policy-Configure-reminders',
    'Email and SMS are not implemented. An enabled policy or polling attempt does not prove that a notification was delivered.')

REPORT = item('Read and export reports', 'Loan report or Payment report', [
    'Open the permitted report and apply the intended group, dates and status filters. Select Apply filters.',
    'Check the selected period, scope and amount labels before interpreting the totals.',
    'If authorized, use Export CSV, enter a factual reason and complete the review. Save the file privately.',
    'Compare discrepancies with the loan summary, installment balances and payment decision or ledger history.'
], 'The CSV contains the permitted filtered result. Keep it in an approved location.', 'manual-report-payments-Export-CSV',
    'A filtered total is not the whole organization\'s total. PDF and Excel report exports are not available in this release.')

HELP = item('Handle an error without duplicating work', 'Read the message and check the saved record', [
    'For a missing button or denied access, ask Admin to check your role, permission, group assignment, dates and record status. Use your own account.',
    'For a record-version conflict, refresh, reopen the record and review the other person\'s changes. Do not guess a larger version number.',
    'For a blocked self-review, hand the work to an eligible independent person. Changing role names does not remove this control.',
    'For a failed scan, unreadable receipt or bank mismatch, leave the item pending and report the actual problem.',
    'For an uncertain save, inspect the record and history before retrying. Send support the screen name, record ID, status and non-secret error message.'
], 'The item keeps its true state while the problem is investigated.', None,
    'Never send a password, reset token, full bank account number or unnecessary member details in a support screenshot.')

GEO = item('Create the geographical hierarchy', 'Geography then Create area', [
    'Create the hierarchy in order: STATE, DISTRICT, BLOCK, PANCHAYAT and VILLAGE.',
    'Enter each area\'s Code, Name and Type. Select the correct Parent area; a root state has no parent.',
    'Codes use 2 to 60 letters, numbers, underscores or hyphens, begin with a letter or number and have no spaces.',
    'Add a reason, Review and Confirm. Use Open then Edit area for permitted corrections.',
    'Check that the actual village is available before registering groups or members. A district or block cannot substitute for a village.'
], 'The correct village is available in group and member forms.', 'manual-geography-Create-area')

USERS = item('Create and maintain a staff account', 'Users then Create user', [
    'Enter a unique Login with 3 to 150 characters. Start with a letter or number; later characters may include dot, underscore, @, plus or hyphen. Do not use spaces.',
    'Generate a private Temporary password with at least 12 characters and no more than 72 UTF-8 bytes. Enter a factual non-secret reason.',
    'Review and confirm. Give credentials privately to the intended person. They must change the temporary password on first sign in.',
    'Assign the correct role and scope next. Creating an account alone gives no operational access.',
    'Use Open then Activate user or Deactivate user with the current version and reason when required. Deactivation preserves historical actions.'
], 'The person has their own account and must use only their assigned access.', 'manual-users-Create-user',
    'You cannot deactivate yourself. Keep independent financial reviewers available and protect the last effective Admin account.')

ROLES = item('Create a role and choose its permissions', 'Roles then Create role or Open an existing role', [
    'Inspect the current permissions first. For a custom role use an uppercase code of 3 to 60 letters, numbers or underscores, beginning with a letter; add its name and reason.',
    'Open the role and select Set permissions. Choose the complete intended permission set: this replaces the set rather than adding only the ticked new items.',
    'Keep the current Record version. Review the full selection and confirm.',
    'Use Edit role for its name or Enabled state where permitted. Grant only the duties the staff member needs.',
    'You cannot edit a role you currently hold or delegate beyond your own organization authority. Have an eligible other administrator handle such changes.'
], 'The role has reviewed capabilities. Effective access still needs a valid scoped assignment.', 'manual-roles-Set-permissions',
    'Account or permission changes can end sessions. Ask affected staff to sign in again. Organization-side approvals cannot be replaced by a group-only grant.')

ASSIGN = item('Assign access to the correct groups', 'Users then Open then Role assignments then Assign role', [
    'Choose the target user\'s enabled role and Scope. GROUP needs the exact group Id copied from Groups then Open, not its name or code.',
    'GEOGRAPHY needs the area\'s exact Id. Select Include geographical descendants only when child areas should be included.',
    'For ORGANIZATION, leave Group or geography ID empty and do not select descendants. Reserve this for authorized organization duties.',
    'Leave Valid from empty for now or use a permitted future UTC ISO timestamp. Valid until, if supplied, must be later; do not use a past start.',
    'Review, confirm and have the user sign in again. Use Revoke assignment with a reason to end a specific grant while retaining history.'
], 'The user can access only the effective permitted scope.', 'manual-assignments-Assign-role',
    'SHG Leader uses group scope. CO, Assistant and CRP use group or geography, not organization scope. Member login assignment is deferred. You cannot assign or revoke your own grants.')

RESETADMIN = item('Help a user reset their password', 'Users then Open then Issue password reset', [
    'Verify the person\'s identity first. You need organization-level user management and password-reset authority.',
    'Use the current account version. Enter Your current password, meaning your own Admin password, and a non-secret reason.',
    'Review and confirm. Securely note the returned grant ID, expiry and one-time reset token before closing. The token cannot be retrieved later.',
    'Give the token privately to the verified user. They select Have a reset token? on the sign-in page. Use the actual displayed expiry; the default is 15 minutes.',
    'To cancel it, use Revoke password reset with the grant ID, current account version, your password and a reason. A new grant invalidates the old one.'
], 'The user can choose a new password using the single-use token.', 'manual-users-Issue-password-reset',
    'This workflow cannot issue your own reset token. Reactivate a legitimately disabled account separately. Never record tokens or passwords in a reason or screenshot.')

BANK = item('Maintain banks and branches', 'Banks then Create bank', [
    'Enter the actual bank Code and Name, add a reason, Review and Confirm.',
    'Open that bank and select Branches then Create branch. Enter the branch code, name and available routing or address details.',
    'Use Edit bank or Edit branch for permitted corrections and Active changes.',
    'For an inactive entry, select Include inactive and Apply filters. Open it before reactivating.',
    'Check the bank and branch identity before loan activation. Similar names must not lead to the wrong lender being selected.'
], 'The correct active bank and branch can be selected for a draft loan.', 'manual-branches-Create-branch',
    'Deactivating a bank directory entry is not a payment reversal and does not change an existing financial source.')

ROLEHELP = item('Know which tasks belong to your role', 'Ask Admin to confirm your assigned duties', [
    'SHG Leader: work only with assigned groups. Maintain permitted members, loan drafts, payment intake and follow-ups. Verify only when independent and authorized.',
    'Assistant: perform assigned support, payment intake or independent evidence checks. Read the correction reason before helping the recorder.',
    'CO and CRP: work within assigned groups or geography. View records, report contact outcomes and perform only explicitly granted actions.',
    'An eligible organization Admin gives final payment approval. A person who created, edited, submitted, verified or prepared an allocation plan for that payment cannot give its final approval.',
    'SHG members can give staff genuine payment receipts and report incorrect personal details. Member self-service accounts are not enabled in this release.'
], 'Each person uses their own account and hands work to the correct next person.', None,
    'Role labels alone do not grant access. If a screen or button is absent, ask Admin to check permissions and assignments.')

VIEWPROOF = item('View a receipt image or download a PDF', 'Submission or draft then Receipt files', [
    'Open the receipt record and check its file type, revision and CLEAN status. Confirm that it belongs to the selected payment.',
    'For PNG or JPEG, use View evidence. The image opens inside the application. Read the whole receipt and compare the amount, date and reference with the payment.',
    'For a PDF, use the protected Download receipt or Download evidence action and open the saved file in your PDF reader. There is no embedded PDF viewer.',
    'If the picture is unclear, incomplete or for a different payment, return the claim for correction when authorized. A clean scan alone is insufficient.',
    'Keep downloaded receipts private. Close the viewer when finished and return to the correct payment review.'
], 'You have checked the real document, not just its filename or security status.', 'receipt-image-preview',
    'Downloading proof does not verify or approve a payment. On a shared device, follow your organization\'s policy for removing local copies.')

DAILY = item('Follow the daily payment handover', 'Use the loan and submission histories to track each step', [
    'Recorder: record actual facts, upload and scan the mandatory receipt, then submit using the original recorder account.',
    'Independent verifier: inspect the proof and decide VERIFIED, RETURNED_FOR_CORRECTION or REJECTED.',
    'Permitted preparer: check the bank allocation and prepare the plan after verification. This person cannot give final approval for that payment.',
    'Independent authorized Admin: inspect all sources and give the final decision. Only APPROVED changes the official ledger and scheduled dues.',
    'Before sign out: check saved status, hand over pending items, report unexplained balances and keep receipts or exports private.'
], 'Everyone knows who must act next. Pending work remains pending until the required decision is saved.', 'final-dashboard',
    'A verified payment is still pending final approval. A follow-up note, CLEAN scan or read notification does not mean money was approved.')

ADMIN = [LOGIN, NAV, GEO, GROUP, USERS, ROLES, ASSIGN, RESETADMIN, MEMBER, BANK,
         LOAN, SCHEDULE, ACTIVATE, PAYMENT, PROOF, SUBMIT, CORRECT, VIEWPROOF, VERIFY, PLAN,
         APPROVE, BALANCE, REVERSAL, IMPORT, MATCH, CLOSE, FOLLOW, REMIND, REPORT,
         MOBILE, DAILY, HELP]
SHARED = [LOGIN, RECOVER, NAV, MOBILE, ROLEHELP, GROUP, MEMBER, LOAN, SCHEDULE,
          PAYMENT, PROOF, SUBMIT, CORRECT, VIEWPROOF, VERIFY, PLAN, BALANCE, FOLLOW, REMIND,
          REPORT, DAILY, HELP]

def screenshot(name):
    if not name:
        return None
    if name == 'login':
        source = ROOT / '.local/staging-login.png'
    else:
        source = SOURCE / (name + '.png')
        if not source.exists() and name in ['receipt-image-preview', 'receipt-pdf-download']:
            source = OLD / (name + '.png')
    if not source.exists():
        raise FileNotFoundError('Missing screenshot: ' + str(source))
    image = Image.open(source).convert('RGB')
    if name.startswith('manual-'):
        # The actual Material dialog is white, with a dimmed grey backdrop.
        mask = image.point(lambda p: 255 if p >= 247 else 0).convert('L')
        # All three channels must be nearly white; this excludes coloured page labels.
        r, g, b = image.split()
        mask = ImageChops.darker(ImageChops.darker(r.point(lambda p: 255 if p >= 247 else 0), g.point(lambda p: 255 if p >= 247 else 0)), b.point(lambda p: 255 if p >= 247 else 0))
        box = mask.getbbox()
        if box:
            image = image.crop(box)
        # Keep labels readable in print. Long forms are illustrated with their
        # upper fields; the instructions explicitly direct readers to scroll.
        if image.height > image.width * .72:
            image = image.crop((0, 0, image.width, round(image.width * .64)))
    elif name == 'login':
        image = image.crop((830, 260, 1320, 745))
    elif name == 'groups':
        image = image.crop((0, 65, image.width, min(image.height, 900)))
    elif name == 'mobile-tamil-dark':
        image = image.crop((0, 0, image.width, min(image.height, 480)))
    else:
        image = image.crop((245, 75, image.width, min(image.height, 900)))
    target = ASSETS / (name + '.png')
    image.save(target, optimize=True)
    return target

def field(paragraph, instruction):
    run = paragraph.add_run()
    f = OxmlElement('w:fldSimple')
    f.set(qn('w:instr'), instruction)
    run._r.addnext(f)

def write_manual(stem, title, audience, pages):
    doc = Document()
    sec = doc.sections[0]
    sec.page_width, sec.page_height = Inches(8.5), Inches(11)
    sec.top_margin, sec.bottom_margin = Inches(.65), Inches(.65)
    sec.left_margin, sec.right_margin = Inches(.8), Inches(.8)
    sec.header_distance, sec.footer_distance = Inches(.25), Inches(.25)
    for style in ['Normal', 'Title', 'Subtitle', 'Heading 1', 'Heading 2', 'Caption']:
        s = doc.styles[style]
        s.font.name = 'Calibri'
        s.font.color.rgb = RGBColor(0, 0, 0)
        for border in s.element.xpath('./w:pPr/w:pBdr'):
            border.getparent().remove(border)
    normal = doc.styles['Normal']
    normal.font.size = Pt(11.5)
    normal.paragraph_format.space_after = Pt(7)
    normal.paragraph_format.line_spacing = 1.08
    for s, size in [('Title', 30), ('Heading 1', 21), ('Heading 2', 14)]:
        doc.styles[s].font.size = Pt(size)
        doc.styles[s].paragraph_format.space_after = Pt(9)
    doc.styles['Caption'].font.size = Pt(9)
    doc.styles['Caption'].font.italic = False
    doc.styles['Caption'].font.bold = False
    header = sec.header.paragraphs[0]
    header.text = 'NammaSHG  |  ' + title
    header.style = doc.styles['Caption']
    footer = sec.footer.paragraphs[0]
    footer.text = 'Illustrated training guide  |  7 December 2026                                         '
    field(footer, 'PAGE')
    doc.core_properties.title = title
    doc.core_properties.subject = 'First release application instructions with synthetic training screenshots'
    doc.core_properties.author = 'NammaSHG'
    doc.add_paragraph('NammaSHG', 'Subtitle')
    doc.add_paragraph(title, 'Title')
    doc.add_paragraph(audience)
    doc.add_paragraph('Use this guide to find the right screen, complete a task and check what happened. Button names match the English interface. Tamil can be selected inside the app.')
    doc.add_paragraph('Use only the tasks allowed by your assigned permissions and groups. Your screen may show fewer buttons than the training examples.')
    doc.add_paragraph('Website: https://shg.gkbuilds.in')
    doc.add_paragraph('Edition 1.0  |  First release  |  English instructions')
    doc.add_picture(str(screenshot('login')), width=Inches(3.3))
    doc.add_paragraph('The sign-in screen. All business examples in this guide use sample training records.', 'Caption')
    p = doc.add_paragraph()
    p.add_run('Before live use. ').bold = True
    p.add_run('The current deployment is staging. Receipt scanning and off-server backup and restore checks must be completed before live financial processing. The illustrated training environment has a working scanner.')
    doc.add_page_break()
    doc.add_paragraph('Find your task', 'Heading 1')
    doc.add_paragraph('Each numbered task starts on a new page. Use Word\'s Navigation Pane or the PDF bookmarks to jump to its heading.')
    # Two columns of numbered titles would reduce readability; split a long contents list cleanly.
    for n, page in enumerate(pages, 1):
        if n == 18:
            doc.add_page_break()
            doc.add_paragraph('Find your task continued', 'Heading 1')
        doc.add_paragraph(f'{n:02d}  {page["title"]}')
    for n, page in enumerate(pages, 1):
        doc.add_page_break()
        doc.add_paragraph(f'{n:02d}  {page["title"]}', 'Heading 1')
        p = doc.add_paragraph()
        p.add_run('Go to  ').bold = True
        p.add_run(page['path'])
        image = screenshot(page['image'])
        if image:
            im = Image.open(image)
            max_h = 3.45 if im.height / im.width < 1.25 else 3.9
            width = min(6.9, max_h * im.width / im.height)
            doc.add_picture(str(image), width=Inches(width))
            p = doc.add_paragraph('Training screen example. Some long forms show only the upper fields; scroll inside the form to continue.', 'Caption')
            p.paragraph_format.keep_with_next = True
        for k, step in enumerate(page['steps'], 1):
            p = doc.add_paragraph(f'{k}.  {step}')
            p.paragraph_format.space_after = Pt(6)
        p = doc.add_paragraph()
        p.add_run('Check the result  ').bold = True
        p.add_run(page['result'])
        if page['note']:
            p = doc.add_paragraph()
            p.add_run('Remember  ').bold = True
            p.add_run(page['note'])
    doc.save(OUT / (stem + '.docx'))
    return len(pages)

if __name__ == '__main__':
    inventory = {}
    inventory['NAMMASHG_ADMIN_MANUAL'] = write_manual('NAMMASHG_ADMIN_MANUAL', 'Admin user manual', 'For authorized Admins and organization supervisors', ADMIN)
    inventory['NAMMASHG_ALL_USERS_MANUAL'] = write_manual('NAMMASHG_ALL_USERS_MANUAL', 'All users manual', 'Shared guide for SHG Leaders Assistants CO CRP and other permitted staff', SHARED)
    (OUT / 'build-manifest.json').write_text(json.dumps({'sourceReport': str(Path(STATE['report']).relative_to(ROOT)), 'taskCounts': inventory, 'screenshotFiles': sorted(p.name for p in ASSETS.glob('*.png')), 'data': 'Synthetic training records only'}, indent=2))
    print(json.dumps(inventory))
