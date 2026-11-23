INSERT INTO permissions(code,description) VALUES ('REPAYMENT_REVERSE','Request and independently decide full payment reversals with organization authority');

CREATE TABLE payment_reversal_requests (
    id UUID PRIMARY KEY,submission_id UUID NOT NULL REFERENCES repayment_submissions(id),original_batch_id UUID NOT NULL,loan_id UUID NOT NULL,
    revision INTEGER NOT NULL CHECK(revision>0),bank_evidence_reference VARCHAR(200) NOT NULL CHECK(length(btrim(bank_evidence_reference))>0),
    reason VARCHAR(1000) NOT NULL CHECK(length(btrim(reason))>0),requested_by UUID NOT NULL REFERENCES users(id),requested_at TIMESTAMPTZ NOT NULL,
    FOREIGN KEY(original_batch_id,loan_id) REFERENCES financial_ledger_batches(id,loan_id),
    UNIQUE(original_batch_id,revision),UNIQUE(id,original_batch_id,loan_id)
);
CREATE INDEX ix_reversal_request_submission ON payment_reversal_requests(submission_id,revision DESC);
CREATE INDEX ix_reversal_request_actor ON payment_reversal_requests(requested_by,requested_at);
CREATE TABLE payment_reversal_decisions (
    id UUID PRIMARY KEY,request_id UUID NOT NULL UNIQUE REFERENCES payment_reversal_requests(id),
    verdict VARCHAR(20) NOT NULL CHECK(verdict IN ('APPROVED','REJECTED')),bank_reversal_confirmed BOOLEAN NOT NULL,
    reason VARCHAR(1000) NOT NULL CHECK(length(btrim(reason))>0),decided_by UUID NOT NULL REFERENCES users(id),decided_at TIMESTAMPTZ NOT NULL,
    created_xid XID8 NOT NULL DEFAULT pg_current_xact_id(),CHECK(verdict<>'APPROVED' OR bank_reversal_confirmed),UNIQUE(id,request_id)
);
CREATE INDEX ix_reversal_decision_actor ON payment_reversal_decisions(decided_by,decided_at);
CREATE TABLE payment_reversal_evidence (
    id UUID PRIMARY KEY,request_id UUID NOT NULL REFERENCES payment_reversal_requests(id),
    original_name VARCHAR(200) NOT NULL,media_type VARCHAR(30) NOT NULL CHECK(media_type IN ('application/pdf','image/png','image/jpeg')),
    byte_size BIGINT NOT NULL CHECK(byte_size>0 AND byte_size<=10485760),sha256 VARCHAR(64) NOT NULL CHECK(sha256 ~ '^[0-9a-f]{64}$'),
    uploaded_by UUID NOT NULL REFERENCES users(id),uploaded_at TIMESTAMPTZ NOT NULL,
    UNIQUE(id,sha256),UNIQUE(id,request_id,sha256)
);
CREATE INDEX ix_reversal_evidence_request ON payment_reversal_evidence(request_id,uploaded_at,id);
CREATE INDEX ix_reversal_evidence_actor ON payment_reversal_evidence(uploaded_by);
CREATE TABLE payment_reversal_evidence_scans (
    evidence_id UUID PRIMARY KEY,sha256 VARCHAR(64) NOT NULL,verdict VARCHAR(20) NOT NULL CHECK(verdict IN ('CLEAN','REJECTED')),
    scanned_at TIMESTAMPTZ NOT NULL,FOREIGN KEY(evidence_id,sha256) REFERENCES payment_reversal_evidence(id,sha256)
);
CREATE TABLE payment_reversal_decision_evidence (
    decision_id UUID NOT NULL,request_id UUID NOT NULL,evidence_id UUID NOT NULL,sha256 VARCHAR(64) NOT NULL,
    PRIMARY KEY(decision_id,evidence_id),FOREIGN KEY(decision_id,request_id) REFERENCES payment_reversal_decisions(id,request_id),
    FOREIGN KEY(evidence_id,request_id,sha256) REFERENCES payment_reversal_evidence(id,request_id,sha256)
);
CREATE INDEX ix_reversal_selected_evidence ON payment_reversal_decision_evidence(evidence_id,request_id,sha256);

