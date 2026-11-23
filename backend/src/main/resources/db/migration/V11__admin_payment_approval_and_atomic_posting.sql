ALTER TABLE repayment_allocation_plans ADD CONSTRAINT plan_approval_source UNIQUE(id,submission_id,loan_id,verification_id);
ALTER TABLE repayment_allocation_plan_lines ADD CONSTRAINT plan_line_posting_source UNIQUE(plan_id,installment_id,amount);
ALTER TABLE loan_schedules ADD CONSTRAINT installment_posting_loan UNIQUE(id,loan_id);

CREATE TABLE payment_approvals (
    id UUID PRIMARY KEY,submission_id UUID NOT NULL UNIQUE,loan_id UUID NOT NULL,revision_id UUID NOT NULL,verification_id UUID NOT NULL,
    verification_verdict VARCHAR(30) NOT NULL DEFAULT 'VERIFIED' CHECK(verification_verdict='VERIFIED'),plan_id UUID,
    verdict VARCHAR(30) NOT NULL CHECK(verdict IN ('APPROVED','RETURNED_FOR_CORRECTION','REJECTED')),
    draft_version BIGINT NOT NULL CHECK(draft_version>=0),plan_revision INTEGER NOT NULL CHECK(plan_revision>=0),
    bank_allocation_confirmed BOOLEAN NOT NULL,advance_approved BOOLEAN NOT NULL,
    decided_by UUID NOT NULL REFERENCES users(id),decided_at TIMESTAMPTZ NOT NULL,reason VARCHAR(1000) NOT NULL CHECK(length(btrim(reason))>0),
    created_xid XID8 NOT NULL DEFAULT pg_current_xact_id(),
    FOREIGN KEY(submission_id,loan_id,revision_id) REFERENCES repayment_submissions(id,loan_id,revision_id),
    FOREIGN KEY(verification_id,submission_id,verification_verdict) REFERENCES payment_verifications(id,submission_id,verdict),
    FOREIGN KEY(plan_id,submission_id,loan_id,verification_id) REFERENCES repayment_allocation_plans(id,submission_id,loan_id,verification_id),
    CHECK(verdict<>'APPROVED' OR (plan_id IS NOT NULL AND bank_allocation_confirmed)),
    UNIQUE(id,loan_id),UNIQUE(id,loan_id,plan_id)
);
CREATE INDEX ix_payment_approval_actor ON payment_approvals(decided_by,decided_at);
CREATE INDEX ix_payment_approval_source ON payment_approvals(submission_id,loan_id,revision_id);
CREATE INDEX ix_payment_approval_verification ON payment_approvals(verification_id,submission_id,verification_verdict);
CREATE INDEX ix_payment_approval_plan ON payment_approvals(plan_id,submission_id,loan_id,verification_id);

CREATE TABLE repayment_allocations (
    id UUID PRIMARY KEY,approval_id UUID NOT NULL,plan_id UUID NOT NULL,loan_id UUID NOT NULL,schedule_version_id UUID NOT NULL,
    installment_id UUID NOT NULL,amount NUMERIC(19,2) NOT NULL CHECK(amount>0),
    FOREIGN KEY(approval_id,loan_id,plan_id) REFERENCES payment_approvals(id,loan_id,plan_id),
    FOREIGN KEY(plan_id,installment_id,amount) REFERENCES repayment_allocation_plan_lines(plan_id,installment_id,amount),
    FOREIGN KEY(installment_id,loan_id,schedule_version_id) REFERENCES loan_schedules(id,loan_id,schedule_version_id),
    UNIQUE(approval_id,installment_id)
);
CREATE INDEX ix_posted_allocations_installment ON repayment_allocations(installment_id);
CREATE INDEX ix_posted_allocations_loan ON repayment_allocations(loan_id,schedule_version_id);
CREATE INDEX ix_posted_allocations_plan ON repayment_allocations(plan_id,installment_id,amount);

