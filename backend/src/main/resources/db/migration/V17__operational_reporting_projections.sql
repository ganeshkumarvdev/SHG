-- Read projections only. No posting, allocation, approval or original transaction is changed.
CREATE VIEW reporting_loan_facts AS
SELECT l.id AS loan_id,l.group_id,l.status AS loan_status,l.created_at AS registered_at,
       b.name AS bank_name,a.id AS approval_id,a.schedule_version_id,a.approval_date,
       t.sanctioned_amount,t.disbursed_amount,
       coalesce(p.gross_receipts,0) AS gross_receipts,coalesce(r.reversed_receipts,0) AS reversed_receipts
FROM shg_loans l
JOIN bank_branches branch ON branch.id=l.branch_id JOIN banks b ON b.id=branch.bank_id
LEFT JOIN loan_approvals a ON a.loan_id=l.id
LEFT JOIN loan_term_versions t ON t.id=a.terms_version_id
LEFT JOIN (SELECT loan_id,sum(amount) AS gross_receipts FROM financial_ledger_batches GROUP BY loan_id) p ON p.loan_id=l.id
LEFT JOIN (SELECT loan_id,sum(amount) AS reversed_receipts FROM financial_ledger_reversals GROUP BY loan_id) r ON r.loan_id=l.id;

CREATE VIEW reporting_installment_balances AS
SELECT s.id AS installment_id,s.loan_id,s.schedule_version_id,s.installment_number,s.due_date,s.total AS scheduled_amount,
       coalesce(a.applied_amount,0) AS applied_amount,s.total-coalesce(a.applied_amount,0) AS unpaid_amount
FROM loan_schedules s JOIN loan_approvals approved ON approved.loan_id=s.loan_id AND approved.schedule_version_id=s.schedule_version_id
LEFT JOIN (SELECT installment_id,sum(amount) AS applied_amount FROM effective_repayment_allocations GROUP BY installment_id) a ON a.installment_id=s.id;

CREATE VIEW reporting_payment_facts AS
SELECT s.id AS submission_id,s.loan_id,s.submitted_at,r.payment_date,r.amount,
       d.latest_submission_id=s.id AS current_submission,
       CASE WHEN reversed.id IS NOT NULL THEN 'REVERSED' ELSE coalesce(a.verdict,v.verdict,'SUBMITTED') END AS payment_status
FROM repayment_submissions s JOIN repayment_drafts d ON d.id=s.draft_id JOIN repayment_draft_revisions r ON r.id=s.revision_id
LEFT JOIN payment_verifications v ON v.submission_id=s.id LEFT JOIN payment_approvals a ON a.submission_id=s.id
LEFT JOIN financial_ledger_batches batch ON batch.approval_id=a.id
LEFT JOIN financial_ledger_reversals reversed ON reversed.original_batch_id=batch.id;
