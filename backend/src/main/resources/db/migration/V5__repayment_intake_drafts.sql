INSERT INTO permissions(code, description) VALUES
 ('REPAYMENT_VIEW', 'View repayment intake drafts and retained revisions in assigned groups');

CREATE TABLE repayment_drafts (
    id UUID PRIMARY KEY,
    loan_id UUID NOT NULL REFERENCES shg_loans(id) ON DELETE RESTRICT,
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'CANCELLED')),
    current_revision_id UUID,
    cancellation_id UUID,
    version BIGINT NOT NULL DEFAULT 0 CHECK (version >= 0),
    created_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(loan_id, id),
    CHECK ((status = 'DRAFT' AND cancellation_id IS NULL) OR (status = 'CANCELLED' AND cancellation_id IS NOT NULL))
);
CREATE INDEX ix_repayment_drafts_loan_status ON repayment_drafts(loan_id, status, created_at DESC, id);
CREATE INDEX ix_repayment_drafts_author ON repayment_drafts(created_by, created_at DESC, id);

CREATE TABLE repayment_draft_revisions (
    id UUID PRIMARY KEY,
    draft_id UUID NOT NULL,
    loan_id UUID NOT NULL,
    revision INTEGER NOT NULL CHECK (revision > 0),
    payment_date DATE NOT NULL,
    amount NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    currency VARCHAR(3) NOT NULL CHECK (currency = 'INR'),
    payment_mode VARCHAR(60) NOT NULL CHECK (length(btrim(payment_mode)) > 0),
    bank_reference VARCHAR(200), receipt_number VARCHAR(200), remarks VARCHAR(1000),
    captured_terms_version_id UUID NOT NULL,
    captured_schedule_version_id UUID,
    reason VARCHAR(1000) NOT NULL CHECK (length(btrim(reason)) > 0),
    created_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY(loan_id, draft_id) REFERENCES repayment_drafts(loan_id, id) ON DELETE RESTRICT,
    FOREIGN KEY(loan_id, captured_terms_version_id) REFERENCES loan_term_versions(loan_id, id) ON DELETE RESTRICT,
    FOREIGN KEY(loan_id, captured_schedule_version_id) REFERENCES loan_schedule_versions(loan_id, id) ON DELETE RESTRICT,
    UNIQUE(draft_id, revision), UNIQUE(draft_id, id)
);
CREATE INDEX ix_repayment_draft_revisions_loan ON repayment_draft_revisions(loan_id);
CREATE INDEX ix_repayment_draft_revisions_terms ON repayment_draft_revisions(loan_id, captured_terms_version_id);
CREATE INDEX ix_repayment_draft_revisions_schedule ON repayment_draft_revisions(loan_id, captured_schedule_version_id);
CREATE INDEX ix_repayment_draft_revisions_author ON repayment_draft_revisions(created_by);
CREATE INDEX ix_repayment_draft_revisions_bank_reference ON repayment_draft_revisions(bank_reference) WHERE bank_reference IS NOT NULL;

CREATE TABLE repayment_draft_cancellations (
    id UUID PRIMARY KEY,
    draft_id UUID NOT NULL UNIQUE REFERENCES repayment_drafts(id) ON DELETE RESTRICT,
    reason VARCHAR(1000) NOT NULL CHECK (length(btrim(reason)) > 0),
    created_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(draft_id, id)
);
CREATE INDEX ix_repayment_draft_cancellations_author ON repayment_draft_cancellations(created_by);
ALTER TABLE repayment_drafts ADD CONSTRAINT repayment_draft_own_revision FOREIGN KEY(id, current_revision_id)
    REFERENCES repayment_draft_revisions(draft_id, id) DEFERRABLE INITIALLY DEFERRED;
ALTER TABLE repayment_drafts ADD CONSTRAINT repayment_draft_own_cancellation FOREIGN KEY(id, cancellation_id)
    REFERENCES repayment_draft_cancellations(draft_id, id) DEFERRABLE INITIALLY DEFERRED;

CREATE FUNCTION require_repayment_draft_revision() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS(SELECT 1 FROM repayment_drafts WHERE id = NEW.id AND current_revision_id IS NULL) THEN
        RAISE EXCEPTION 'Repayment intake must retain its initial revision' USING ERRCODE = '23514';
    END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER repayment_draft_revision_required AFTER INSERT OR UPDATE ON repayment_drafts
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION require_repayment_draft_revision();

CREATE FUNCTION protect_repayment_draft_identity() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.status = 'CANCELLED' OR NEW.id IS DISTINCT FROM OLD.id OR NEW.loan_id IS DISTINCT FROM OLD.loan_id
       OR NEW.created_by IS DISTINCT FROM OLD.created_by OR NEW.created_at IS DISTINCT FROM OLD.created_at THEN
        RAISE EXCEPTION 'Repayment intake identity and cancelled records cannot change' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER repayment_draft_identity BEFORE UPDATE ON repayment_drafts
    FOR EACH ROW EXECUTE FUNCTION protect_repayment_draft_identity();
CREATE TRIGGER repayment_draft_retained BEFORE DELETE OR TRUNCATE ON repayment_drafts
    FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER repayment_draft_revisions_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON repayment_draft_revisions
    FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER repayment_draft_cancellations_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON repayment_draft_cancellations
    FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