CREATE TABLE financial_ledger_batches (
    id UUID PRIMARY KEY,approval_id UUID NOT NULL UNIQUE,loan_id UUID NOT NULL,currency VARCHAR(3) NOT NULL DEFAULT 'INR' CHECK(currency='INR'),
    amount NUMERIC(19,2) NOT NULL CHECK(amount>0),posted_by UUID NOT NULL REFERENCES users(id),posted_at TIMESTAMPTZ NOT NULL,
    created_xid XID8 NOT NULL DEFAULT pg_current_xact_id(),FOREIGN KEY(approval_id,loan_id) REFERENCES payment_approvals(id,loan_id),UNIQUE(id,loan_id)
);
CREATE INDEX ix_ledger_batches_loan ON financial_ledger_batches(loan_id,posted_at);
CREATE INDEX ix_ledger_batches_actor ON financial_ledger_batches(posted_by);
CREATE TABLE financial_ledger_entries (
    id UUID PRIMARY KEY,batch_id UUID NOT NULL,loan_id UUID NOT NULL,installment_id UUID,
    side VARCHAR(6) NOT NULL CHECK(side IN ('DEBIT','CREDIT')),
    account VARCHAR(30) NOT NULL CHECK(account IN ('RECEIPT_CONTROL','INSTALLMENT_APPLICATION','UNAPPLIED_CONTROL')),
    amount NUMERIC(19,2) NOT NULL CHECK(amount>0),FOREIGN KEY(batch_id,loan_id) REFERENCES financial_ledger_batches(id,loan_id),
    FOREIGN KEY(installment_id,loan_id) REFERENCES loan_schedules(id,loan_id),
    CHECK((account='RECEIPT_CONTROL' AND side='DEBIT' AND installment_id IS NULL)
       OR (account='INSTALLMENT_APPLICATION' AND side='CREDIT' AND installment_id IS NOT NULL)
       OR (account='UNAPPLIED_CONTROL' AND side='CREDIT' AND installment_id IS NULL))
);
CREATE UNIQUE INDEX ix_ledger_receipt_once ON financial_ledger_entries(batch_id) WHERE account='RECEIPT_CONTROL';
CREATE UNIQUE INDEX ix_ledger_unapplied_once ON financial_ledger_entries(batch_id) WHERE account='UNAPPLIED_CONTROL';
CREATE UNIQUE INDEX ix_ledger_installment_once ON financial_ledger_entries(batch_id,installment_id) WHERE account='INSTALLMENT_APPLICATION';
CREATE INDEX ix_ledger_entries_loan ON financial_ledger_entries(loan_id,account);
CREATE INDEX ix_ledger_entries_installment ON financial_ledger_entries(installment_id,loan_id);

CREATE FUNCTION has_payment_approval_authority(actor UUID,at_time TIMESTAMPTZ) RETURNS BOOLEAN LANGUAGE SQL STABLE AS $$
    SELECT EXISTS(SELECT 1 FROM users u JOIN user_roles ur ON ur.user_id=u.id JOIN roles r ON r.id=ur.role_id AND r.enabled
      JOIN role_permissions rp ON rp.role_id=r.id JOIN user_organization_assignments a ON a.user_role_id=ur.id
      WHERE u.id=actor AND u.active AND NOT u.must_change_password AND rp.permission_code='REPAYMENT_APPROVE'
        AND ur.revoked_at IS NULL AND ur.valid_from<=at_time AND (ur.valid_to IS NULL OR ur.valid_to>at_time)
        AND a.valid_from<=at_time AND (a.valid_to IS NULL OR a.valid_to>at_time))
