export interface Field {
  key: string;
  label: string;
  type?:
    | 'text'
    | 'date'
    | 'number'
    | 'money'
    | 'password'
    | 'time'
    | 'datetime-local'
    | 'textarea'
    | 'checkbox'
    | 'select'
    | 'multi'
    | 'file'
    | 'array';
  required?: boolean;
  options?: string[];
  source?: string;
  children?: Field[];
  value?: unknown;
  from?: string;
  max?: number;
  pattern?: string;
  hint?: string;
  passwordPolicy?: boolean;
  notFuture?: boolean;
  optionFilter?: { field: string; value: string };
  emptyHint?: string;
}
export interface Action {
  label: string;
  path: string;
  method?: string;
  permission?: string;
  organization?: boolean;
  fields: Field[];
  statuses?: string[];
  multipart?: boolean;
  download?: string;
  read?: boolean;
  note?: string;
  distinct?: string[];
}
export interface Link {
  label: string;
  resource: string;
  context?: Record<string, string>;
  permission?: string;
}
export interface Resource {
  key: string;
  title: string;
  path: string;
  permission?: string;
  organization?: boolean;
  context?: string[];
  columns: string[];
  search?: boolean;
  filters?: Field[];
  actions?: Action[];
  rowActions?: Action[];
  links?: Link[];
  note?: string;
  single?: boolean;
}
const f = (
  key: string,
  label: string,
  type: Field['type'] = 'text',
  required = true,
  extra: Partial<Field> = {},
): Field => ({ key, label, type, required, ...extra });
const reason = f('reason', 'Reason', 'textarea', true, { max: 1000 });
const version = f('expectedVersion', 'Record version', 'number', true, { from: 'version' });
const reqRev = f('expectedRequestRevision', 'Request revision', 'number', true, {
  from: 'revision',
});
const select = (key: string, label: string, options: string[], extra: Partial<Field> = {}) =>
  f(key, label, 'select', true, { options, ...extra });
const ref = (key: string, label: string, source: string, required = true) =>
  f(key, label, 'select', required, {
    source,
    ...(key === 'villageId'
      ? {
          optionFilter: { field: 'type', value: 'VILLAGE' },
          emptyHint: 'No villages are available. Add an area of type Village in Geography first.',
        }
      : {}),
  });
const action = (
  label: string,
  path: string,
  permission: string,
  fields: Field[],
  extra: Partial<Action> = {},
): Action => ({ label, path, permission, fields, ...extra });
const base = [
  f('code', 'Code', 'text', true, {
    max: 60,
    pattern: '[A-Za-z0-9][A-Za-z0-9_-]{1,59}',
    hint: 'Use 2–60 letters, numbers, underscores or hyphens. Start with a letter or number; no spaces.',
  }),
  f('name', 'Name', 'text', true, { max: 200 }),
];
const geo = [
  select('type', 'Type', ['STATE', 'DISTRICT', 'BLOCK', 'PANCHAYAT', 'VILLAGE']),
  ref('parentId', 'Parent area', '/geographical-units', false),
];
const group = [
  ...base,
  f('registrationReference', 'Registration reference', 'text', false, { max: 150 }),
  f('formationDate', 'Formation date', 'date', false, {
    notFuture: true,
    hint: 'Use today or an earlier formation date.',
  }),
  ref('villageId', 'Village', '/geographical-units'),
];
const facts = [
  f('facts.paymentDate', 'Payment date', 'date'),
  f('facts.amount', 'Amount', 'money'),
  f('facts.paymentMode', 'Payment mode'),
  f('facts.bankReference', 'Bank reference', 'text', false),
  f('facts.receiptNumber', 'Receipt number', 'text', false),
  f('facts.remarks', 'Remarks', 'textarea', false),
];
const terms = [
  f('terms.effectiveFrom', 'Effective from', 'date'),
  f('terms.sanctionedAmount', 'Sanctioned amount', 'money'),
  f('terms.disbursedAmount', 'Disbursed amount', 'money'),
  f('terms.sanctionDate', 'Sanction date', 'date'),
  f('terms.disbursementDate', 'Disbursement date', 'date', false),
  f('terms.accountReference', 'Account reference', 'text', false),
  f('terms.tenure', 'Bank tenure'),
  f('terms.frequency', 'Bank repayment frequency'),
  f('terms.installmentAmount', 'Bank installment amount', 'money', false),
  f('terms.interestRatePercent', 'Bank interest rate (%)', 'text', false),
  f('terms.interestRateBasis', 'Interest rate basis', 'text', false),
  f('terms.interestMethod', 'Interest method', 'text', false),
  f('terms.firstDueDate', 'First due date', 'date', false),
  f('terms.finalDueDate', 'Final due date', 'date', false),
  f('terms.sourceReference', 'Bank source reference'),
];
const proof = f('evidenceIds', 'Clean receipt files', 'multi', true, {
  source: '/repayment-drafts/{draftId}/evidence',
});
const draftVersion = f('expectedDraftVersion', 'Current draft version', 'number', true, {
  from: 'currentDraftVersion',
});
const planRevision = f('expectedPlanRevision', 'Current plan revision', 'number');
const planFields = [
  draftVersion,
  planRevision,
  f('lines', 'Installment allocations', 'array', false, {
    children: [
      ref(
        'installmentId',
        'Installment',
        '/repayment-submissions/{submissionId}/allocation-installments',
      ),
      f('amount', 'Amount', 'money'),
    ],
  }),
  f('unappliedAmount', 'Unapplied amount', 'money', true, { value: '0.00' }),
  f('advanceRequested', 'Advance payment requested', 'checkbox'),
  f('bankSourceReference', 'Bank allocation source reference'),
  reason,
];
const bankFields = [...base, reason];
const branchFields = [
  ...base,
  f('routingReference', 'Routing reference', 'text', false),
  f('address', 'Address', 'textarea', false),
];
const closureFlags = [
  f('bankZeroBalanceConfirmed', 'Bank zero balance confirmed', 'checkbox'),
  f('allChargesSettled', 'All charges settled', 'checkbox'),
  f('bankStatementReconciled', 'Bank statement reconciled', 'checkbox'),
];
const followup = [
  f('expectedRevision', 'Current revision', 'number', true, { from: 'revision', value: 0 }),
  ref('assignedUserId', 'Assigned staff', '/groups/{groupId}/staff'),
  f('followupDate', 'Follow-up date', 'date'),
  f('method', 'Contact method'),
  f('outcome', 'Outcome'),
  f('remarks', 'Remarks', 'textarea'),
  f('nextFollowupDate', 'Next follow-up date', 'date', false),
  f('noPaymentReported', 'No payment reported', 'checkbox'),
  reason,
];
const importFields = [
  f('file', 'Bank statement CSV', 'file'),
  f('periodFrom', 'Period from', 'date'),
  f('periodTo', 'Period to', 'date'),
  f('expectedImportRevision', 'Current import revision', 'number'),
  f('statementReference', 'Statement reference'),
  f('bankIdentityConfirmed', 'Bank identity confirmed', 'checkbox'),
  reason,
];
const reportFilters = [
  ref('groupId', 'Group', '/groups', false),
  ref('geographyId', 'Area', '/geographical-units', false),
  f('assignedUserId', 'Assigned staff ID', 'text', false),
  f('from', 'From', 'date', false),
  f('to', 'To', 'date', false),
  select('loanStatus', 'Loan status', ['DRAFT', 'ACTIVE', 'SETTLED', 'CLOSED'], {
    required: false,
  }),
  f('overdueOnly', 'Overdue only', 'checkbox', false),
];

