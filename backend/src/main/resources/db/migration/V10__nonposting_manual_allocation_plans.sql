INSERT INTO permissions(code,description) VALUES ('REPAYMENT_ALLOCATE','Prepare non-posting allocation plans for verified payments in assigned groups');

ALTER TABLE repayment_submissions ADD CONSTRAINT submission_allocation_source UNIQUE(id,loan_id,revision_id);
ALTER TABLE payment_verifications ADD CONSTRAINT verification_allocation_source UNIQUE(id,submission_id,verdict);
ALTER TABLE loan_approvals ADD CONSTRAINT approval_allocation_source UNIQUE(id,loan_id,schedule_version_id,allocation_setting_id);
ALTER TABLE loan_schedules ADD CONSTRAINT installment_allocation_source UNIQUE(id,loan_id,schedule_version_id);

CREATE TABLE repayment_allocation_plans (
    id UUID PRIMARY KEY,submission_id UUID NOT NULL,loan_id UUID NOT NULL,revision_id UUID NOT NULL,
    verification_id UUID NOT NULL,verification_verdict VARCHAR(30) NOT NULL DEFAULT 'VERIFIED' CHECK(verification_verdict='VERIFIED'),
    loan_approval_id UUID NOT NULL,schedule_version_id UUID NOT NULL,allocation_setting_id UUID NOT NULL,
    revision INTEGER NOT NULL CHECK(revision>0),receipt_amount NUMERIC(19,2) NOT NULL CHECK(receipt_amount>0),
    unapplied_amount NUMERIC(19,2) NOT NULL CHECK(unapplied_amount>=0 AND unapplied_amount<=receipt_amount),
    advance_requested BOOLEAN NOT NULL,bank_source_reference VARCHAR(200) NOT NULL CHECK(length(btrim(bank_source_reference))>0),
    reason VARCHAR(1000) NOT NULL CHECK(length(btrim(reason))>0),prepared_by UUID NOT NULL REFERENCES users(id),prepared_at TIMESTAMPTZ NOT NULL,
    created_xid XID8 NOT NULL DEFAULT pg_current_xact_id(),
    FOREIGN KEY(submission_id,loan_id,revision_id) REFERENCES repayment_submissions(id,loan_id,revision_id),
    FOREIGN KEY(verification_id,submission_id,verification_verdict) REFERENCES payment_verifications(id,submission_id,verdict),
    FOREIGN KEY(loan_approval_id,loan_id,schedule_version_id,allocation_setting_id) REFERENCES loan_approvals(id,loan_id,schedule_version_id,allocation_setting_id),
    UNIQUE(submission_id,revision),UNIQUE(id,loan_id,schedule_version_id)
);
CREATE INDEX ix_allocation_plans_loan ON repayment_allocation_plans(loan_id,submission_id);
CREATE INDEX ix_allocation_plans_revision ON repayment_allocation_plans(revision_id);
CREATE INDEX ix_allocation_plans_verification ON repayment_allocation_plans(verification_id,submission_id,verification_verdict);
CREATE INDEX ix_allocation_plans_approval ON repayment_allocation_plans(loan_approval_id,loan_id,schedule_version_id,allocation_setting_id);
CREATE INDEX ix_allocation_plans_author ON repayment_allocation_plans(prepared_by,prepared_at);

CREATE TABLE repayment_allocation_plan_lines (
    plan_id UUID NOT NULL,loan_id UUID NOT NULL,schedule_version_id UUID NOT NULL,installment_id UUID NOT NULL,
    amount NUMERIC(19,2) NOT NULL CHECK(amount>0),PRIMARY KEY(plan_id,installment_id),
    FOREIGN KEY(plan_id,loan_id,schedule_version_id) REFERENCES repayment_allocation_plans(id,loan_id,schedule_version_id),
    FOREIGN KEY(installment_id,loan_id,schedule_version_id) REFERENCES loan_schedules(id,loan_id,schedule_version_id)
);
CREATE INDEX ix_allocation_lines_installment ON repayment_allocation_plan_lines(installment_id,loan_id,schedule_version_id);

