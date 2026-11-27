INSERT INTO permissions(code,description) VALUES
 ('LOAN_CLOSURE_VIEW','View scoped loan closure requests and bank evidence'),
 ('LOAN_CLOSURE_VERIFY','Independently verify bank-supported loan closure');

CREATE FUNCTION loan_closure_blockers(target UUID) RETURNS TEXT[] LANGUAGE SQL STABLE AS $$
 SELECT array_remove(ARRAY[
  CASE WHEN NOT EXISTS(SELECT 1 FROM loan_approvals WHERE loan_id=target) THEN 'APPROVED_LOAN_REQUIRED' END,
  CASE WHEN NOT EXISTS(SELECT 1 FROM shg_loans WHERE id=target AND status IN ('ACTIVE','SETTLED')) THEN 'LOAN_NOT_ACTIVE_OR_SETTLED' END,
  CASE WHEN EXISTS(SELECT 1 FROM reporting_installment_balances WHERE loan_id=target AND unpaid_amount<>0) THEN 'SCHEDULE_UNPAID' END,
  CASE WHEN EXISTS(SELECT 1 FROM financial_ledger_entries e WHERE e.loan_id=target AND e.account='UNAPPLIED_CONTROL'
       AND NOT EXISTS(SELECT 1 FROM financial_ledger_reversals r WHERE r.original_batch_id=e.batch_id)) THEN 'UNAPPLIED_RECEIPTS' END,
  CASE WHEN EXISTS(SELECT 1 FROM repayment_drafts d LEFT JOIN repayment_submissions s ON s.id=d.latest_submission_id
       LEFT JOIN payment_verifications v ON v.submission_id=s.id LEFT JOIN payment_approvals a ON a.submission_id=s.id
       WHERE d.loan_id=target AND d.status<>'CANCELLED' AND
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

CREATE FUNCTION loan_closure_fingerprint(target UUID) RETURNS TEXT LANGUAGE SQL STABLE AS $$
 SELECT encode(sha256(convert_to(jsonb_build_object(
  'loan',(SELECT jsonb_build_array(id,status,version,branch_id) FROM shg_loans WHERE id=target),
  'approval',(SELECT id FROM loan_approvals WHERE loan_id=target),
  'batches',(SELECT coalesce(jsonb_agg(id ORDER BY id),'[]'::jsonb) FROM financial_ledger_batches WHERE loan_id=target),
  'reversals',(SELECT coalesce(jsonb_agg(id ORDER BY id),'[]'::jsonb) FROM financial_ledger_reversals WHERE loan_id=target),
  'imports',(SELECT coalesce(jsonb_agg(id ORDER BY id),'[]'::jsonb) FROM bank_statement_imports WHERE loan_id=target),
  'matches',(SELECT coalesce(jsonb_agg(id ORDER BY id),'[]'::jsonb) FROM active_bank_reconciliation_matches WHERE loan_id=target),
  'drafts',(SELECT coalesce(jsonb_agg(jsonb_build_array(id,current_revision_id,latest_submission_id,status) ORDER BY id),'[]'::jsonb) FROM repayment_drafts WHERE loan_id=target),
  'reversal_requests',(SELECT coalesce(jsonb_agg(r.id ORDER BY r.id),'[]'::jsonb) FROM payment_reversal_requests r WHERE r.loan_id=target)
 )::text,'UTF8')),'hex')
$$;

CREATE FUNCTION loan_closure_latest_activity(target UUID) RETURNS DATE LANGUAGE SQL STABLE AS $$
 SELECT max(activity_date) FROM (
  SELECT greatest(booking_date,value_date) AS activity_date FROM bank_statement_transactions WHERE loan_id=target
  UNION ALL SELECT r.payment_date FROM financial_ledger_batches b JOIN payment_approvals a ON a.id=b.approval_id
    JOIN repayment_draft_revisions r ON r.id=a.revision_id WHERE b.loan_id=target
 ) dates
$$;

CREATE FUNCTION has_loan_closure_access(actor UUID,target UUID,operation TEXT,at_time TIMESTAMPTZ,organization_only BOOLEAN DEFAULT FALSE) RETURNS BOOLEAN LANGUAGE SQL STABLE AS $$
 WITH RECURSIVE paths AS (
  SELECT id AS ancestor,id AS descendant,ARRAY[id] AS visited FROM geographical_units
  UNION ALL SELECT p.ancestor,c.id,p.visited||c.id FROM paths p JOIN geographical_units c ON c.parent_id=p.descendant WHERE NOT c.id=ANY(p.visited)
 ) SELECT EXISTS(SELECT 1 FROM users WHERE id=actor AND active AND NOT must_change_password)
 AND NOT EXISTS(SELECT 1 FROM unnest(ARRAY['LOAN_VIEW','REPAYMENT_VIEW','RECONCILIATION_VIEW','LOAN_CLOSURE_VIEW',operation]) needed(code)
   WHERE NOT EXISTS(SELECT 1 FROM shg_loans l JOIN shg_groups g ON g.id=l.group_id
    JOIN user_roles ur ON ur.user_id=actor JOIN roles r ON r.id=ur.role_id AND r.enabled JOIN role_permissions rp ON rp.role_id=r.id AND rp.permission_code=needed.code
    WHERE l.id=target AND ur.revoked_at IS NULL AND ur.valid_from<=at_time AND (ur.valid_to IS NULL OR ur.valid_to>at_time)
    AND (EXISTS(SELECT 1 FROM user_organization_assignments s WHERE s.user_role_id=ur.id AND s.valid_from<=at_time AND (s.valid_to IS NULL OR s.valid_to>at_time))
      OR ((NOT organization_only OR needed.code<>operation) AND (
       EXISTS(SELECT 1 FROM user_group_assignments s WHERE s.user_role_id=ur.id AND s.group_id=g.id AND s.valid_from<=at_time AND (s.valid_to IS NULL OR s.valid_to>at_time))
       OR EXISTS(SELECT 1 FROM user_geography_assignments s WHERE s.user_role_id=ur.id AND s.valid_from<=at_time AND (s.valid_to IS NULL OR s.valid_to>at_time)
        AND (s.geographical_unit_id=g.village_id OR (s.include_descendants AND EXISTS(SELECT 1 FROM paths p WHERE p.ancestor=s.geographical_unit_id AND p.descendant=g.village_id)))))))))
$$;

CREATE TABLE loan_closure_requests (
 id UUID PRIMARY KEY,loan_id UUID NOT NULL REFERENCES shg_loans(id),revision INTEGER NOT NULL CHECK(revision>0),loan_version BIGINT NOT NULL CHECK(loan_version>=0),
 financial_hash VARCHAR(64) NOT NULL CHECK(financial_hash ~ '^[0-9a-f]{64}$'),bank_closure_reference VARCHAR(200) NOT NULL CHECK(length(btrim(bank_closure_reference))>0),
 business_date DATE NOT NULL,bank_closure_date DATE NOT NULL CHECK(bank_closure_date BETWEEN '0001-01-01' AND '9999-12-31'),bank_outstanding_amount NUMERIC(19,2) NOT NULL CHECK(bank_outstanding_amount=0),
 requested_by UUID NOT NULL REFERENCES users(id),requested_at TIMESTAMPTZ NOT NULL,reason VARCHAR(1000) NOT NULL CHECK(length(btrim(reason))>0),
 UNIQUE(loan_id,revision),UNIQUE(id,loan_id),CHECK(bank_closure_date<=business_date)
);
CREATE TABLE loan_closure_verifications (
 id UUID PRIMARY KEY,request_id UUID NOT NULL UNIQUE REFERENCES loan_closure_requests(id),verdict VARCHAR(20) NOT NULL CHECK(verdict IN ('VERIFIED','REJECTED')),
 bank_zero_confirmed BOOLEAN NOT NULL,charges_settled BOOLEAN NOT NULL,bank_reconciled BOOLEAN NOT NULL,
 reviewed_by UUID NOT NULL REFERENCES users(id),reviewed_at TIMESTAMPTZ NOT NULL,reason VARCHAR(1000) NOT NULL CHECK(length(btrim(reason))>0),
 created_xid XID8 NOT NULL DEFAULT pg_current_xact_id(),UNIQUE(id,request_id),
 CHECK(verdict<>'VERIFIED' OR (bank_zero_confirmed AND charges_settled AND bank_reconciled))
);
CREATE TABLE loan_closure_decisions (
 id UUID PRIMARY KEY,request_id UUID NOT NULL UNIQUE,loan_id UUID NOT NULL,verification_id UUID NOT NULL,
 verdict VARCHAR(20) NOT NULL CHECK(verdict IN ('APPROVED','REJECTED')),
 bank_zero_confirmed BOOLEAN NOT NULL,charges_settled BOOLEAN NOT NULL,bank_reconciled BOOLEAN NOT NULL,
 decided_by UUID NOT NULL REFERENCES users(id),decided_at TIMESTAMPTZ NOT NULL,reason VARCHAR(1000) NOT NULL CHECK(length(btrim(reason))>0),
 FOREIGN KEY(request_id,loan_id) REFERENCES loan_closure_requests(id,loan_id),FOREIGN KEY(verification_id,request_id) REFERENCES loan_closure_verifications(id,request_id),
 CHECK(verdict<>'APPROVED' OR (bank_zero_confirmed AND charges_settled AND bank_reconciled))
);
CREATE UNIQUE INDEX loan_closed_once ON loan_closure_decisions(loan_id) WHERE verdict='APPROVED';
CREATE INDEX loan_closure_history ON loan_closure_requests(loan_id,revision DESC);
CREATE TABLE loan_closure_evidence (
 id UUID PRIMARY KEY,request_id UUID NOT NULL REFERENCES loan_closure_requests(id),original_name VARCHAR(200) NOT NULL,
 media_type VARCHAR(30) NOT NULL CHECK(media_type IN ('application/pdf','image/png','image/jpeg')),byte_size BIGINT NOT NULL CHECK(byte_size>0 AND byte_size<=10485760),
 sha256 VARCHAR(64) NOT NULL CHECK(sha256 ~ '^[0-9a-f]{64}$'),uploaded_by UUID NOT NULL REFERENCES users(id),uploaded_at TIMESTAMPTZ NOT NULL,
 UNIQUE(id,sha256),UNIQUE(id,request_id,sha256)
);
CREATE INDEX closure_evidence_request ON loan_closure_evidence(request_id,uploaded_at,id);
CREATE TABLE loan_closure_evidence_scans (
 evidence_id UUID PRIMARY KEY,sha256 VARCHAR(64) NOT NULL,verdict VARCHAR(20) NOT NULL CHECK(verdict IN ('CLEAN','REJECTED')),scanned_at TIMESTAMPTZ NOT NULL,
 FOREIGN KEY(evidence_id,sha256) REFERENCES loan_closure_evidence(id,sha256)
);
CREATE TABLE loan_closure_verification_evidence (
 verification_id UUID NOT NULL,request_id UUID NOT NULL,evidence_id UUID NOT NULL,sha256 VARCHAR(64) NOT NULL,
 PRIMARY KEY(verification_id,evidence_id),FOREIGN KEY(verification_id,request_id) REFERENCES loan_closure_verifications(id,request_id),
 FOREIGN KEY(evidence_id,request_id,sha256) REFERENCES loan_closure_evidence(id,request_id,sha256)
);

CREATE FUNCTION validate_loan_closure_request() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE current_revision INTEGER; actual_version BIGINT;
BEGIN
 SELECT version INTO actual_version FROM shg_loans WHERE id=NEW.loan_id FOR UPDATE;
 SELECT coalesce(max(revision),0) INTO current_revision FROM loan_closure_requests WHERE loan_id=NEW.loan_id;
 IF NEW.revision<>current_revision+1 OR NEW.loan_version<>actual_version OR cardinality(loan_closure_blockers(NEW.loan_id))<>0 OR NEW.financial_hash<>loan_closure_fingerprint(NEW.loan_id)
  OR NEW.bank_closure_date<loan_closure_latest_activity(NEW.loan_id)
  OR NOT has_loan_closure_access(NEW.requested_by,NEW.loan_id,'LOAN_CLOSURE_REQUEST',NEW.requested_at) THEN
  RAISE EXCEPTION 'Closure request prerequisites changed' USING ERRCODE='23514'; END IF;
 IF EXISTS(SELECT 1 FROM loan_closure_requests q LEFT JOIN loan_closure_verifications v ON v.request_id=q.id LEFT JOIN loan_closure_decisions d ON d.request_id=q.id
   WHERE q.loan_id=NEW.loan_id AND coalesce(d.verdict,v.verdict,'REQUESTED') NOT IN ('REJECTED')) THEN
  RAISE EXCEPTION 'An unresolved or approved closure request exists' USING ERRCODE='23514'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER closure_request_valid BEFORE INSERT ON loan_closure_requests FOR EACH ROW EXECUTE FUNCTION validate_loan_closure_request();

CREATE FUNCTION validate_loan_closure_verification() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE q loan_closure_requests%ROWTYPE;
BEGIN
 SELECT * INTO q FROM loan_closure_requests WHERE id=NEW.request_id;
 PERFORM 1 FROM shg_loans WHERE id=q.loan_id FOR UPDATE;
 IF NEW.reviewed_by=q.requested_by OR NOT has_loan_closure_access(NEW.reviewed_by,q.loan_id,'LOAN_CLOSURE_VERIFY',NEW.reviewed_at) THEN
  RAISE EXCEPTION 'Independent closure verifier required' USING ERRCODE='23514'; END IF;
 IF NEW.verdict='VERIFIED' AND (cardinality(loan_closure_blockers(q.loan_id))<>0 OR q.financial_hash<>loan_closure_fingerprint(q.loan_id)) THEN
  RAISE EXCEPTION 'Closure financial source changed' USING ERRCODE='23514'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER closure_verification_valid BEFORE INSERT ON loan_closure_verifications FOR EACH ROW EXECUTE FUNCTION validate_loan_closure_verification();

CREATE FUNCTION validate_closure_evidence_write() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE q loan_closure_requests%ROWTYPE;
BEGIN
 SELECT * INTO q FROM loan_closure_requests WHERE id=NEW.request_id;
 PERFORM 1 FROM shg_loans WHERE id=q.loan_id FOR UPDATE;
 IF NEW.uploaded_by<>q.requested_by OR NOT has_loan_closure_access(NEW.uploaded_by,q.loan_id,'LOAN_CLOSURE_REQUEST',NEW.uploaded_at)
  OR EXISTS(SELECT 1 FROM loan_closure_verifications WHERE request_id=q.id) OR (SELECT count(*) FROM loan_closure_evidence WHERE request_id=q.id)>=10 THEN
  RAISE EXCEPTION 'Closure evidence is owned and sealed at verification' USING ERRCODE='23514'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER closure_evidence_valid BEFORE INSERT ON loan_closure_evidence FOR EACH ROW EXECUTE FUNCTION validate_closure_evidence_write();
CREATE FUNCTION validate_closure_evidence_scan() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE q loan_closure_requests%ROWTYPE; uploader UUID;
BEGIN
 SELECT r.* INTO q FROM loan_closure_requests r JOIN loan_closure_evidence e ON e.request_id=r.id WHERE e.id=NEW.evidence_id;
 SELECT uploaded_by INTO uploader FROM loan_closure_evidence WHERE id=NEW.evidence_id;
 PERFORM 1 FROM shg_loans WHERE id=q.loan_id FOR UPDATE;
 IF EXISTS(SELECT 1 FROM loan_closure_verifications WHERE request_id=q.id) OR NOT has_loan_closure_access(uploader,q.loan_id,'LOAN_CLOSURE_REQUEST',NEW.scanned_at) THEN
  RAISE EXCEPTION 'Closure scan requires an open owned request' USING ERRCODE='23514'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER closure_scan_valid BEFORE INSERT ON loan_closure_evidence_scans FOR EACH ROW EXECUTE FUNCTION validate_closure_evidence_scan();
CREATE FUNCTION validate_closure_evidence_pin() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
 IF NOT EXISTS(SELECT 1 FROM loan_closure_verifications v JOIN loan_closure_evidence_scans s ON s.evidence_id=NEW.evidence_id AND s.sha256=NEW.sha256 AND s.verdict='CLEAN'
    WHERE v.id=NEW.verification_id AND v.verdict='VERIFIED' AND v.created_xid=pg_current_xact_id()) THEN
   RAISE EXCEPTION 'Closure proof must be clean and selected in verification transaction' USING ERRCODE='23514'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER closure_pin_valid BEFORE INSERT ON loan_closure_verification_evidence FOR EACH ROW EXECUTE FUNCTION validate_closure_evidence_pin();
CREATE FUNCTION require_closure_verification_proof() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE proof_count INTEGER;
BEGIN
 SELECT count(*) INTO proof_count FROM loan_closure_verification_evidence WHERE verification_id=NEW.id;
 IF (NEW.verdict='VERIFIED' AND proof_count NOT BETWEEN 1 AND 10) OR (NEW.verdict='REJECTED' AND proof_count<>0) THEN
  RAISE EXCEPTION 'Closure verification proof is incomplete' USING ERRCODE='23514'; END IF;
 RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER closure_verification_complete AFTER INSERT ON loan_closure_verifications DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION require_closure_verification_proof();

CREATE FUNCTION validate_loan_closure_decision() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE q loan_closure_requests%ROWTYPE; v loan_closure_verifications%ROWTYPE;
BEGIN
 SELECT * INTO q FROM loan_closure_requests WHERE id=NEW.request_id;
 SELECT * INTO v FROM loan_closure_verifications WHERE id=NEW.verification_id;
 PERFORM 1 FROM shg_loans WHERE id=q.loan_id FOR UPDATE;
 IF v.verdict<>'VERIFIED' OR NEW.decided_by IN(q.requested_by,v.reviewed_by) OR NOT has_loan_closure_access(NEW.decided_by,q.loan_id,'LOAN_CLOSURE_APPROVE',NEW.decided_at,TRUE) THEN
  RAISE EXCEPTION 'Independent organization closure approver required' USING ERRCODE='23514'; END IF;
 IF NEW.verdict='APPROVED' AND (cardinality(loan_closure_blockers(q.loan_id))<>0 OR q.financial_hash<>loan_closure_fingerprint(q.loan_id)) THEN
  RAISE EXCEPTION 'Closure financial source changed' USING ERRCODE='23514'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER closure_decision_valid BEFORE INSERT ON loan_closure_decisions FOR EACH ROW EXECUTE FUNCTION validate_loan_closure_decision();
CREATE FUNCTION guard_loan_closure_transition() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
 IF OLD.status='CLOSED' AND NEW IS DISTINCT FROM OLD THEN RAISE EXCEPTION 'Closed loan cannot be reopened or edited' USING ERRCODE='23514'; END IF;
 IF NEW.status='CLOSED' AND OLD.status<>'CLOSED' AND NOT EXISTS(
  SELECT 1 FROM loan_closure_decisions d JOIN loan_closure_requests q ON q.id=d.request_id WHERE d.loan_id=NEW.id AND d.verdict='APPROVED'
   AND q.loan_version=OLD.version AND NEW.version=OLD.version+1) THEN
  RAISE EXCEPTION 'An evidence-backed approved closure is required' USING ERRCODE='23514'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER loan_closure_transition_guard BEFORE UPDATE ON shg_loans FOR EACH ROW EXECUTE FUNCTION guard_loan_closure_transition();
CREATE FUNCTION require_approved_loan_closed() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
 IF NEW.verdict='APPROVED' AND NOT EXISTS(SELECT 1 FROM shg_loans l JOIN loan_closure_requests q ON q.id=NEW.request_id
    WHERE l.id=NEW.loan_id AND l.status='CLOSED' AND l.version=q.loan_version+1) THEN
  RAISE EXCEPTION 'Approved closure must atomically close the loan' USING ERRCODE='23514'; END IF;
 RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER closure_decision_complete AFTER INSERT ON loan_closure_decisions DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION require_approved_loan_closed();

CREATE FUNCTION reject_closed_loan_reconciliation() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE target UUID;
BEGIN
 IF TG_TABLE_NAME='bank_reconciliation_unlinks' THEN SELECT loan_id INTO target FROM bank_reconciliation_matches WHERE id=NEW.match_id;
 ELSE target=NEW.loan_id; END IF;
 PERFORM 1 FROM shg_loans WHERE id=target FOR UPDATE;
 IF EXISTS(SELECT 1 FROM shg_loans WHERE id=target AND status='CLOSED') THEN RAISE EXCEPTION 'Closed loan reconciliation is sealed' USING ERRCODE='23514'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER closed_bank_import BEFORE INSERT ON bank_statement_imports FOR EACH ROW EXECUTE FUNCTION reject_closed_loan_reconciliation();
CREATE TRIGGER closed_bank_transaction BEFORE INSERT ON bank_statement_transactions FOR EACH ROW EXECUTE FUNCTION reject_closed_loan_reconciliation();
CREATE TRIGGER closed_bank_match BEFORE INSERT ON bank_reconciliation_matches FOR EACH ROW EXECUTE FUNCTION reject_closed_loan_reconciliation();
CREATE TRIGGER closed_bank_unlink BEFORE INSERT ON bank_reconciliation_unlinks FOR EACH ROW EXECUTE FUNCTION reject_closed_loan_reconciliation();
CREATE TRIGGER closed_repayment_intake BEFORE INSERT ON repayment_drafts FOR EACH ROW EXECUTE FUNCTION reject_closed_loan_reconciliation();
CREATE TRIGGER closed_repayment_revision BEFORE INSERT ON repayment_draft_revisions FOR EACH ROW EXECUTE FUNCTION reject_closed_loan_reconciliation();
CREATE TRIGGER closed_repayment_submission BEFORE INSERT ON repayment_submissions FOR EACH ROW EXECUTE FUNCTION reject_closed_loan_reconciliation();

CREATE TRIGGER closure_request_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON loan_closure_requests FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER closure_verification_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON loan_closure_verifications FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER closure_decision_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON loan_closure_decisions FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER closure_evidence_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON loan_closure_evidence FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER closure_scan_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON loan_closure_evidence_scans FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER closure_pin_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON loan_closure_verification_evidence FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