export const resources: Resource[] = [
  {
    key: 'groups',
    title: 'Groups',
    path: '/groups',
    permission: 'GROUP_VIEW',
    columns: ['code', 'name', 'status', 'formationDate'],
    search: true,
    actions: [action('Create group', '/groups', 'GROUP_CREATE', [...group, reason])],
    rowActions: [
      action('Edit group', '/groups/{id}', 'GROUP_UPDATE', [...group, version, reason], {
        method: 'PATCH',
      }),
      action('Change status', '/groups/{id}/status-changes', 'GROUP_UPDATE', [
        select('status', 'Status', ['ACTIVE', 'INACTIVE']),
        version,
        reason,
      ]),
    ],
    links: [
      {
        label: 'Members',
        resource: 'members',
        context: { groupId: 'id' },
        permission: 'MEMBER_VIEW',
      },
      {
        label: 'Membership history',
        resource: 'memberships',
        context: { groupId: 'id' },
        permission: 'MEMBER_VIEW',
      },
      {
        label: 'Loans',
        resource: 'group-loans',
        context: { groupId: 'id' },
        permission: 'LOAN_VIEW',
      },
      { label: 'Assigned staff', resource: 'staff', context: { groupId: 'id' } },
    ],
  },
  {
    key: 'geography',
    title: 'Geography',
    path: '/geographical-units',
    columns: ['code', 'name', 'type', 'parentId'],
    actions: [
      action('Create area', '/geographical-units', 'GEOGRAPHY_MANAGE', [...base, ...geo, reason], {
        organization: true,
      }),
    ],
    rowActions: [
      action(
        'Edit area',
        '/geographical-units/{id}',
        'GEOGRAPHY_MANAGE',
        [...base, ...geo, version, reason],
        { method: 'PATCH', organization: true },
      ),
    ],
  },
  {
    key: 'members',
    title: 'Members',
    path: '/members',
    permission: 'MEMBER_VIEW',
    columns: ['name', 'status', 'contacts.mobile'],
    search: true,
    filters: [ref('groupId', 'Group', '/groups', false)],
    actions: [
      action('Register member', '/groups/{groupId}/members', 'MEMBER_CREATE', [
        ref('$groupId', 'Group', '/groups'),
        f('name', 'Name'),
        f('mobile', 'Mobile', 'text', false),
        f('alternateMobile', 'Alternate mobile', 'text', false),
        f('address', 'Address', 'textarea', false),
        ref('villageId', 'Village', '/geographical-units', false),
        f('startDate', 'Membership start date', 'date'),
        f('endDate', 'Membership end date', 'date', false),
        reason,
      ]),
    ],
    rowActions: [
      action(
        'Edit member',
        '/members/{id}',
        'MEMBER_UPDATE',
        [f('name', 'Name'), select('status', 'Status', ['ACTIVE', 'INACTIVE']), version, reason],
        { method: 'PATCH' },
      ),
      action(
        'Update contacts',
        '/members/{id}/contacts',
        'MEMBER_UPDATE',
        [
          f('mobile', 'Mobile', 'text', false),
          f('alternateMobile', 'Alternate mobile', 'text', false),
          f('address', 'Address', 'textarea', false),
          ref('villageId', 'Village', '/geographical-units', false),
          version,
          reason,
        ],
        { method: 'PUT' },
      ),
    ],
    links: [
      { label: 'Membership history', resource: 'member-history', context: { memberId: 'id' } },
    ],
  },
  {
    key: 'memberships',
    title: 'Membership history',
    path: '/groups/{groupId}/memberships',
    context: ['groupId'],
    columns: ['memberId', 'startDate', 'endDate'],
    permission: 'MEMBER_VIEW',
    actions: [
      action('Add existing member', '/groups/{groupId}/memberships', 'MEMBER_CREATE', [
        ref('memberId', 'Member', '/members'),
        f('startDate', 'Start date', 'date'),
        f('endDate', 'End date', 'date', false),
        reason,
      ]),
    ],
    rowActions: [
      action('End membership', '/groups/{groupId}/memberships/{id}/exit', 'MEMBER_UPDATE', [
        f('endDate', 'End date', 'date'),
        version,
        reason,
      ]),
    ],
  },
  {
    key: 'member-history',
    title: 'Membership history',
    path: '/members/{memberId}/memberships',
    context: ['memberId'],
    columns: ['groupId', 'startDate', 'endDate'],
    permission: 'MEMBER_VIEW',
  },
  {
    key: 'staff',
    title: 'Assigned staff',
    path: '/groups/{groupId}/staff',
    context: ['groupId'],
    columns: ['userId', 'roleCode'],
    permission: 'GROUP_VIEW',
  },
  {
    key: 'banks',
    title: 'Banks',
    path: '/banks',
    columns: ['code', 'name', 'active'],
    filters: [f('includeInactive', 'Include inactive', 'checkbox', false)],
    actions: [action('Create bank', '/banks', 'BANK_MANAGE', bankFields, { organization: true })],
    rowActions: [
      action(
        'Edit bank',
        '/banks/{id}',
        'BANK_MANAGE',
        [...base, f('active', 'Active', 'checkbox'), version, reason],
        { method: 'PATCH', organization: true },
      ),
    ],
    links: [{ label: 'Branches', resource: 'branches', context: { bankId: 'id' } }],
  },
  {
    key: 'branches',
    title: 'Branches',
    path: '/banks/{bankId}/branches',
    context: ['bankId'],
    columns: ['code', 'name', 'routingReference', 'active'],
    filters: [f('includeInactive', 'Include inactive', 'checkbox', false)],
    actions: [
      action(
        'Create branch',
        '/banks/{bankId}/branches',
        'BANK_MANAGE',
        [...branchFields, reason],
        { organization: true },
      ),
    ],
    rowActions: [
      action(
        'Edit branch',
        '/branches/{id}',
        'BANK_MANAGE',
        [...branchFields, f('active', 'Active', 'checkbox'), version, reason],
        { method: 'PATCH', organization: true },
      ),
    ],
  },
  {
    key: 'loans',
    title: 'Loans',
    path: '/loans',
    permission: 'LOAN_VIEW',
    columns: [
      'registrationReference',
      'status',
      'latestTerms.facts.sanctionedAmount',
      'latestTerms.facts.disbursedAmount',
    ],
    actions: [
      action(
        'Register loan',
        '/groups/{groupId}/loans',
        'LOAN_CREATE',
        [
          ref('$groupId', 'Group', '/groups'),
          ref('$bankId', 'Bank', '/banks'),
          ref('branchId', 'Branch', '/banks/{bankId}/branches'),
          f('registrationReference', 'Loan registration reference'),
          ...terms,
          select('allocationMode', 'Allocation mode', ['MANUAL', 'AUTOMATIC']),
          reason,
        ],
        {
          note: 'Capture bank-supplied terms. Automatic allocation is unavailable until its bank rules are configured. Each loan requires separate Admin activation.',
        },
      ),
    ],
    rowActions: [
      action(
        'Revise bank terms',
        '/loans/{id}/term-versions',
        'LOAN_UPDATE',
        [...terms, version, reason],
        { statuses: ['DRAFT'] },
      ),
      action(
        'Select allocation mode',
        '/loans/{id}/allocation-settings',
        'LOAN_UPDATE',
        [select('mode', 'Allocation mode', ['MANUAL', 'AUTOMATIC']), version, reason],
        { statuses: ['DRAFT'] },
      ),
      action(
        'Activate loan',
        '/loans/{id}/approvals',
        'LOAN_APPROVE',
        [
          ref('termsVersionId', 'Bank terms version', '/loans/{id}/term-versions'),
          ref('scheduleVersionId', 'Schedule version', '/loans/{id}/schedule-versions'),
          ref('allocationSettingId', 'Allocation setting', '/loans/{id}/allocation-settings'),
          version,
          reason,
        ],
        { organization: true, statuses: ['DRAFT'] },
      ),
    ],
    links: [
      { label: 'Bank terms', resource: 'terms', context: { loanId: 'id' } },
      { label: 'Schedules', resource: 'schedules', context: { loanId: 'id', version: 'version' } },
      { label: 'Allocation settings', resource: 'settings', context: { loanId: 'id' } },
      {
        label: 'Payments',
        resource: 'loan-payments',
        context: { loanId: 'id' },
        permission: 'REPAYMENT_VIEW',
      },
      {
        label: 'Financial summary',
        resource: 'summary',
        context: { loanId: 'id' },
        permission: 'REPAYMENT_VIEW',
      },
      {
        label: 'Installment balances',
        resource: 'balances',
        context: { loanId: 'id' },
        permission: 'REPAYMENT_VIEW',
      },
      {
        label: 'Bank reconciliation',
        resource: 'statements',
        context: { loanId: 'id' },
        permission: 'RECONCILIATION_VIEW',
      },
      {
        label: 'Follow-ups',
        resource: 'followups',
        context: { loanId: 'id', groupId: 'groupId' },
        permission: 'FOLLOWUP_RECORD',
      },
      {
        label: 'Reminders',
        resource: 'policy',
        context: { loanId: 'id' },
        permission: 'REMINDER_SEND',
      },
      {
        label: 'Loan closure',
        resource: 'closure',
        context: { loanId: 'id', version: 'version' },
        permission: 'LOAN_CLOSURE_VIEW',
      },
    ],
  },
  {
    key: 'terms',
    title: 'Bank terms',
    path: '/loans/{loanId}/term-versions',
    context: ['loanId'],
    columns: ['revision', 'facts.effectiveFrom', 'facts.sanctionedAmount', 'facts.disbursedAmount'],
    permission: 'LOAN_VIEW',
  },
  {
    key: 'schedules',
    title: 'Loan schedules',
    path: '/loans/{loanId}/schedule-versions',
    context: ['loanId'],
    columns: ['revision', 'effectiveFrom', 'installmentCount', 'totalScheduledAmount'],
    permission: 'LOAN_VIEW',
    actions: [
      action(
        'Capture bank schedule',
        '/loans/{loanId}/schedule-versions',
        'LOAN_SCHEDULE_MANAGE',
        [
          ref('termsVersionId', 'Terms version', '/loans/{loanId}/term-versions'),
          f('effectiveFrom', 'Effective from', 'date'),
          f('sourceReference', 'Bank source reference'),
          version,
          f('installments', 'Bank installments', 'array', true, {
            children: [
              f('installmentNumber', 'Installment number', 'number'),
              f('dueDate', 'Due date', 'date'),
              f('principal', 'Principal', 'money', false),
              f('interest', 'Interest', 'money', false),
              f('charges', 'Charges', 'money', false),
              f('total', 'Total', 'money'),
            ],
          }),
          reason,
        ],
        {
          note: 'Enter the bank schedule. Supply all three components or leave all three blank; no interest is calculated here.',
        },
      ),
    ],
    links: [
      {
        label: 'Installments',
        resource: 'installments',
        context: { loanId: '$loanId', scheduleId: 'id' },
      },
    ],
  },
  {
    key: 'installments',
    title: 'Schedule installments',
    path: '/loans/{loanId}/schedule-versions/{scheduleId}/installments',
    context: ['loanId', 'scheduleId'],
    columns: ['installmentNumber', 'dueDate', 'principal', 'interest', 'charges', 'total'],
    permission: 'LOAN_VIEW',
  },
  {
    key: 'settings',
    title: 'Allocation settings',
    path: '/loans/{loanId}/allocation-settings',
    context: ['loanId'],
    columns: ['revision', 'mode', 'calculationStatus'],
    permission: 'LOAN_VIEW',
  },
  {
    key: 'payments',
    title: 'Payments',
    path: '/repayment-drafts',
    permission: 'REPAYMENT_VIEW',
    columns: [
      'currentRevision.facts.paymentDate',
      'currentRevision.facts.amount',
      'currentRevision.facts.bankReference',
      'status',
    ],
    actions: [
      action(
        'Record payment',
        '/loans/{loanId}/repayment-drafts',
        'REPAYMENT_RECORD',
        [ref('$loanId', 'Loan', '/loans'), ...facts, reason],
        {
          note: 'A receipt image or PDF is mandatory before submission. A recorded payment does not change the official ledger.',
        },
      ),
    ],
    rowActions: [
      action(
        'Correct payment',
        '/repayment-drafts/{id}/revisions',
        'REPAYMENT_RECORD',
        [...facts, version, reason],
        { statuses: ['DRAFT', 'RETURNED_FOR_CORRECTION'] },
      ),
      action(
        'Cancel draft',
        '/repayment-drafts/{id}/cancellation',
        'REPAYMENT_RECORD',
        [version, reason],
        { statuses: ['DRAFT', 'RETURNED_FOR_CORRECTION'] },
      ),
      action(
        'Submit payment',
        '/repayment-drafts/{id}/submissions',
        'REPAYMENT_RECORD',
        [version, { ...proof, source: '/repayment-drafts/{id}/evidence' }, reason],
        {
          statuses: ['DRAFT', 'RETURNED_FOR_CORRECTION'],
          distinct: [],
          note: 'Select at least one CLEAN receipt. Only the original recorder may submit. Security scanning is separate from staff verification.',
        },
      ),
    ],
    links: [
      {
        label: 'Receipt files',
        resource: 'evidence',
        context: { draftId: 'id', version: 'version', createdBy: 'createdBy' },
      },
      { label: 'Revisions', resource: 'revisions', context: { draftId: 'id' } },
      { label: 'Submission history', resource: 'submission-history', context: { draftId: 'id' } },
    ],
  },
  {
    key: 'evidence',
    title: 'Receipt files',
    path: '/repayment-drafts/{draftId}/evidence',
    context: ['draftId'],
    permission: 'REPAYMENT_VIEW',
    columns: ['originalName', 'status', 'byteSize', 'scannedAt'],
    note: 'Mandatory proof: JPEG, PNG or PDF, up to 10 MB each. CLEAN means file-security scanning passed; it is not payment verification.',
    actions: [
      action(
        'Upload receipt',
        '/repayment-drafts/{draftId}/evidence',
        'REPAYMENT_RECORD',
        [version, f('file', 'Receipt image or PDF', 'file'), reason],
        { multipart: true },
      ),
    ],
    rowActions: [
      action(
        'Scan receipt',
        '/repayment-drafts/{draftId}/evidence/{id}/security-scan',
        'REPAYMENT_RECORD',
        [],
        { statuses: ['QUARANTINED'] },
      ),
      {
        label: 'Download receipt',
        path: '/repayment-drafts/{draftId}/evidence/{id}/content',
        fields: [],
        read: true,
        download: 'receipt',
      },
    ],
  },
  {
    key: 'revisions',
    title: 'Payment revisions',
    path: '/repayment-drafts/{draftId}/revisions',
    context: ['draftId'],
    permission: 'REPAYMENT_VIEW',
    columns: ['revision', 'facts.paymentDate', 'facts.amount', 'reason', 'createdAt'],
  },
  {
    key: 'verification',
    title: 'Verification',
    path: '/repayment-submissions',
    permission: 'REPAYMENT_VERIFY',
    columns: ['revision.facts.paymentDate', 'revision.facts.amount', 'status', 'submittedAt'],
    filters: [
      select(
        'status',
        'Status',
        ['SUBMITTED', 'VERIFIED', 'RETURNED_FOR_CORRECTION', 'REJECTED', 'APPROVED', 'REVERSED'],
        { required: false },
      ),
    ],
    rowActions: [
      action(
        'Review payment',
        '/repayment-submissions/{id}/verification-decisions',
        'REPAYMENT_VERIFY',
        [
          select('verdict', 'Decision', ['VERIFIED', 'RETURNED_FOR_CORRECTION', 'REJECTED']),
          { ...version, from: 'currentDraftVersion' },
          reason,
        ],
        {
          statuses: ['SUBMITTED'],
          distinct: ['submittedBy', 'revision.createdBy'],
          note: 'Review the actual receipt and bank facts first. Contributors cannot verify their own payment.',
        },
      ),
    ],
    links: [
      {
        label: 'Receipt files',
        resource: 'evidence',
        context: { draftId: 'draftId', version: 'currentDraftVersion' },
      },
      {
        label: 'Allocation plans',
        resource: 'plans',
        context: {
          submissionId: 'id',
          currentDraftVersion: 'currentDraftVersion',
          draftId: 'draftId',
        },
        permission: 'REPAYMENT_ALLOCATE',
      },
    ],
  },
  {
    key: 'approvals',
    title: 'Final approvals',
    path: '/repayment-submissions?status=VERIFIED',
    permission: 'REPAYMENT_APPROVE',
    organization: true,
    columns: [
      'revision.facts.paymentDate',
      'revision.facts.amount',
      'status',
      'currentDraftVersion',
    ],
    rowActions: [
      action(
        'Final Admin decision',
        '/repayment-submissions/{id}/approval-decisions',
        'REPAYMENT_APPROVE',
        [
          select('verdict', 'Decision', ['APPROVED', 'RETURNED_FOR_CORRECTION', 'REJECTED']),
          ref('planId', 'Allocation plan', '/repayment-submissions/{id}/allocation-plans', false),
          draftVersion,
          planRevision,
          f('bankAllocationConfirmed', 'Bank allocation confirmed', 'checkbox'),
          f('advanceApproved', 'Advance allocation approved', 'checkbox'),
          reason,
        ],
        {
          organization: true,
          statuses: ['VERIFIED'],
          distinct: ['submittedBy', 'revision.createdBy', 'decision.reviewedBy'],
          note: 'Only an independent authorized Admin can give final approval. Review the allocation plan and its exact revision before deciding.',
        },
      ),
    ],
    links: [
      { label: 'Receipt files', resource: 'evidence', context: { draftId: 'draftId' } },
      {
        label: 'Allocation plans',
        resource: 'plans',
        context: { submissionId: 'id', currentDraftVersion: 'currentDraftVersion' },
      },
    ],
  },
  {
    key: 'plans',
    title: 'Allocation plans',
    path: '/repayment-submissions/{submissionId}/allocation-plans',
    context: ['submissionId'],
    permission: 'REPAYMENT_VIEW',
    columns: ['revision', 'receiptAmount', 'unappliedAmount', 'status'],
    actions: [
      action(
        'Preview allocation',
        '/repayment-submissions/{submissionId}/allocation-previews',
        'REPAYMENT_ALLOCATE',
        planFields,
        { read: true },
      ),
      action(
        'Prepare allocation plan',
        '/repayment-submissions/{submissionId}/allocation-plans',
        'REPAYMENT_ALLOCATE',
        planFields,
      ),
    ],
    links: [
      {
        label: 'Plan detail',
        resource: 'plan-detail',
        context: { submissionId: '$submissionId', planId: 'id' },
      },
    ],
  },
  {
    key: 'plan-detail',
    title: 'Allocation plan detail',
    path: '/repayment-submissions/{submissionId}/allocation-plans/{planId}',
    context: ['submissionId', 'planId'],
    permission: 'REPAYMENT_VIEW',
    columns: [],
    single: true,
  },
  {
    key: 'summary',
    title: 'Financial summary',
    path: '/loans/{loanId}/financial-summary',
    context: ['loanId'],
    permission: 'REPAYMENT_VIEW',
    columns: [],
    single: true,
    note: 'Scheduled unpaid is based on approved schedules and effective ledger allocations. It is not a bank-certified balance.',
  },
  {
    key: 'balances',
    title: 'Installment balances',
    path: '/loans/{loanId}/financial-installments',
    context: ['loanId'],
    permission: 'REPAYMENT_VIEW',
    columns: [
      'installmentNumber',
      'dueDate',
      'scheduledTotal',
      'appliedAmount',
      'unpaidAmount',
      'state',
    ],
  },
  {
    key: 'ledger',
    title: 'Posted payment ledger',
    path: '/repayment-submissions/{submissionId}/ledger',
    context: ['submissionId'],
    permission: 'REPAYMENT_VIEW',
    columns: [],
    single: true,
    actions: [
      action(
        'Request full reversal',
        '/repayment-submissions/{submissionId}/reversal-requests',
        'REPAYMENT_REVERSE',
        [
          f('originalBatchId', 'Original ledger batch ID', 'text', true, { from: 'id' }),
          f('expectedRequestRevision', 'Current reversal revision', 'number'),
          f('bankEvidenceReference', 'Bank reversal reference'),
          reason,
        ],
        { organization: true },
      ),
    ],
    links: [
      {
        label: 'Reversal requests',
        resource: 'reversals',
        context: { submissionId: '$submissionId' },
        permission: 'REPAYMENT_REVERSE',
      },
    ],
  },
  {
    key: 'reversals',
    title: 'Reversal requests',
    path: '/repayment-submissions/{submissionId}/reversal-requests',
    context: ['submissionId'],
    permission: 'REPAYMENT_REVERSE',
    organization: true,
    columns: ['revision', 'status', 'bankEvidenceReference', 'requestedAt'],
    rowActions: [
      action(
        'Decide reversal',
        '/repayment-submissions/{submissionId}/reversal-requests/{id}/decisions',
        'REPAYMENT_REVERSE',
        [
          select('verdict', 'Decision', ['APPROVED', 'REJECTED']),
          reqRev,
          f('evidenceIds', 'Clean reversal evidence', 'multi', true, {
            source: '/repayment-submissions/{submissionId}/reversal-requests/{id}/evidence',
          }),
          f('bankReversalConfirmed', 'Bank reversal confirmed', 'checkbox'),
          reason,
        ],
        {
          organization: true,
          distinct: ['requestedBy'],
          statuses: ['REQUESTED'],
          note: 'A second independent Admin must approve the full compensating reversal. Original ledger entries remain unchanged.',
        },
      ),
    ],
    links: [
      {
        label: 'Reversal evidence',
        resource: 'reversal-proof',
        context: { submissionId: '$submissionId', requestId: 'id', revision: 'revision' },
      },
    ],
  },
  {
    key: 'statements',
    title: 'Bank reconciliation',
    path: '/loans/{loanId}/bank-statements',
    context: ['loanId'],
    permission: 'RECONCILIATION_VIEW',
    columns: ['revision', 'periodFrom', 'periodTo', 'statementReference', 'rows'],
    actions: [
      {
        label: 'Download CSV template',
        path: '/loans/{loanId}/bank-statement-template',
        fields: [],
        read: true,
        download: 'bank-statement-template.csv',
      },
      action(
        'Preview statement',
        '/loans/{loanId}/bank-statement-previews',
        'RECONCILIATION_MANAGE',
        importFields,
        { multipart: true, read: true },
      ),
      action(
        'Import statement',
        '/loans/{loanId}/bank-statements',
        'RECONCILIATION_MANAGE',
        importFields,
        {
          multipart: true,
          note: 'Preview and resolve conflicts before importing. Importing does not post payments or certify bank balances.',
        },
      ),
    ],
    links: [
      {
        label: 'Statement rows',
        resource: 'statement-rows',
        context: { loanId: '$loanId', importId: 'id' },
      },
    ],
  },
  {
    key: 'transactions',
    title: 'Bank transactions',
    path: '/loans/{loanId}/bank-transactions',
    context: ['loanId'],
    permission: 'RECONCILIATION_VIEW',
    columns: ['transactionId', 'bookingDate', 'kind', 'amount', 'status'],
    filters: [f('unmatchedOnly', 'Unmatched only', 'checkbox', false)],
    rowActions: [
      action(
        'Match bank transaction',
        '/loans/{loanId}/bank-transactions/{id}/matches',
        'RECONCILIATION_MANAGE',
        [
          ref('eventId', 'Internal event', '/loans/{loanId}/bank-transactions/{id}/candidates'),
          f('expectedMatchRevision', 'Current match revision', 'number', true, {
            from: 'currentMatchRevision',
          }),
          f('bankEvidenceConfirmed', 'Bank evidence confirmed', 'checkbox'),
          reason,
        ],
        { note: 'Matching must be performed independently of the original statement importer.' },
      ),
    ],
    links: [
      {
        label: 'Match history',
        resource: 'matches',
        context: { loanId: '$loanId', transactionId: 'id' },
      },
    ],
  },
  {
    key: 'statement-rows',
    title: 'Statement rows',
    path: '/loans/{loanId}/bank-statements/{importId}/rows',
    context: ['loanId', 'importId'],
    permission: 'RECONCILIATION_VIEW',
    columns: ['rowNumber', 'transaction.transactionId', 'transaction.amount', 'transaction.status'],
  },
  {
    key: 'matches',
    title: 'Match history',
    path: '/loans/{loanId}/bank-transactions/{transactionId}/matches',
    context: ['loanId', 'transactionId'],
    permission: 'RECONCILIATION_VIEW',
    columns: ['revision', 'kind', 'status', 'matchedAt'],
    rowActions: [
      action(
        'Unlink match',
        '/loans/{loanId}/bank-transactions/{transactionId}/matches/{id}/unlinks',
        'RECONCILIATION_MANAGE',
        [
          f('expectedMatchRevision', 'Match revision', 'number', true, { from: 'revision' }),
          reason,
        ],
      ),
    ],
  },
  {
    key: 'reconciliation-summary',
    title: 'Reconciliation summary',
    path: '/loans/{loanId}/reconciliation-summary',
    context: ['loanId'],
    permission: 'RECONCILIATION_VIEW',
    columns: [],
    single: true,
    filters: [f('from', 'From', 'date'), f('to', 'To', 'date')],
  },
  {
    key: 'followups',
    title: 'Follow-ups',
    path: '/loans/{loanId}/followups',
    context: ['loanId', 'groupId'],
    permission: 'FOLLOWUP_RECORD',
    columns: ['followupDate', 'method', 'outcome', 'nextFollowupDate', 'noPaymentReported'],
    actions: [action('Record follow-up', '/loans/{loanId}/followups', 'FOLLOWUP_RECORD', followup)],
    rowActions: [
      action(
        'Revise follow-up',
        '/loans/{loanId}/followups/{id}/revisions',
        'FOLLOWUP_RECORD',
        followup,
      ),
    ],
    links: [
      {
        label: 'Revisions',
        resource: 'followup-history',
        context: { loanId: '$loanId', groupId: '$groupId', followupId: 'id' },
      },
    ],
  },
  {
    key: 'followup-history',
    title: 'Follow-up revisions',
    path: '/loans/{loanId}/followups/{followupId}/revisions',
    context: ['loanId', 'followupId'],
    permission: 'FOLLOWUP_RECORD',
    columns: ['revision', 'followupDate', 'outcome', 'remarks', 'recordedAt'],
  },
  {
    key: 'notifications',
    title: 'Notifications',
    path: '/notifications',
    columns: ['kind', 'dueDate', 'unpaidAmountAtDelivery', 'createdAt', 'readAt'],
    filters: [f('unreadOnly', 'Unread only', 'checkbox', false)],
    rowActions: [{ label: 'Mark read', path: '/notifications/{id}/read', fields: [] }],
    note: 'Amounts are snapshots at delivery time. Open the loan for its current approved financial position.',
  },
  {
    key: 'policy',
    title: 'Reminder policy',
    path: '/loans/{loanId}/reminder-policy',
    context: ['loanId'],
    permission: 'REMINDER_SEND',
    columns: [],
    single: true,
    actions: [
      action('Configure reminders', '/loans/{loanId}/reminder-policies', 'REMINDER_SEND', [
        f('expectedRevision', 'Current policy revision', 'number', true, {
          from: 'revision',
          value: 0,
        }),
        f('enabled', 'Enabled', 'checkbox'),
        f('intervalHours', 'Minimum interval (hours)', 'number'),
        f('upcomingDays', 'Upcoming days', 'number'),
        f('quietStart', 'Quiet hours start', 'time', false),
        f('quietEnd', 'Quiet hours end', 'time', false),
        reason,
      ]),
      ...['reminder-runs', 'payment-reminder-runs'].map((path, i) =>
        action(
          i ? 'Send payment-review reminder' : 'Send installment reminder',
          '/loans/{loanId}/' + path,
          'REMINDER_SEND',
          [
            f('expectedPolicyRevision', 'Policy revision', 'number', true, { from: 'revision' }),
            ref('recipientId', 'Recipient', '/users'),
            reason,
          ],
          { organization: true },
        ),
      ),
    ],
    links: [
      { label: 'Reminder history', resource: 'runs', context: { loanId: '$loanId' } },
      {
        label: 'Scheduled reminders',
        resource: 'reminder-schedules',
        context: { loanId: '$loanId' },
      },
    ],
  },
  {
    key: 'runs',
    title: 'Reminder history',
    path: '/loans/{loanId}/reminder-runs',
    context: ['loanId'],
    permission: 'REMINDER_SEND',
    columns: ['status', 'deliveredCount', 'recipientId', 'initiatedAt'],
  },
  {
    key: 'reminder-schedules',
    title: 'Scheduled reminders',
    path: '/loans/{loanId}/reminder-schedules',
    context: ['loanId'],
    permission: 'REMINDER_SEND',
    columns: ['recipientId', 'category', 'revision', 'enabled', 'pollMinutes'],
    actions: [
      action(
        'Configure scheduled reminder',
        '/loans/{loanId}/reminder-schedules/{recipientId}/{category}',
        'REMINDER_SEND',
        [
          ref('$recipientId', 'Recipient', '/users'),
          select('$category', 'Category', ['INSTALLMENTS', 'PAYMENT_REVIEW']),
          f('expectedRevision', 'Current revision', 'number'),
          f('enabled', 'Enabled', 'checkbox'),
          f('policyRevision', 'Policy revision', 'number'),
          f('pollMinutes', 'Poll interval (minutes)', 'number'),
          reason,
        ],
        { organization: true },
      ),
    ],
    links: [{ label: 'Attempt history', resource: 'attempts', context: { loanId: '$loanId' } }],
  },
  {
    key: 'attempts',
    title: 'Scheduled reminder attempts',
    path: '/loans/{loanId}/reminder-schedule-attempts',
    context: ['loanId'],
    permission: 'REMINDER_SEND',
    columns: ['attemptedAt', 'status', 'runId'],
  },
  {
    key: 'closure',
    title: 'Loan closure',
    path: '/loans/{loanId}/closure-requests',
    context: ['loanId'],
    permission: 'LOAN_CLOSURE_VIEW',
    columns: ['revision', 'bankClosureDate', 'bankClosureReference', 'status'],
    note: 'Closure needs a requester, a different verifier and a third independent Admin. A zero scheduled balance alone is insufficient.',
    actions: [
      {
        label: 'Check eligibility',
        path: '/loans/{loanId}/closure-eligibility',
        fields: [],
        read: true,
        method: 'GET',
      },
      action('Request closure', '/loans/{loanId}/closure-requests', 'LOAN_CLOSURE_REQUEST', [
        f('expectedRequestRevision', 'Current request revision', 'number'),
        f('expectedLoanVersion', 'Loan version', 'number', true, { from: 'version' }),
        f('bankClosureReference', 'Bank closure reference'),
        f('bankClosureDate', 'Bank closure date', 'date'),
        f('bankOutstandingAmount', 'Bank outstanding amount', 'money'),
        reason,
      ]),
    ],
    rowActions: [
      action(
        'Verify closure',
        '/loans/{loanId}/closure-requests/{requestId}/verification-decisions',
        'LOAN_CLOSURE_VERIFY',
        [
          reqRev,
          select('verdict', 'Decision', ['VERIFIED', 'REJECTED']),
          ...closureFlags,
          f('evidenceIds', 'Clean bank closure evidence', 'multi', true, {
            source: '/loans/{loanId}/closure-requests/{requestId}/evidence',
          }),
          reason,
        ],
        { distinct: ['requestedBy'], statuses: ['REQUESTED'] },
      ),
      action(
        'Final Admin closure decision',
        '/loans/{loanId}/closure-requests/{requestId}/approval-decisions',
        'LOAN_CLOSURE_APPROVE',
        [reqRev, select('verdict', 'Decision', ['APPROVED', 'REJECTED']), ...closureFlags, reason],
        { organization: true, distinct: ['requestedBy', 'verifiedBy'], statuses: ['VERIFIED'] },
      ),
    ],
    links: [
      {
        label: 'Bank closure evidence',
        resource: 'closure-proof',
        context: { loanId: '$loanId', requestId: 'requestId', revision: 'revision' },
      },
    ],
  },
  {
    key: 'users',
    title: 'Users',
    path: '/users',
    permission: 'USER_MANAGE',
    organization: true,
    columns: ['login', 'active', 'passwordChangeRequired'],
    actions: [
      action(
        'Create user',
        '/users',
        'USER_MANAGE',
        [
          f('login', 'Login', 'text', true, {
            max: 150,
            pattern: '[A-Za-z0-9][A-Za-z0-9._@+-]{2,149}',
            hint: 'Use 3–150 characters, starting with a letter or number. No spaces; . _ @ + - are allowed.',
          }),
          f('temporaryPassword', 'Temporary password', 'password', true, {
            max: 200,
            passwordPolicy: true,
            hint: 'Use at least 12 characters and no more than 72 UTF-8 bytes.',
          }),
          reason,
        ],
        { organization: true },
      ),
    ],
    rowActions: [
      action('Activate user', '/users/{id}/activation', 'USER_MANAGE', [version, reason], {
        organization: true,
      }),
      action('Deactivate user', '/users/{id}/deactivation', 'USER_MANAGE', [version, reason], {
        organization: true,
      }),
      action(
        'Issue password reset',
        '/users/{id}/password-reset-grants',
        'PASSWORD_RESET_ISSUE',
        [version, f('currentPassword', 'Your current password', 'password'), reason],
        {
          organization: true,
          note: "Enter your signed-in account's current password, not the target user's password or a new password. The reset token is shown once; share it privately with the user.",
        },
      ),
      action(
        'Revoke password reset',
        '/users/{id}/password-reset-grants/{grantId}/revocation',
        'PASSWORD_RESET_ISSUE',
        [
          f('$grantId', 'Reset grant ID'),
          version,
          f('currentPassword', 'Your current password', 'password'),
          reason,
        ],
        { organization: true },
      ),
    ],
    links: [
      {
        label: 'Role assignments',
        resource: 'assignments',
        context: { userId: 'id' },
        permission: 'ROLE_MANAGE',
      },
    ],
  },
  {
    key: 'roles',
    title: 'Roles',
    path: '/roles',
    permission: 'ROLE_MANAGE',
    organization: true,
    columns: ['code', 'name', 'enabled', 'permissions'],
    actions: [
      action('Create role', '/roles', 'ROLE_MANAGE', [...base, reason], { organization: true }),
    ],
    rowActions: [
      action(
        'Edit role',
        '/roles/{id}',
        'ROLE_MANAGE',
        [f('name', 'Name'), f('enabled', 'Enabled', 'checkbox'), version, reason],
        { method: 'PATCH', organization: true },
      ),
      action(
        'Set permissions',
        '/roles/{id}/permissions',
        'ROLE_MANAGE',
        [
          f('permissions', 'Permissions', 'multi', true, { source: '/permissions' }),
          version,
          reason,
        ],
        { method: 'PUT', organization: true },
      ),
    ],
  },
  {
    key: 'assignments',
    title: 'Role assignments',
    path: '/users/{userId}/role-assignments',
    context: ['userId'],
    permission: 'ROLE_MANAGE',
    organization: true,
    columns: ['roleCode', 'validFrom', 'validTo', 'revokedAt'],
    actions: [
      action(
        'Assign role',
        '/users/{userId}/role-assignments',
        'ROLE_MANAGE',
        [
          ref('roleId', 'Role', '/roles'),
          select('scopeKind', 'Scope', ['ORGANIZATION', 'GROUP', 'GEOGRAPHY']),
          f('scopeId', 'Group or geography ID', 'text', false),
          f('includeDescendants', 'Include geographical descendants', 'checkbox'),
          f('validFrom', 'Valid from (UTC ISO timestamp)', 'text', false),
          f('validTo', 'Valid until (UTC ISO timestamp)', 'text', false),
          reason,
        ],
        { organization: true },
      ),
    ],
    rowActions: [
      action(
        'Revoke assignment',
        '/users/{userId}/role-assignments/{id}/revocation',
        'ROLE_MANAGE',
        [reason],
        { organization: true },
      ),
    ],
  },
  ...['loans', 'payments'].map((kind) => ({
    key: 'report-' + kind,
    title: kind === 'loans' ? 'Loan report' : 'Payment report',
    path: '/reports/' + kind,
    permission: 'REPORT_VIEW',
    columns:
      kind === 'loans'
        ? ['groupName', 'loanStatus', 'scheduledUnpaidTotal', 'overdueScheduledTotal']
        : ['groupName', 'paymentDate', 'submittedAmount', 'status'],
    filters: [
      ...reportFilters,
      ...(kind === 'payments'
        ? [
            select(
              'paymentStatus',
              'Payment status',
              [
                'SUBMITTED',
                'VERIFIED',
                'RETURNED_FOR_CORRECTION',
                'REJECTED',
                'APPROVED',
                'REVERSED',
              ],
              { required: false },
            ),
          ]
        : []),
    ],
    actions: [
      action('Export CSV', '/reports/' + kind + '/exports', 'REPORT_EXPORT', [reason], {
        download: kind + '-report.csv',
        note: 'Exports use the current filters and are audited. Maximum 5,000 rows.',
      }),
    ],
  })),
];