ALTER TABLE financial_ledger_batches ADD CONSTRAINT batch_reversal_amount UNIQUE(id,loan_id,amount);
ALTER TABLE repayment_allocations ADD CONSTRAINT allocation_reversal_exact UNIQUE(id,loan_id,schedule_version_id,installment_id,amount);
CREATE TABLE financial_ledger_reversals (
    id UUID PRIMARY KEY,decision_id UUID NOT NULL UNIQUE,request_id UUID NOT NULL,original_batch_id UUID NOT NULL UNIQUE,loan_id UUID NOT NULL,
    amount NUMERIC(19,2) NOT NULL CHECK(amount>0),posted_by UUID NOT NULL REFERENCES users(id),posted_at TIMESTAMPTZ NOT NULL,
    created_xid XID8 NOT NULL DEFAULT pg_current_xact_id(),
    FOREIGN KEY(decision_id,request_id) REFERENCES payment_reversal_decisions(id,request_id),
    FOREIGN KEY(request_id,original_batch_id,loan_id) REFERENCES payment_reversal_requests(id,original_batch_id,loan_id),
    FOREIGN KEY(original_batch_id,loan_id,amount) REFERENCES financial_ledger_batches(id,loan_id,amount),UNIQUE(id,loan_id)
);
CREATE INDEX ix_ledger_reversal_loan ON financial_ledger_reversals(loan_id,posted_at);
CREATE INDEX ix_ledger_reversal_request ON financial_ledger_reversals(request_id,original_batch_id,loan_id);
CREATE INDEX ix_ledger_reversal_actor ON financial_ledger_reversals(posted_by);
CREATE TABLE financial_ledger_reversal_entries (
    id UUID PRIMARY KEY,reversal_id UUID NOT NULL,original_entry_id UUID NOT NULL UNIQUE REFERENCES financial_ledger_entries(id),loan_id UUID NOT NULL,
    installment_id UUID,side VARCHAR(6) NOT NULL CHECK(side IN ('DEBIT','CREDIT')),account VARCHAR(30) NOT NULL,
    amount NUMERIC(19,2) NOT NULL CHECK(amount>0),FOREIGN KEY(reversal_id,loan_id) REFERENCES financial_ledger_reversals(id,loan_id),
    FOREIGN KEY(installment_id,loan_id) REFERENCES loan_schedules(id,loan_id),
    CHECK((account='RECEIPT_CONTROL' AND side='CREDIT' AND installment_id IS NULL)
       OR (account='INSTALLMENT_APPLICATION' AND side='DEBIT' AND installment_id IS NOT NULL)
       OR (account='UNAPPLIED_CONTROL' AND side='DEBIT' AND installment_id IS NULL))
);
CREATE INDEX ix_counter_entries_reversal ON financial_ledger_reversal_entries(reversal_id,loan_id);
CREATE INDEX ix_counter_entries_installment ON financial_ledger_reversal_entries(installment_id,loan_id);
CREATE TABLE repayment_allocation_reversals (
    id UUID PRIMARY KEY,reversal_id UUID NOT NULL,original_allocation_id UUID NOT NULL UNIQUE,loan_id UUID NOT NULL,schedule_version_id UUID NOT NULL,
    installment_id UUID NOT NULL,amount NUMERIC(19,2) NOT NULL CHECK(amount>0),
    FOREIGN KEY(reversal_id,loan_id) REFERENCES financial_ledger_reversals(id,loan_id),
    FOREIGN KEY(original_allocation_id,loan_id,schedule_version_id,installment_id,amount) REFERENCES repayment_allocations(id,loan_id,schedule_version_id,installment_id,amount)
);
CREATE INDEX ix_allocation_counter_reversal ON repayment_allocation_reversals(reversal_id,loan_id);
CREATE INDEX ix_allocation_counter_installment ON repayment_allocation_reversals(installment_id);

CREATE VIEW effective_repayment_allocations AS
    SELECT a.* FROM repayment_allocations a WHERE NOT EXISTS(SELECT 1 FROM repayment_allocation_reversals r WHERE r.original_allocation_id=a.id);