CREATE FUNCTION validate_allocation_plan_window() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE eligible BOOLEAN;next_revision INTEGER;
BEGIN
    -- Serialize source-state changes and revision numbering even for direct SQL writers.
    PERFORM 1 FROM shg_loans WHERE id=NEW.loan_id FOR UPDATE;
    SELECT EXISTS(SELECT 1 FROM repayment_submissions s JOIN repayment_drafts d ON d.id=s.draft_id
        JOIN repayment_draft_revisions r ON r.id=s.revision_id JOIN shg_loans l ON l.id=s.loan_id
        JOIN loan_approvals a ON a.id=NEW.loan_approval_id AND a.loan_id=l.id
        JOIN loan_allocation_settings settings ON settings.id=a.allocation_setting_id
        WHERE s.id=NEW.submission_id AND s.loan_id=NEW.loan_id AND s.revision_id=NEW.revision_id
          AND d.latest_submission_id=s.id AND d.current_revision_id=s.revision_id AND d.status='VERIFIED'
          AND l.status='ACTIVE' AND l.latest_terms_id=a.terms_version_id AND l.latest_schedule_id=a.schedule_version_id
          AND r.captured_terms_version_id=a.terms_version_id AND r.captured_schedule_version_id=a.schedule_version_id
          AND r.amount=NEW.receipt_amount AND settings.mode='MANUAL') INTO eligible;
    SELECT coalesce(max(revision),0)+1 INTO next_revision FROM repayment_allocation_plans WHERE submission_id=NEW.submission_id;
    IF NOT eligible OR NEW.revision<>next_revision OR NEW.created_xid<>pg_current_xact_id() THEN
        RAISE EXCEPTION 'Allocation requires current verified facts, an approved active manual loan and the next revision' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER allocation_plan_window BEFORE INSERT ON repayment_allocation_plans FOR EACH ROW EXECUTE FUNCTION validate_allocation_plan_window();

CREATE FUNCTION freeze_allocation_plan_lines() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS(SELECT 1 FROM repayment_allocation_plans WHERE id=NEW.plan_id AND created_xid=pg_current_xact_id()) THEN
        RAISE EXCEPTION 'A retained allocation plan cannot receive more lines' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER allocation_lines_insert_window BEFORE INSERT ON repayment_allocation_plan_lines FOR EACH ROW EXECUTE FUNCTION freeze_allocation_plan_lines();

CREATE FUNCTION reconcile_allocation_plan() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE plan repayment_allocation_plans%ROWTYPE;target UUID;allocated NUMERIC;line_count BIGINT;
BEGIN
    IF TG_TABLE_NAME='repayment_allocation_plans' THEN target=NEW.id;ELSE target=NEW.plan_id;END IF;
    SELECT * INTO plan FROM repayment_allocation_plans WHERE id=target;
    SELECT coalesce(sum(amount),0),count(*) INTO allocated,line_count FROM repayment_allocation_plan_lines WHERE plan_id=target;
    IF allocated+plan.unapplied_amount<>plan.receipt_amount OR line_count>1000 THEN
        RAISE EXCEPTION 'Allocation and unapplied amounts must reconcile exactly with the verified receipt' USING ERRCODE='23514';
    END IF;
    IF EXISTS(SELECT 1 FROM repayment_allocation_plan_lines p JOIN loan_schedules s ON s.id=p.installment_id
        JOIN repayment_draft_revisions r ON r.id=plan.revision_id
        WHERE p.plan_id=target AND (p.amount>s.total OR (s.due_date>r.payment_date AND NOT plan.advance_requested))) THEN
        RAISE EXCEPTION 'Allocation exceeds schedule or lacks explicit advance request' USING ERRCODE='23514';
    END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER allocation_plan_reconciled AFTER INSERT ON repayment_allocation_plans
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION reconcile_allocation_plan();
CREATE CONSTRAINT TRIGGER allocation_lines_reconciled AFTER INSERT ON repayment_allocation_plan_lines
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION reconcile_allocation_plan();
CREATE TRIGGER allocation_plan_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON repayment_allocation_plans
    FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER allocation_lines_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON repayment_allocation_plan_lines
    FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
