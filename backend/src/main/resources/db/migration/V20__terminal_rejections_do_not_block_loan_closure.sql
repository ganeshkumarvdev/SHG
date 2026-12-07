-- Completed rejections retain their history but are not pending financial intake.
-- Keep drafts, returns, submitted/verified claims and mismatched source revisions blocking.
CREATE OR REPLACE FUNCTION loan_closure_blockers(target UUID) RETURNS TEXT[] LANGUAGE SQL STABLE AS $$
 SELECT array_remove(ARRAY[
  CASE WHEN NOT EXISTS(SELECT 1 FROM loan_approvals WHERE loan_id=target) THEN 'APPROVED_LOAN_REQUIRED' END,
  CASE WHEN NOT EXISTS(SELECT 1 FROM shg_loans WHERE id=target AND status IN ('ACTIVE','SETTLED')) THEN 'LOAN_NOT_ACTIVE_OR_SETTLED' END,
  CASE WHEN EXISTS(SELECT 1 FROM reporting_installment_balances WHERE loan_id=target AND unpaid_amount<>0) THEN 'SCHEDULE_UNPAID' END,
  CASE WHEN EXISTS(SELECT 1 FROM financial_ledger_entries e WHERE e.loan_id=target AND e.account='UNAPPLIED_CONTROL'
       AND NOT EXISTS(SELECT 1 FROM financial_ledger_reversals r WHERE r.original_batch_id=e.batch_id)) THEN 'UNAPPLIED_RECEIPTS' END,
  CASE WHEN EXISTS(SELECT 1 FROM repayment_drafts d LEFT JOIN repayment_submissions s ON s.id=d.latest_submission_id
       LEFT JOIN payment_verifications v ON v.submission_id=s.id LEFT JOIN payment_approvals a ON a.submission_id=s.id
       WHERE d.loan_id=target AND d.status<>'CANCELLED'
       AND NOT (d.status='REJECTED' AND s.id IS NOT NULL AND d.current_revision_id=s.revision_id
                AND coalesce(a.verdict,v.verdict,'SUBMITTED')='REJECTED') AND
        (s.id IS NULL OR coalesce(a.verdict,v.verdict,'SUBMITTED')<>'APPROVED' OR d.current_revision_id<>s.revision_id)) THEN 'UNRESOLVED_REPAYMENT' END,
  CASE WHEN EXISTS(SELECT 1 FROM payment_reversal_requests r WHERE r.loan_id=target
       AND NOT EXISTS(SELECT 1 FROM payment_reversal_decisions d WHERE d.request_id=r.id)) THEN 'PAYMENT_REVERSAL_PENDING' END,
  CASE WHEN NOT EXISTS(SELECT 1 FROM bank_statement_imports WHERE loan_id=target) THEN 'BANK_RECONCILIATION_SOURCE_REQUIRED' END,
  CASE WHEN EXISTS(SELECT 1 FROM bank_statement_transactions t WHERE t.loan_id=target
       AND NOT EXISTS(SELECT 1 FROM active_bank_reconciliation_matches m WHERE m.transaction_id=t.id)) THEN 'UNMATCHED_BANK_TRANSACTIONS' END,
  CASE WHEN EXISTS(SELECT 1 FROM reconciliation_ledger_events e WHERE e.loan_id=target
       AND NOT EXISTS(SELECT 1 FROM active_bank_reconciliation_matches m WHERE m.payment_batch_id=e.event_id OR m.reversal_batch_id=e.event_id)) THEN 'UNMATCHED_LEDGER_EVENTS' END
 ],NULL)
$$;