CREATE FUNCTION has_payment_reversal_authority(actor UUID,at_time TIMESTAMPTZ) RETURNS BOOLEAN LANGUAGE SQL STABLE AS $$
    SELECT has_payment_approval_authority(actor,at_time) AND EXISTS(
      SELECT 1 FROM users u JOIN user_roles ur ON ur.user_id=u.id JOIN roles r ON r.id=ur.role_id AND r.enabled
      JOIN role_permissions p ON p.role_id=r.id JOIN user_organization_assignments a ON a.user_role_id=ur.id
      WHERE u.id=actor AND u.active AND NOT u.must_change_password AND p.permission_code='REPAYMENT_REVERSE'
        AND ur.revoked_at IS NULL AND ur.valid_from<=at_time AND (ur.valid_to IS NULL OR ur.valid_to>at_time)
        AND a.valid_from<=at_time AND (a.valid_to IS NULL OR a.valid_to>at_time))
$$;
CREATE FUNCTION validate_reversal_request() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE next_revision INTEGER;
BEGIN
    PERFORM 1 FROM shg_loans WHERE id=NEW.loan_id FOR UPDATE;
    PERFORM 1 FROM financial_ledger_batches WHERE id=NEW.original_batch_id FOR UPDATE;
    SELECT coalesce(max(revision),0)+1 INTO next_revision FROM payment_reversal_requests WHERE original_batch_id=NEW.original_batch_id;
    IF NEW.revision<>next_revision OR NOT has_payment_reversal_authority(NEW.requested_by,NEW.requested_at)
        OR NOT EXISTS(SELECT 1 FROM financial_ledger_batches b JOIN payment_approvals a ON a.id=b.approval_id JOIN shg_loans l ON l.id=b.loan_id
          WHERE b.id=NEW.original_batch_id AND b.loan_id=NEW.loan_id AND a.submission_id=NEW.submission_id AND a.verdict='APPROVED' AND l.status='ACTIVE')
        OR EXISTS(SELECT 1 FROM financial_ledger_reversals WHERE original_batch_id=NEW.original_batch_id)
        OR EXISTS(SELECT 1 FROM payment_reversal_requests q WHERE q.original_batch_id=NEW.original_batch_id
          AND NOT EXISTS(SELECT 1 FROM payment_reversal_decisions d WHERE d.request_id=q.id)) THEN
        RAISE EXCEPTION 'Reversal request requires an unreversed active posted source, current revision and organization authority' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER reversal_request_valid BEFORE INSERT ON payment_reversal_requests FOR EACH ROW EXECUTE FUNCTION validate_reversal_request();
CREATE FUNCTION validate_reversal_decision() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE request payment_reversal_requests%ROWTYPE;
BEGIN
    SELECT * INTO request FROM payment_reversal_requests WHERE id=NEW.request_id;
    PERFORM 1 FROM shg_loans WHERE id=request.loan_id FOR UPDATE;
    PERFORM 1 FROM financial_ledger_batches WHERE id=request.original_batch_id FOR UPDATE;
    IF NEW.created_xid<>pg_current_xact_id() OR NEW.decided_by=request.requested_by OR NOT has_payment_reversal_authority(NEW.decided_by,NEW.decided_at) THEN
        RAISE EXCEPTION 'A different organization-authorized Admin must decide a reversal' USING ERRCODE='23514';END IF;
    IF NEW.verdict='APPROVED' AND (NOT NEW.bank_reversal_confirmed
        OR NOT EXISTS(SELECT 1 FROM shg_loans WHERE id=request.loan_id AND status='ACTIVE')
        OR EXISTS(SELECT 1 FROM financial_ledger_reversals WHERE original_batch_id=request.original_batch_id)) THEN
        RAISE EXCEPTION 'Reversal approval requires bank confirmation and an unreversed active source' USING ERRCODE='23514';END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER reversal_decision_valid BEFORE INSERT ON payment_reversal_decisions FOR EACH ROW EXECUTE FUNCTION validate_reversal_decision();