const loans = resources.find((r) => r.key === 'loans')!;
resources.push({
  ...loans,
  key: 'group-loans',
  path: '/groups/{groupId}/loans',
  context: ['groupId'],
});
const payments = resources.find((r) => r.key === 'payments')!;
resources.push({
  ...payments,
  key: 'loan-payments',
  path: '/loans/{loanId}/repayment-drafts',
  context: ['loanId'],
});
resources.push({
  ...resources.find((r) => r.key === 'verification')!,
  key: 'submission-history',
  title: 'Submission history',
  path: '/repayment-drafts/{draftId}/submissions',
  context: ['draftId'],
});
for (const [key, prefix, permission] of [
  [
    'reversal-proof',
    '/repayment-submissions/{submissionId}/reversal-requests/{requestId}',
    'REPAYMENT_REVERSE',
  ],
  ['closure-proof', '/loans/{loanId}/closure-requests/{requestId}', 'LOAN_CLOSURE_REQUEST'],
]) {
  resources.push({
    key,
    title: 'Bank evidence',
    path: prefix + '/evidence',
    context: key === 'closure-proof' ? ['loanId', 'requestId'] : ['submissionId', 'requestId'],
    columns: ['originalName', 'status', 'byteSize'],
    actions: [
      action(
        'Upload bank evidence',
        prefix + '/evidence',
        permission,
        [reqRev, f('file', 'Bank image or PDF', 'file'), reason],
        { multipart: true },
      ),
    ],
    rowActions: [
      action('Scan evidence', prefix + '/evidence/{id}/security-scan', permission, [], {
        statuses: ['QUARANTINED'],
      }),
      {
        label: 'Download evidence',
        path: prefix + '/evidence/{id}/content',
        fields: [],
        read: true,
        download: 'bank-evidence',
      },
    ],
  });
}

