INSERT INTO permissions(code, description) VALUES
 ('BANK_MANAGE', 'Manage bank and branch reference data'),
 ('LOAN_SCHEDULE_MANAGE', 'Capture bank-issued repayment schedules'),
 ('LOAN_ACCOUNT_VIEW', 'View full permitted bank-loan account references');

CREATE TABLE banks (
    id UUID PRIMARY KEY, code VARCHAR(60) NOT NULL UNIQUE, name VARCHAR(200) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE, version BIGINT NOT NULL DEFAULT 0,
    created_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX ix_banks_name ON banks(name, id);
CREATE INDEX ix_banks_created_by ON banks(created_by);
CREATE TABLE bank_branches (
    id UUID PRIMARY KEY, bank_id UUID NOT NULL REFERENCES banks(id) ON DELETE RESTRICT,
    code VARCHAR(60) NOT NULL, name VARCHAR(200) NOT NULL,
    routing_reference VARCHAR(60), address VARCHAR(1000), active BOOLEAN NOT NULL DEFAULT TRUE,
    version BIGINT NOT NULL DEFAULT 0, created_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP, UNIQUE(bank_id, code)
);
CREATE INDEX ix_bank_branches_bank_active ON bank_branches(bank_id, active);
CREATE INDEX ix_bank_branches_created_by ON bank_branches(created_by);

CREATE TABLE shg_loans (
    id UUID PRIMARY KEY, group_id UUID NOT NULL REFERENCES shg_groups(id) ON DELETE RESTRICT,
    branch_id UUID NOT NULL REFERENCES bank_branches(id) ON DELETE RESTRICT,
    registration_reference VARCHAR(80) NOT NULL, currency VARCHAR(3) NOT NULL CHECK (currency = 'INR'),
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','ACTIVE','SETTLED','CLOSED')),
    latest_terms_id UUID, latest_schedule_id UUID, version BIGINT NOT NULL DEFAULT 0,
    created_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    UNIQUE(group_id, registration_reference), UNIQUE(id, group_id)
);
CREATE INDEX ix_shg_loans_group_status ON shg_loans(group_id, status);
CREATE INDEX ix_shg_loans_branch ON shg_loans(branch_id);
CREATE INDEX ix_shg_loans_created_by ON shg_loans(created_by);

CREATE TABLE loan_term_versions (
    id UUID PRIMARY KEY, loan_id UUID NOT NULL REFERENCES shg_loans(id) ON DELETE RESTRICT,
    revision INTEGER NOT NULL CHECK (revision > 0), effective_from DATE NOT NULL,
    sanctioned_amount NUMERIC(19,2) NOT NULL CHECK (sanctioned_amount > 0),
    disbursed_amount NUMERIC(19,2) NOT NULL CHECK (disbursed_amount >= 0),
    sanction_date DATE NOT NULL, disbursement_date DATE,
    account_reference VARCHAR(100), tenure VARCHAR(150) NOT NULL, frequency VARCHAR(60) NOT NULL,
    installment_amount NUMERIC(19,2) CHECK (installment_amount >= 0),
    interest_rate_percent NUMERIC(12,8), interest_rate_basis VARCHAR(60), interest_method VARCHAR(150),
    first_due_date DATE, final_due_date DATE, source_reference VARCHAR(200) NOT NULL,
    reason VARCHAR(1000) NOT NULL, created_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK (disbursed_amount = 0 OR disbursement_date IS NOT NULL),
    CHECK (interest_rate_percent IS NULL OR (interest_rate_basis IS NOT NULL AND length(btrim(interest_rate_basis)) > 0)),
    CHECK (first_due_date IS NULL OR final_due_date IS NULL OR final_due_date >= first_due_date),
    UNIQUE(loan_id, revision), UNIQUE(loan_id, id)
);
CREATE INDEX ix_loan_terms_effective ON loan_term_versions(loan_id, effective_from DESC, revision DESC);
CREATE INDEX ix_loan_terms_created_by ON loan_term_versions(created_by);
ALTER TABLE shg_loans ADD CONSTRAINT loan_latest_terms_same_loan FOREIGN KEY(id, latest_terms_id)
    REFERENCES loan_term_versions(loan_id, id) DEFERRABLE INITIALLY DEFERRED;

CREATE TABLE loan_schedule_versions (
    id UUID PRIMARY KEY, loan_id UUID NOT NULL REFERENCES shg_loans(id) ON DELETE RESTRICT,
    terms_version_id UUID NOT NULL, revision INTEGER NOT NULL CHECK (revision > 0),
    effective_from DATE NOT NULL, source_reference VARCHAR(200) NOT NULL,
    capture_state VARCHAR(20) NOT NULL DEFAULT 'CAPTURED' CHECK (capture_state = 'CAPTURED'),
    reason VARCHAR(1000) NOT NULL, created_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY(loan_id, terms_version_id) REFERENCES loan_term_versions(loan_id, id) ON DELETE RESTRICT,
    UNIQUE(loan_id, revision), UNIQUE(loan_id, id)
);
CREATE INDEX ix_schedule_versions_terms ON loan_schedule_versions(loan_id, terms_version_id);
CREATE INDEX ix_schedule_versions_created_by ON loan_schedule_versions(created_by);
CREATE TABLE loan_schedules (
    id UUID PRIMARY KEY, loan_id UUID NOT NULL, schedule_version_id UUID NOT NULL,
    installment_number INTEGER NOT NULL CHECK (installment_number > 0), due_date DATE NOT NULL,
    principal NUMERIC(19,2) CHECK (principal >= 0), interest NUMERIC(19,2) CHECK (interest >= 0),
    charges NUMERIC(19,2) CHECK (charges >= 0), total NUMERIC(19,2) NOT NULL CHECK (total >= 0),
    FOREIGN KEY(loan_id, schedule_version_id) REFERENCES loan_schedule_versions(loan_id, id) ON DELETE RESTRICT,
    CHECK ((principal IS NULL AND interest IS NULL AND charges IS NULL)
        OR (principal IS NOT NULL AND interest IS NOT NULL AND charges IS NOT NULL AND total = principal + interest + charges)),
    UNIQUE(schedule_version_id, installment_number)
);
CREATE INDEX ix_loan_schedules_loan_date ON loan_schedules(loan_id, due_date);
ALTER TABLE shg_loans ADD CONSTRAINT loan_latest_schedule_same_loan FOREIGN KEY(id, latest_schedule_id)
    REFERENCES loan_schedule_versions(loan_id, id) DEFERRABLE INITIALLY DEFERRED;

CREATE FUNCTION require_initial_loan_terms() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS(SELECT 1 FROM shg_loans WHERE id = NEW.id AND latest_terms_id IS NULL) THEN
        RAISE EXCEPTION 'A registered loan must retain its initial terms' USING ERRCODE = '23514';
    END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER loan_initial_terms_required AFTER INSERT OR UPDATE ON shg_loans
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION require_initial_loan_terms();

CREATE FUNCTION reject_financial_snapshot_mutation() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN RAISE EXCEPTION 'Registered financial snapshots are append-only'; END $$;
CREATE TRIGGER terms_append_only BEFORE UPDATE OR DELETE OR TRUNCATE ON loan_term_versions
    FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER schedule_versions_append_only BEFORE UPDATE OR DELETE OR TRUNCATE ON loan_schedule_versions
    FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER installments_append_only BEFORE UPDATE OR DELETE OR TRUNCATE ON loan_schedules
    FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();

CREATE TABLE idempotency_records (
    actor_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    operation VARCHAR(100) NOT NULL, request_key VARCHAR(128) NOT NULL,
    request_hash VARCHAR(64) NOT NULL, result_json TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY(actor_id, operation, request_key)
);