CREATE FUNCTION validate_reversal_evidence_window() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE request payment_reversal_requests%ROWTYPE;
BEGIN
    SELECT * INTO request FROM payment_reversal_requests WHERE id=NEW.request_id;
    PERFORM 1 FROM shg_loans WHERE id=request.loan_id FOR UPDATE;
    IF NEW.uploaded_by<>request.requested_by OR NOT has_payment_reversal_authority(NEW.uploaded_by,NEW.uploaded_at)
        OR EXISTS(SELECT 1 FROM payment_reversal_decisions WHERE request_id=NEW.request_id)
        OR (SELECT count(*) FROM payment_reversal_evidence WHERE request_id=NEW.request_id)>=10 THEN
        RAISE EXCEPTION 'Only the pending requester can attach supporting evidence' USING ERRCODE='23514';END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER reversal_evidence_window BEFORE INSERT ON payment_reversal_evidence FOR EACH ROW EXECUTE FUNCTION validate_reversal_evidence_window();
CREATE FUNCTION validate_reversal_scan_window() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS(SELECT 1 FROM payment_reversal_evidence e JOIN payment_reversal_decisions d ON d.request_id=e.request_id WHERE e.id=NEW.evidence_id) THEN
        RAISE EXCEPTION 'Resolved reversal evidence scans are frozen' USING ERRCODE='23514';END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER reversal_scan_window BEFORE INSERT ON payment_reversal_evidence_scans FOR EACH ROW EXECUTE FUNCTION validate_reversal_scan_window();
CREATE FUNCTION validate_reversal_selected_proof() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS(SELECT 1 FROM payment_reversal_decisions d WHERE d.id=NEW.decision_id AND d.verdict='APPROVED' AND d.created_xid=pg_current_xact_id())
        OR NOT EXISTS(SELECT 1 FROM payment_reversal_evidence_scans s WHERE s.evidence_id=NEW.evidence_id AND s.sha256=NEW.sha256 AND s.verdict='CLEAN') THEN
        RAISE EXCEPTION 'Reversal posting proof must be clean and selected in its approval transaction' USING ERRCODE='23514';END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER reversal_selected_proof_valid BEFORE INSERT ON payment_reversal_decision_evidence FOR EACH ROW EXECUTE FUNCTION validate_reversal_selected_proof();

CREATE FUNCTION validate_reversal_posting_window() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.created_xid<>pg_current_xact_id() OR NOT EXISTS(SELECT 1 FROM payment_reversal_decisions d WHERE d.id=NEW.decision_id
        AND d.verdict='APPROVED' AND d.created_xid=pg_current_xact_id()) THEN
        RAISE EXCEPTION 'Compensating batch belongs to its reversal approval transaction' USING ERRCODE='23514';END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER reversal_posting_window BEFORE INSERT ON financial_ledger_reversals FOR EACH ROW EXECUTE FUNCTION validate_reversal_posting_window();
CREATE FUNCTION validate_counter_entry() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS(SELECT 1 FROM financial_ledger_reversals r JOIN financial_ledger_entries e ON e.batch_id=r.original_batch_id
        WHERE r.id=NEW.reversal_id AND r.created_xid=pg_current_xact_id() AND e.id=NEW.original_entry_id
          AND e.loan_id=NEW.loan_id AND e.amount=NEW.amount AND e.side<>NEW.side AND e.account=NEW.account
          AND e.installment_id IS NOT DISTINCT FROM NEW.installment_id) THEN
        RAISE EXCEPTION 'Counter-entry must exactly invert an original entry in the current reversal transaction' USING ERRCODE='23514';END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER counter_entry_valid BEFORE INSERT ON financial_ledger_reversal_entries FOR EACH ROW EXECUTE FUNCTION validate_counter_entry();
CREATE FUNCTION validate_allocation_counter_entry() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS(SELECT 1 FROM financial_ledger_reversals r JOIN financial_ledger_batches b ON b.id=r.original_batch_id
        JOIN repayment_allocations a ON a.approval_id=b.approval_id WHERE r.id=NEW.reversal_id AND r.created_xid=pg_current_xact_id() AND a.id=NEW.original_allocation_id) THEN
        RAISE EXCEPTION 'Allocation compensation must belong to the original approval and current reversal transaction' USING ERRCODE='23514';END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER allocation_counter_valid BEFORE INSERT ON repayment_allocation_reversals FOR EACH ROW EXECUTE FUNCTION validate_allocation_counter_entry();