// Related views available without selecting an import or policy row.
resources
  .find((r) => r.key === 'statements')!
  .links!.push(
    { label: 'Bank transactions', resource: 'transactions', context: { loanId: '$loanId' } },
    {
      label: 'Reconciliation summary',
      resource: 'reconciliation-summary',
      context: { loanId: '$loanId' },
    },
  );
resources
  .find((r) => r.key === 'submission-history')!
  .links!.push({ label: 'Posted ledger', resource: 'ledger', context: { submissionId: 'id' } });

export function label(key: string): string {
  const leaf = key.split('.').at(-1) ?? key;
  return leaf.replace(/([a-z])([A-Z])/g, '$1 $2').replace(/^./, (v) => v.toUpperCase());
}

// Navigation and form hints mirror server authority; requests are still reauthorized by the server.
for (const resource of resources) {
  if (['policy', 'runs', 'reminder-schedules', 'attempts'].includes(resource.key))
    resource.organization = true;
  for (const command of [...(resource.actions ?? []), ...(resource.rowActions ?? [])]) {
    if (command.label === 'Create group') command.organization = true;
    if (command.label === 'Select allocation mode') {
      command.permission = 'LOAN_APPROVE';
      command.organization = true;
    }
    if (command.permission === 'REMINDER_SEND' || command.permission === 'RECONCILIATION_MANAGE')
      command.organization = true;
    if (command.label === 'Register loan') {
      const field = command.fields.find((f) => f.key === 'allocationMode');
      if (field) field.required = false;
    }
  }
}

