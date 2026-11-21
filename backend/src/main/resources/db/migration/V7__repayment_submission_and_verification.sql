CREATE TABLE repayment_submissions (
    id UUID PRIMARY KEY,
    draft_id UUID NOT NULL,
    loan_id UUID NOT NULL,
    revision_id UUID NOT NULL,
    submitted_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    submitted_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reason VARCHAR(1000) NOT NULL CHECK (length(btrim(reason)) > 0),
    FOREIGN KEY(loan_id,draft_id) REFERENCES repayment_drafts(loan_id,id) ON DELETE RESTRICT,
    FOREIGN KEY(draft_id,revision_id) REFERENCES repayment_draft_revisions(draft_id,id) ON DELETE RESTRICT,
    UNIQUE(draft_id,revision_id), UNIQUE(draft_id,id), UNIQUE(id,draft_id,revision_id)
);
CREATE INDEX ix_repayment_submissions_loan ON repayment_submissions(loan_id,submitted_at DESC,id);
CREATE INDEX ix_repayment_submissions_author ON repayment_submissions(submitted_by,submitted_at DESC,id);
CREATE INDEX ix_repayment_submissions_revision ON repayment_submissions(draft_id,revision_id);

ALTER TABLE repayment_evidence_files ADD CONSTRAINT evidence_exact_revision_hash UNIQUE(id,draft_id,revision_id,sha256);
CREATE TABLE repayment_submission_evidence (
    submission_id UUID NOT NULL,
    draft_id UUID NOT NULL,
    revision_id UUID NOT NULL,
    evidence_id UUID NOT NULL,
    sha256 VARCHAR(64) NOT NULL,
    PRIMARY KEY(submission_id,evidence_id),
    FOREIGN KEY(submission_id,draft_id,revision_id) REFERENCES repayment_submissions(id,draft_id,revision_id) ON DELETE RESTRICT,
    FOREIGN KEY(evidence_id,draft_id,revision_id,sha256) REFERENCES repayment_evidence_files(id,draft_id,revision_id,sha256) ON DELETE RESTRICT
);
CREATE INDEX ix_repayment_submission_evidence_file ON repayment_submission_evidence(evidence_id,draft_id,revision_id,sha256);

CREATE TABLE payment_verifications (
    id UUID PRIMARY KEY,
    submission_id UUID NOT NULL UNIQUE REFERENCES repayment_submissions(id) ON DELETE RESTRICT,
    verdict VARCHAR(30) NOT NULL CHECK (verdict IN ('VERIFIED','RETURNED_FOR_CORRECTION','REJECTED')),
    reviewed_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    reviewed_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    reason VARCHAR(1000) NOT NULL CHECK (length(btrim(reason)) > 0)
);
CREATE INDEX ix_payment_verifications_reviewer ON payment_verifications(reviewed_by,reviewed_at DESC);

ALTER TABLE repayment_drafts ADD COLUMN latest_submission_id UUID;
ALTER TABLE repayment_drafts ALTER COLUMN status TYPE VARCHAR(30);
ALTER TABLE repayment_drafts ADD CONSTRAINT repayment_draft_own_submission FOREIGN KEY(id,latest_submission_id)
    REFERENCES repayment_submissions(draft_id,id) DEFERRABLE INITIALLY DEFERRED;
ALTER TABLE repayment_drafts DROP CONSTRAINT repayment_drafts_status_check;
ALTER TABLE repayment_drafts DROP CONSTRAINT repayment_drafts_check;
ALTER TABLE repayment_drafts ADD CONSTRAINT repayment_draft_workflow_status CHECK
    (status IN ('DRAFT','CANCELLED','SUBMITTED','VERIFIED','RETURNED_FOR_CORRECTION','REJECTED'));
ALTER TABLE repayment_drafts ADD CONSTRAINT repayment_draft_cancellation_state CHECK
    ((status='CANCELLED' AND cancellation_id IS NOT NULL) OR (status<>'CANCELLED' AND cancellation_id IS NULL));
ALTER TABLE repayment_drafts ADD CONSTRAINT repayment_draft_submission_state CHECK
    (status IN ('DRAFT','CANCELLED') OR latest_submission_id IS NOT NULL);

CREATE OR REPLACE FUNCTION protect_repayment_draft_identity() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.id IS DISTINCT FROM OLD.id OR NEW.loan_id IS DISTINCT FROM OLD.loan_id
       OR NEW.created_by IS DISTINCT FROM OLD.created_by OR NEW.created_at IS DISTINCT FROM OLD.created_at
       OR OLD.status IN ('CANCELLED','VERIFIED','REJECTED') OR NEW.version <> OLD.version+1 THEN
        RAISE EXCEPTION 'Repayment identity, terminal history or version cannot change' USING ERRCODE='23514';
    END IF;
    IF NOT ((OLD.status='DRAFT' AND NEW.status IN ('DRAFT','SUBMITTED','CANCELLED'))
        OR (OLD.status='SUBMITTED' AND NEW.status IN ('VERIFIED','RETURNED_FOR_CORRECTION','REJECTED'))
        OR (OLD.status='RETURNED_FOR_CORRECTION' AND NEW.status IN ('DRAFT','CANCELLED'))) THEN
        RAISE EXCEPTION 'Invalid repayment review transition' USING ERRCODE='23514';
    END IF;
    IF OLD.status='SUBMITTED' AND (NEW.current_revision_id IS DISTINCT FROM OLD.current_revision_id
        OR NEW.latest_submission_id IS DISTINCT FROM OLD.latest_submission_id) THEN
        RAISE EXCEPTION 'Submitted facts and request identity are frozen' USING ERRCODE='23514';
    END IF;
    IF OLD.status='RETURNED_FOR_CORRECTION' AND NEW.status='DRAFT' AND NEW.current_revision_id=OLD.current_revision_id THEN
        RAISE EXCEPTION 'A returned repayment requires a new revision' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END $$;