CREATE FUNCTION reconcile_payment_reversal() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE counter financial_ledger_reversals%ROWTYPE;original financial_ledger_batches%ROWTYPE;proof_count BIGINT;debits NUMERIC;credits NUMERIC;
BEGIN
    SELECT * INTO counter FROM financial_ledger_reversals WHERE decision_id=NEW.id;
    IF NEW.verdict='REJECTED' THEN
        IF counter.id IS NOT NULL THEN RAISE EXCEPTION 'Rejected reversal cannot post money' USING ERRCODE='23514';END IF;RETURN NULL;
    END IF;
    SELECT count(*) INTO proof_count FROM payment_reversal_decision_evidence WHERE decision_id=NEW.id;
    IF proof_count<1 OR proof_count>10 OR counter.id IS NULL OR counter.posted_by<>NEW.decided_by OR counter.posted_at<>NEW.decided_at THEN
        RAISE EXCEPTION 'Reversal approval requires pinned proof and exact compensating batch' USING ERRCODE='23514';END IF;
    SELECT * INTO original FROM financial_ledger_batches WHERE id=counter.original_batch_id;
    IF counter.amount<>original.amount
        OR (SELECT count(*) FROM financial_ledger_reversal_entries WHERE reversal_id=counter.id)<>(SELECT count(*) FROM financial_ledger_entries WHERE batch_id=original.id)
        OR EXISTS(SELECT 1 FROM financial_ledger_entries e WHERE e.batch_id=original.id AND NOT EXISTS(
          SELECT 1 FROM financial_ledger_reversal_entries c WHERE c.reversal_id=counter.id AND c.original_entry_id=e.id))
        OR (SELECT count(*) FROM repayment_allocation_reversals WHERE reversal_id=counter.id)<>(SELECT count(*) FROM repayment_allocations WHERE approval_id=original.approval_id)
        OR EXISTS(SELECT 1 FROM repayment_allocations a WHERE a.approval_id=original.approval_id AND NOT EXISTS(
          SELECT 1 FROM repayment_allocation_reversals c WHERE c.reversal_id=counter.id AND c.original_allocation_id=a.id)) THEN
        RAISE EXCEPTION 'Reversal must compensate every original entry and allocation exactly once' USING ERRCODE='23514';END IF;
    SELECT coalesce(sum(amount) FILTER(WHERE side='DEBIT'),0),coalesce(sum(amount) FILTER(WHERE side='CREDIT'),0)
      INTO debits,credits FROM financial_ledger_reversal_entries WHERE reversal_id=counter.id;
    IF debits<>original.amount OR credits<>original.amount THEN RAISE EXCEPTION 'Compensating ledger must balance to the original receipt' USING ERRCODE='23514';END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER reversal_posting_reconciled AFTER INSERT ON payment_reversal_decisions
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION reconcile_payment_reversal();

CREATE OR REPLACE FUNCTION validate_official_allocation() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE total NUMERIC;applied NUMERIC;
BEGIN
    PERFORM 1 FROM shg_loans WHERE id=NEW.loan_id FOR UPDATE;
    SELECT s.total INTO total FROM loan_schedules s WHERE s.id=NEW.installment_id FOR UPDATE;
    IF NOT EXISTS(SELECT 1 FROM payment_approvals a WHERE a.id=NEW.approval_id AND a.verdict='APPROVED' AND a.created_xid=pg_current_xact_id()) THEN
        RAISE EXCEPTION 'Official allocations belong only to the current approval transaction' USING ERRCODE='23514';END IF;
    SELECT coalesce(sum(amount),0) INTO applied FROM effective_repayment_allocations WHERE installment_id=NEW.installment_id;
    IF applied+NEW.amount>total THEN RAISE EXCEPTION 'Official allocation exceeds remaining scheduled amount' USING ERRCODE='23514';END IF;
    RETURN NEW;
END $$;

CREATE TRIGGER reversal_request_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON payment_reversal_requests FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER reversal_decision_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON payment_reversal_decisions FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER reversal_evidence_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON payment_reversal_evidence FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER reversal_scan_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON payment_reversal_evidence_scans FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER reversal_proof_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON payment_reversal_decision_evidence FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER counter_batch_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON financial_ledger_reversals FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER counter_entry_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON financial_ledger_reversal_entries FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER allocation_counter_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON repayment_allocation_reversals FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