resources.push(
  {
    key: 'reconciliation-events',
    title: 'Unmatched internal events',
    path: '/loans/{loanId}/reconciliation-unmatched-events',
    context: ['loanId'],
    permission: 'RECONCILIATION_VIEW',
    columns: ['kind', 'amount', 'eventDate', 'reference'],
    filters: [f('from', 'From', 'date'), f('to', 'To', 'date')],
  },
  {
    key: 'reminder-revisions',
    title: 'Scheduled reminder revisions',
    path: '/loans/{loanId}/reminder-schedules/{recipientId}/{category}/revisions',
    context: ['loanId', 'recipientId', 'category'],
    permission: 'REMINDER_SEND',
    organization: true,
    columns: ['revision', 'enabled', 'policyRevision', 'pollMinutes', 'configuredAt'],
  },
  {
    key: 'reversal-ledger',
    title: 'Reversal ledger',
    path: '/repayment-submissions/{submissionId}/reversal-requests/{requestId}/ledger',
    context: ['submissionId', 'requestId'],
    permission: 'REPAYMENT_REVERSE',
    organization: true,
    columns: [],
    single: true,
  },
  {
    key: 'payment-decision',
    title: 'Payment approval decision',
    path: '/repayment-submissions/{submissionId}/approval',
    context: ['submissionId'],
    permission: 'REPAYMENT_VIEW',
    columns: [],
    single: true,
  },
  {
    key: 'loan-approval',
    title: 'Loan activation decision',
    path: '/loans/{loanId}/approval',
    context: ['loanId'],
    permission: 'LOAN_VIEW',
    columns: [],
    single: true,
  },
);
resources
  .find((r) => r.key === 'statements')!
  .links!.push({
    label: 'Unmatched internal events',
    resource: 'reconciliation-events',
    context: { loanId: '$loanId' },
  });