$$;
CREATE FUNCTION validate_final_payment_review() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE source repayment_submissions%ROWTYPE;draft repayment_drafts%ROWTYPE;plan repayment_allocation_plans%ROWTYPE;latest INTEGER;
BEGIN
    PERFORM 1 FROM shg_loans WHERE id=NEW.loan_id FOR UPDATE;
    SELECT * INTO source FROM repayment_submissions WHERE id=NEW.submission_id;
    SELECT * INTO draft FROM repayment_drafts WHERE id=source.draft_id FOR UPDATE;
    SELECT coalesce(max(revision),0) INTO latest FROM repayment_allocation_plans WHERE submission_id=NEW.submission_id;
    IF draft.status IS DISTINCT FROM 'VERIFIED' OR draft.latest_submission_id IS DISTINCT FROM NEW.submission_id
        OR draft.current_revision_id IS DISTINCT FROM NEW.revision_id OR draft.version<>NEW.draft_version
        OR NEW.plan_revision<>latest OR NEW.created_xid<>pg_current_xact_id()
        OR NOT has_payment_approval_authority(NEW.decided_by,NEW.decided_at)
        OR NEW.decided_by=source.submitted_by OR NEW.decided_by=draft.created_by
        OR EXISTS(SELECT 1 FROM repayment_draft_revisions r WHERE r.draft_id=draft.id AND r.created_by=NEW.decided_by)
        OR EXISTS(SELECT 1 FROM payment_verifications v WHERE v.id=NEW.verification_id AND v.reviewed_by=NEW.decided_by)
        OR EXISTS(SELECT 1 FROM repayment_allocation_plans p JOIN repayment_submissions s ON s.id=p.submission_id
            WHERE s.draft_id=draft.id AND p.prepared_by=NEW.decided_by) THEN
        RAISE EXCEPTION 'Final review requires current verified facts and an independent organization-authorized Admin' USING ERRCODE='23514';
    END IF;
    IF NEW.plan_id IS NOT NULL THEN
        SELECT * INTO plan FROM repayment_allocation_plans WHERE id=NEW.plan_id;
        IF plan.revision<>latest THEN RAISE EXCEPTION 'Select the current plan revision' USING ERRCODE='23514';END IF;
    END IF;
    IF NEW.verdict='APPROVED' THEN
        IF plan.id IS NULL OR NOT NEW.bank_allocation_confirmed
            OR NOT EXISTS(SELECT 1 FROM shg_loans l JOIN loan_approvals a ON a.loan_id=l.id JOIN loan_allocation_settings settings ON settings.id=a.allocation_setting_id
              JOIN repayment_draft_revisions r ON r.id=NEW.revision_id
              WHERE l.id=NEW.loan_id AND l.status='ACTIVE' AND a.id=plan.loan_approval_id AND settings.mode='MANUAL'
                AND a.terms_version_id=l.latest_terms_id AND a.schedule_version_id=l.latest_schedule_id
                AND r.captured_terms_version_id=a.terms_version_id AND r.captured_schedule_version_id=a.schedule_version_id)
            OR (NOT NEW.advance_approved AND EXISTS(SELECT 1 FROM repayment_allocation_plan_lines p JOIN loan_schedules s ON s.id=p.installment_id
              JOIN repayment_draft_revisions r ON r.id=NEW.revision_id WHERE p.plan_id=plan.id AND s.due_date>r.payment_date)) THEN
            RAISE EXCEPTION 'Posting requires approved manual bank context and explicit bank/advance confirmation' USING ERRCODE='23514';
        END IF;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER final_payment_review_valid BEFORE INSERT ON payment_approvals FOR EACH ROW EXECUTE FUNCTION validate_final_payment_review();

CREATE FUNCTION validate_official_allocation() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE total NUMERIC;applied NUMERIC;
BEGIN
    PERFORM 1 FROM shg_loans WHERE id=NEW.loan_id FOR UPDATE;
    SELECT s.total INTO total FROM loan_schedules s WHERE s.id=NEW.installment_id FOR UPDATE;
    IF NOT EXISTS(SELECT 1 FROM payment_approvals a WHERE a.id=NEW.approval_id AND a.verdict='APPROVED' AND a.created_xid=pg_current_xact_id()) THEN
        RAISE EXCEPTION 'Official allocations belong only to the current approval transaction' USING ERRCODE='23514';
    END IF;
    SELECT coalesce(sum(amount),0) INTO applied FROM repayment_allocations WHERE installment_id=NEW.installment_id;
    IF applied+NEW.amount>total THEN RAISE EXCEPTION 'Official allocation exceeds remaining scheduled amount' USING ERRCODE='23514';END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER official_allocation_valid BEFORE INSERT ON repayment_allocations FOR EACH ROW EXECUTE FUNCTION validate_official_allocation();
CREATE FUNCTION validate_ledger_creation_window() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF TG_TABLE_NAME='financial_ledger_batches' THEN
        IF NEW.created_xid<>pg_current_xact_id() OR NOT EXISTS(SELECT 1 FROM payment_approvals a WHERE a.id=NEW.approval_id
            AND a.verdict='APPROVED' AND a.created_xid=pg_current_xact_id()) THEN
            RAISE EXCEPTION 'Ledger batch belongs to its approval transaction' USING ERRCODE='23514';
        END IF;
    ELSE
        IF NOT EXISTS(SELECT 1 FROM financial_ledger_batches b WHERE b.id=NEW.batch_id AND b.created_xid=pg_current_xact_id()) THEN
            RAISE EXCEPTION 'A posted ledger cannot receive new entries' USING ERRCODE='23514';
        END IF;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER ledger_batch_window BEFORE INSERT ON financial_ledger_batches FOR EACH ROW EXECUTE FUNCTION validate_ledger_creation_window();