CREATE FUNCTION validate_repayment_submission() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS(SELECT 1 FROM repayment_drafts d WHERE d.id=NEW.draft_id AND d.created_by=NEW.submitted_by) THEN
        RAISE EXCEPTION 'Only the intake author can submit its facts' USING ERRCODE='23514';
    END IF;
    IF NOT EXISTS(SELECT 1 FROM repayment_submission_evidence p WHERE p.submission_id=NEW.id) THEN
        RAISE EXCEPTION 'Payment proof is mandatory' USING ERRCODE='23514';
    END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER repayment_submission_proof_required AFTER INSERT ON repayment_submissions
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION validate_repayment_submission();

CREATE FUNCTION validate_submission_evidence_scan() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS(SELECT 1 FROM repayment_drafts d WHERE d.id=NEW.draft_id AND d.status='DRAFT'
        AND d.current_revision_id=NEW.revision_id AND d.latest_submission_id IS DISTINCT FROM NEW.submission_id) THEN
        RAISE EXCEPTION 'A submitted proof selection cannot be extended' USING ERRCODE='23514';
    END IF;
    IF NOT EXISTS(SELECT 1 FROM repayment_evidence_scan_results s WHERE s.evidence_id=NEW.evidence_id
        AND s.sha256=NEW.sha256 AND s.verdict='CLEAN') THEN
        RAISE EXCEPTION 'Submitted proof must have matching security clearance' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER repayment_submitted_evidence_clean BEFORE INSERT ON repayment_submission_evidence
    FOR EACH ROW EXECUTE FUNCTION validate_submission_evidence_scan();

CREATE FUNCTION prevent_payment_self_review() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS(SELECT 1 FROM repayment_submissions s WHERE s.id=NEW.submission_id AND s.submitted_by=NEW.reviewed_by) THEN
        RAISE EXCEPTION 'Submitters cannot review their own payment' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER payment_independent_verifier BEFORE INSERT ON payment_verifications
    FOR EACH ROW EXECUTE FUNCTION prevent_payment_self_review();

CREATE FUNCTION require_repayment_workflow_consistency() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE actual repayment_drafts%ROWTYPE; submitted repayment_submissions%ROWTYPE; decision VARCHAR(30); target UUID;
BEGIN
    IF TG_TABLE_NAME='repayment_drafts' THEN target=NEW.id;
    ELSIF TG_TABLE_NAME='repayment_submissions' THEN target=NEW.draft_id;
    ELSE SELECT draft_id INTO target FROM repayment_submissions WHERE id=NEW.submission_id; END IF;
    SELECT * INTO actual FROM repayment_drafts WHERE id=target;
    IF TG_TABLE_NAME='repayment_submissions' THEN
        IF actual.latest_submission_id IS DISTINCT FROM NEW.id THEN
            RAISE EXCEPTION 'A new submission must become the current request' USING ERRCODE='23514';
        END IF;
    ELSIF TG_TABLE_NAME='payment_verifications' THEN
        IF actual.latest_submission_id IS DISTINCT FROM NEW.submission_id THEN
            RAISE EXCEPTION 'Only the current request can be reviewed' USING ERRCODE='23514';
        END IF;
    END IF;
    IF actual.latest_submission_id IS NULL THEN RETURN NULL; END IF;
    SELECT * INTO submitted FROM repayment_submissions WHERE id=actual.latest_submission_id;
    SELECT verdict INTO decision FROM payment_verifications WHERE submission_id=submitted.id;
    IF actual.status IN ('SUBMITTED','VERIFIED','RETURNED_FOR_CORRECTION','REJECTED') THEN
        IF actual.current_revision_id IS DISTINCT FROM submitted.revision_id
            OR actual.status IS DISTINCT FROM coalesce(decision,'SUBMITTED') THEN
            RAISE EXCEPTION 'Repayment state must match its retained request and decision' USING ERRCODE='23514';
        END IF;
    ELSIF actual.status='DRAFT' AND (decision IS DISTINCT FROM 'RETURNED_FOR_CORRECTION'
        OR actual.current_revision_id=submitted.revision_id) THEN
        RAISE EXCEPTION 'Resubmission requires a returned request and a corrected revision' USING ERRCODE='23514';
    END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER repayment_workflow_consistent AFTER INSERT OR UPDATE ON repayment_drafts
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION require_repayment_workflow_consistency();
CREATE CONSTRAINT TRIGGER repayment_request_state_consistent AFTER INSERT ON repayment_submissions
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION require_repayment_workflow_consistency();
CREATE CONSTRAINT TRIGGER repayment_decision_state_consistent AFTER INSERT ON payment_verifications
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION require_repayment_workflow_consistency();

CREATE TRIGGER repayment_submission_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON repayment_submissions
    FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER repayment_submission_proof_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON repayment_submission_evidence
    FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER payment_verification_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON payment_verifications
    FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