resources
  .find((r) => r.key === 'reminder-schedules')!
  .links!.push({
    label: 'Revisions',
    resource: 'reminder-revisions',
    context: { loanId: '$loanId', recipientId: 'recipientId', category: 'category' },
  });
resources
  .find((r) => r.key === 'reversals')!
  .links!.push({
    label: 'Reversal ledger',
    resource: 'reversal-ledger',
    context: { submissionId: '$submissionId', requestId: 'id' },
  });
resources
  .find((r) => r.key === 'submission-history')!
  .links!.push({
    label: 'Approval decision',
    resource: 'payment-decision',
    context: { submissionId: 'id' },
  });
for (const key of ['loans'])
  resources
    .find((r) => r.key === key)!
    .links!.push({
      label: 'Activation decision',
      resource: 'loan-approval',
      context: { loanId: 'id' },
    });

// Role codes have a stricter server rule than group/bank/geography codes.
for (const command of resources.find((r) => r.key === 'roles')?.actions ?? []) {
  command.fields = command.fields.map((field) =>
    field.key === 'code'
      ? {
          ...field,
          pattern: '[A-Z][A-Z0-9_]{2,59}',
          hint: 'Use 3?60 uppercase letters, numbers or underscores. Start with a letter.',
        }
      : field,
  );
}
resources.find((r) => r.key === 'groups')!.note =
  'Create a Village in Geography first, then select it when creating the group. A district or block cannot be used as the village.';