CREATE TRIGGER ledger_entry_window BEFORE INSERT ON financial_ledger_entries FOR EACH ROW EXECUTE FUNCTION validate_ledger_creation_window();

CREATE FUNCTION reconcile_final_payment_posting() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE plan repayment_allocation_plans%ROWTYPE;batch financial_ledger_batches%ROWTYPE;line_count BIGINT;entry_count BIGINT;debits NUMERIC;credits NUMERIC;
BEGIN
    IF NEW.verdict<>'APPROVED' THEN
        IF EXISTS(SELECT 1 FROM financial_ledger_batches WHERE approval_id=NEW.id) OR EXISTS(SELECT 1 FROM repayment_allocations WHERE approval_id=NEW.id) THEN
            RAISE EXCEPTION 'Negative decisions cannot post money' USING ERRCODE='23514';
        END IF;RETURN NULL;
    END IF;
    SELECT * INTO plan FROM repayment_allocation_plans WHERE id=NEW.plan_id;
    SELECT * INTO batch FROM financial_ledger_batches WHERE approval_id=NEW.id;
    SELECT count(*) INTO line_count FROM repayment_allocation_plan_lines WHERE plan_id=plan.id;
    IF batch.id IS NULL OR batch.amount<>plan.receipt_amount OR batch.posted_by<>NEW.decided_by OR batch.posted_at<>NEW.decided_at
        OR (SELECT count(*) FROM repayment_allocations WHERE approval_id=NEW.id)<>line_count
        OR EXISTS(SELECT 1 FROM repayment_allocation_plan_lines p WHERE p.plan_id=plan.id AND NOT EXISTS(
            SELECT 1 FROM repayment_allocations a WHERE a.approval_id=NEW.id AND a.installment_id=p.installment_id AND a.amount=p.amount)) THEN
        RAISE EXCEPTION 'Approval must retain its exact allocations and receipt batch' USING ERRCODE='23514';
    END IF;
    SELECT count(*),coalesce(sum(amount) FILTER(WHERE side='DEBIT'),0),coalesce(sum(amount) FILTER(WHERE side='CREDIT'),0)
        INTO entry_count,debits,credits FROM financial_ledger_entries WHERE batch_id=batch.id;
    IF debits<>plan.receipt_amount OR credits<>plan.receipt_amount
        OR entry_count<>(1+line_count+(CASE WHEN plan.unapplied_amount>0 THEN 1 ELSE 0 END))
        OR NOT EXISTS(SELECT 1 FROM financial_ledger_entries e WHERE e.batch_id=batch.id AND e.account='RECEIPT_CONTROL' AND e.amount=plan.receipt_amount)
        OR EXISTS(SELECT 1 FROM repayment_allocations a WHERE a.approval_id=NEW.id AND NOT EXISTS(SELECT 1 FROM financial_ledger_entries e
            WHERE e.batch_id=batch.id AND e.account='INSTALLMENT_APPLICATION' AND e.installment_id=a.installment_id AND e.amount=a.amount))
        OR (plan.unapplied_amount>0 AND NOT EXISTS(SELECT 1 FROM financial_ledger_entries e WHERE e.batch_id=batch.id AND e.account='UNAPPLIED_CONTROL' AND e.amount=plan.unapplied_amount)) THEN
        RAISE EXCEPTION 'Ledger must balance and match receipt, installment and unapplied control amounts' USING ERRCODE='23514';
    END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER final_payment_posting_reconciled AFTER INSERT ON payment_approvals
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION reconcile_final_payment_posting();

ALTER TABLE repayment_drafts DROP CONSTRAINT repayment_draft_workflow_status;
ALTER TABLE repayment_drafts ADD CONSTRAINT repayment_draft_workflow_status CHECK(status IN ('DRAFT','CANCELLED','SUBMITTED','VERIFIED','RETURNED_FOR_CORRECTION','REJECTED','APPROVED'));
CREATE OR REPLACE FUNCTION protect_repayment_draft_identity() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.id IS DISTINCT FROM OLD.id OR NEW.loan_id IS DISTINCT FROM OLD.loan_id OR NEW.created_by IS DISTINCT FROM OLD.created_by
        OR NEW.created_at IS DISTINCT FROM OLD.created_at OR OLD.status IN ('CANCELLED','APPROVED','REJECTED') OR NEW.version<>OLD.version+1 THEN
        RAISE EXCEPTION 'Repayment identity, terminal history or version cannot change' USING ERRCODE='23514';END IF;
    IF NOT((OLD.status='DRAFT' AND NEW.status IN ('DRAFT','SUBMITTED','CANCELLED'))
        OR (OLD.status='SUBMITTED' AND NEW.status IN ('VERIFIED','RETURNED_FOR_CORRECTION','REJECTED'))
        OR (OLD.status='VERIFIED' AND NEW.status IN ('APPROVED','RETURNED_FOR_CORRECTION','REJECTED'))
        OR (OLD.status='RETURNED_FOR_CORRECTION' AND NEW.status IN ('DRAFT','CANCELLED'))) THEN
        RAISE EXCEPTION 'Invalid repayment review transition' USING ERRCODE='23514';END IF;
    IF OLD.status IN ('SUBMITTED','VERIFIED') AND (NEW.current_revision_id IS DISTINCT FROM OLD.current_revision_id OR NEW.latest_submission_id IS DISTINCT FROM OLD.latest_submission_id) THEN
        RAISE EXCEPTION 'Reviewed facts and request identity are frozen' USING ERRCODE='23514';END IF;
    IF OLD.status='RETURNED_FOR_CORRECTION' AND NEW.status='DRAFT' AND NEW.current_revision_id=OLD.current_revision_id THEN
        RAISE EXCEPTION 'A returned repayment requires a new revision' USING ERRCODE='23514';END IF;
    RETURN NEW;
END $$;
CREATE OR REPLACE FUNCTION require_repayment_workflow_consistency() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE actual repayment_drafts%ROWTYPE;submitted repayment_submissions%ROWTYPE;decision VARCHAR(30);target UUID;
BEGIN
    IF TG_TABLE_NAME='repayment_drafts' THEN target=NEW.id;
    ELSIF TG_TABLE_NAME='repayment_submissions' THEN target=NEW.draft_id;
    ELSE SELECT draft_id INTO target FROM repayment_submissions WHERE id=NEW.submission_id;END IF;
    SELECT * INTO actual FROM repayment_drafts WHERE id=target;
    IF TG_TABLE_NAME='repayment_submissions' THEN
        IF actual.latest_submission_id IS DISTINCT FROM NEW.id THEN RAISE EXCEPTION 'New request must become current' USING ERRCODE='23514';END IF;
    ELSIF TG_TABLE_NAME IN ('payment_verifications','payment_approvals') THEN
        IF actual.latest_submission_id IS DISTINCT FROM NEW.submission_id THEN RAISE EXCEPTION 'Review must target current request' USING ERRCODE='23514';END IF;
    END IF;
    IF actual.latest_submission_id IS NULL THEN RETURN NULL;END IF;
    SELECT * INTO submitted FROM repayment_submissions WHERE id=actual.latest_submission_id;
    SELECT coalesce(a.verdict,v.verdict,'SUBMITTED') INTO decision FROM repayment_submissions s
      LEFT JOIN payment_verifications v ON v.submission_id=s.id LEFT JOIN payment_approvals a ON a.submission_id=s.id WHERE s.id=submitted.id;
    IF actual.status IN ('SUBMITTED','VERIFIED','RETURNED_FOR_CORRECTION','REJECTED','APPROVED') THEN
        IF actual.current_revision_id IS DISTINCT FROM submitted.revision_id OR actual.status IS DISTINCT FROM decision THEN
            RAISE EXCEPTION 'Repayment must match retained request and final decision' USING ERRCODE='23514';END IF;
    ELSIF actual.status='DRAFT' AND (decision IS DISTINCT FROM 'RETURNED_FOR_CORRECTION' OR actual.current_revision_id=submitted.revision_id) THEN
        RAISE EXCEPTION 'Correction requires a returned request and new facts' USING ERRCODE='23514';END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER final_payment_state_consistent AFTER INSERT ON payment_approvals
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION require_repayment_workflow_consistency();
CREATE TRIGGER final_payment_approval_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON payment_approvals FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER posted_allocation_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON repayment_allocations FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER ledger_batch_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON financial_ledger_batches FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER ledger_entry_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON financial_ledger_entries FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
