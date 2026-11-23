INSERT INTO permissions(code,description) VALUES
 ('RECONCILIATION_VIEW','View bank statement and payment matching data for assigned loans'),
 ('RECONCILIATION_MANAGE','Import and independently match bank loan statement payments with organization authority');

ALTER TABLE loan_approvals ADD CONSTRAINT loan_statement_approval UNIQUE(id,loan_id);
CREATE TABLE bank_statement_imports (
    id UUID PRIMARY KEY,loan_id UUID NOT NULL REFERENCES shg_loans(id),loan_approval_id UUID NOT NULL,
    revision INTEGER NOT NULL CHECK(revision>0),schema_version VARCHAR(40) NOT NULL DEFAULT 'LOAN_PAYMENTS_CSV_V1' CHECK(schema_version='LOAN_PAYMENTS_CSV_V1'),
    period_from DATE NOT NULL,period_to DATE NOT NULL,business_date DATE NOT NULL,CHECK(period_from<=period_to AND period_to<=business_date),
    original_name VARCHAR(200) NOT NULL,source_bytes BYTEA NOT NULL CHECK(octet_length(source_bytes)>0 AND octet_length(source_bytes)<=2097152),
    source_hash VARCHAR(64) NOT NULL CHECK(source_hash=encode(sha256(source_bytes),'hex')),
    statement_reference VARCHAR(200) NOT NULL CHECK(length(btrim(statement_reference))>0),bank_identity_confirmed BOOLEAN NOT NULL CHECK(bank_identity_confirmed),
    row_count INTEGER NOT NULL CHECK(row_count BETWEEN 1 AND 2000),imported_by UUID NOT NULL REFERENCES users(id),imported_at TIMESTAMPTZ NOT NULL,
    reason VARCHAR(1000) NOT NULL CHECK(length(btrim(reason))>0),created_xid XID8 NOT NULL DEFAULT pg_current_xact_id(),
    FOREIGN KEY(loan_approval_id,loan_id) REFERENCES loan_approvals(id,loan_id),UNIQUE(loan_id,revision),UNIQUE(loan_id,source_hash),UNIQUE(id,loan_id)
);
CREATE INDEX ix_statement_import_approval ON bank_statement_imports(loan_approval_id,loan_id);
CREATE INDEX ix_statement_import_actor ON bank_statement_imports(imported_by,imported_at);
CREATE TABLE bank_statement_transactions (
    id UUID PRIMARY KEY,loan_id UUID NOT NULL REFERENCES shg_loans(id),external_transaction_id VARCHAR(120) NOT NULL CHECK(length(btrim(external_transaction_id))>0 AND external_transaction_id=btrim(external_transaction_id)),
    booking_date DATE NOT NULL,value_date DATE NOT NULL,kind VARCHAR(20) NOT NULL CHECK(kind IN ('PAYMENT','PAYMENT_REVERSAL')),
    amount NUMERIC(19,2) NOT NULL CHECK(amount>0),currency VARCHAR(3) NOT NULL CHECK(currency='INR'),bank_reference VARCHAR(200),
    original_import_id UUID NOT NULL,original_row_number INTEGER NOT NULL CHECK(original_row_number BETWEEN 1 AND 2000),
    FOREIGN KEY(original_import_id,loan_id) REFERENCES bank_statement_imports(id,loan_id),
    UNIQUE(loan_id,external_transaction_id),UNIQUE(id,loan_id),UNIQUE(id,loan_id,kind,amount,currency)
);
CREATE INDEX ix_statement_transaction_period ON bank_statement_transactions(loan_id,booking_date,id);
CREATE INDEX ix_statement_transaction_origin ON bank_statement_transactions(original_import_id,loan_id);
CREATE TABLE bank_statement_import_rows (
    import_id UUID NOT NULL,loan_id UUID NOT NULL,row_number INTEGER NOT NULL CHECK(row_number BETWEEN 1 AND 2000),transaction_id UUID NOT NULL,
    PRIMARY KEY(import_id,row_number),UNIQUE(import_id,transaction_id),
    FOREIGN KEY(import_id,loan_id) REFERENCES bank_statement_imports(id,loan_id),FOREIGN KEY(transaction_id,loan_id) REFERENCES bank_statement_transactions(id,loan_id)
);
CREATE INDEX ix_statement_occurrence_transaction ON bank_statement_import_rows(transaction_id,loan_id);

ALTER TABLE financial_ledger_batches ADD CONSTRAINT batch_bank_match_amount UNIQUE(id,loan_id,amount,currency);
ALTER TABLE financial_ledger_reversals ADD CONSTRAINT reversal_bank_match_amount UNIQUE(id,loan_id,amount);
CREATE TABLE bank_reconciliation_matches (
    id UUID PRIMARY KEY,transaction_id UUID NOT NULL,loan_id UUID NOT NULL,kind VARCHAR(20) NOT NULL,amount NUMERIC(19,2) NOT NULL,currency VARCHAR(3) NOT NULL CHECK(currency='INR'),
    payment_batch_id UUID,reversal_batch_id UUID,revision INTEGER NOT NULL CHECK(revision>0),bank_evidence_confirmed BOOLEAN NOT NULL CHECK(bank_evidence_confirmed),
    matched_by UUID NOT NULL REFERENCES users(id),matched_at TIMESTAMPTZ NOT NULL,reason VARCHAR(1000) NOT NULL CHECK(length(btrim(reason))>0),
    CHECK((kind='PAYMENT' AND payment_batch_id IS NOT NULL AND reversal_batch_id IS NULL) OR (kind='PAYMENT_REVERSAL' AND payment_batch_id IS NULL AND reversal_batch_id IS NOT NULL)),
    FOREIGN KEY(transaction_id,loan_id,kind,amount,currency) REFERENCES bank_statement_transactions(id,loan_id,kind,amount,currency),
    FOREIGN KEY(payment_batch_id,loan_id,amount,currency) REFERENCES financial_ledger_batches(id,loan_id,amount,currency),
    FOREIGN KEY(reversal_batch_id,loan_id,amount) REFERENCES financial_ledger_reversals(id,loan_id,amount),UNIQUE(transaction_id,revision)
);
CREATE INDEX ix_bank_match_loan ON bank_reconciliation_matches(loan_id,kind);
CREATE INDEX ix_bank_match_payment ON bank_reconciliation_matches(payment_batch_id,loan_id,amount,currency);
CREATE INDEX ix_bank_match_reversal ON bank_reconciliation_matches(reversal_batch_id,loan_id,amount);
CREATE INDEX ix_bank_match_actor ON bank_reconciliation_matches(matched_by,matched_at);
CREATE TABLE bank_reconciliation_unlinks (
    id UUID PRIMARY KEY,match_id UUID NOT NULL UNIQUE REFERENCES bank_reconciliation_matches(id),unlinked_by UUID NOT NULL REFERENCES users(id),
    unlinked_at TIMESTAMPTZ NOT NULL,reason VARCHAR(1000) NOT NULL CHECK(length(btrim(reason))>0)
);
CREATE INDEX ix_bank_unlink_actor ON bank_reconciliation_unlinks(unlinked_by,unlinked_at);
CREATE VIEW active_bank_reconciliation_matches AS SELECT m.* FROM bank_reconciliation_matches m
    WHERE NOT EXISTS(SELECT 1 FROM bank_reconciliation_unlinks u WHERE u.match_id=m.id);
CREATE VIEW reconciliation_ledger_events AS
    SELECT b.id AS event_id,b.loan_id,a.submission_id,'PAYMENT'::VARCHAR(20) AS kind,b.amount,b.currency,r.payment_date,b.posted_at,
      'PAYMENT_DATE'::VARCHAR(20) AS date_basis,r.bank_reference,(z.id IS NOT NULL) AS original_reversed
      FROM financial_ledger_batches b JOIN payment_approvals a ON a.id=b.approval_id
      JOIN repayment_draft_revisions r ON r.id=a.revision_id LEFT JOIN financial_ledger_reversals z ON z.original_batch_id=b.id
    UNION ALL
    SELECT z.id,z.loan_id,a.submission_id,'PAYMENT_REVERSAL'::VARCHAR(20),z.amount,b.currency,NULL::DATE,z.posted_at,
      'POSTING_DATE'::VARCHAR(20),q.bank_evidence_reference,true
      FROM financial_ledger_reversals z JOIN financial_ledger_batches b ON b.id=z.original_batch_id JOIN payment_approvals a ON a.id=b.approval_id
      JOIN payment_reversal_requests q ON q.id=z.request_id;

CREATE FUNCTION has_reconciliation_authority(actor UUID,at_time TIMESTAMPTZ) RETURNS BOOLEAN LANGUAGE SQL STABLE AS $$
    SELECT EXISTS(SELECT 1 FROM users u JOIN user_roles ur ON ur.user_id=u.id JOIN roles r ON r.id=ur.role_id AND r.enabled
      JOIN role_permissions p ON p.role_id=r.id JOIN user_organization_assignments a ON a.user_role_id=ur.id
      WHERE u.id=actor AND u.active AND NOT u.must_change_password AND p.permission_code='RECONCILIATION_MANAGE'
        AND ur.revoked_at IS NULL AND ur.valid_from<=at_time AND (ur.valid_to IS NULL OR ur.valid_to>at_time)
        AND a.valid_from<=at_time AND (a.valid_to IS NULL OR a.valid_to>at_time))
$$;
CREATE FUNCTION validate_statement_import() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE next_revision INTEGER;
BEGIN
    PERFORM 1 FROM shg_loans WHERE id=NEW.loan_id FOR UPDATE;
    SELECT coalesce(max(revision),0)+1 INTO next_revision FROM bank_statement_imports WHERE loan_id=NEW.loan_id;
    IF NEW.revision<>next_revision OR NEW.created_xid<>pg_current_xact_id() OR NOT has_reconciliation_authority(NEW.imported_by,NEW.imported_at) THEN
        RAISE EXCEPTION 'Statement import requires organization authority and current revision' USING ERRCODE='23514';END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER bank_import_valid BEFORE INSERT ON bank_statement_imports FOR EACH ROW EXECUTE FUNCTION validate_statement_import();
CREATE FUNCTION validate_statement_transaction() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS(SELECT 1 FROM bank_statement_imports i WHERE i.id=NEW.original_import_id AND i.loan_id=NEW.loan_id
      AND i.created_xid=pg_current_xact_id() AND NEW.booking_date BETWEEN i.period_from AND i.period_to) THEN
        RAISE EXCEPTION 'Bank facts originate in their retained import transaction and booking period' USING ERRCODE='23514';END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER bank_transaction_valid BEFORE INSERT ON bank_statement_transactions FOR EACH ROW EXECUTE FUNCTION validate_statement_transaction();
CREATE FUNCTION validate_statement_occurrence() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS(SELECT 1 FROM bank_statement_imports i JOIN bank_statement_transactions t ON t.id=NEW.transaction_id AND t.loan_id=i.loan_id
      WHERE i.id=NEW.import_id AND i.loan_id=NEW.loan_id AND i.created_xid=pg_current_xact_id() AND t.booking_date BETWEEN i.period_from AND i.period_to) THEN
        RAISE EXCEPTION 'Import rows must be selected in their source transaction and booking period' USING ERRCODE='23514';END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER bank_occurrence_valid BEFORE INSERT ON bank_statement_import_rows FOR EACH ROW EXECUTE FUNCTION validate_statement_occurrence();
CREATE FUNCTION reconcile_statement_import() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE count_rows BIGINT;first_row INTEGER;last_row INTEGER;
BEGIN
    IF TG_TABLE_NAME='bank_statement_imports' THEN
        SELECT count(*),min(row_number),max(row_number) INTO count_rows,first_row,last_row FROM bank_statement_import_rows WHERE import_id=NEW.id;
        IF count_rows<>NEW.row_count OR first_row<>1 OR last_row<>NEW.row_count THEN
            RAISE EXCEPTION 'A statement import must retain every declared row exactly once' USING ERRCODE='23514';END IF;
    ELSE
        IF NOT EXISTS(SELECT 1 FROM bank_statement_import_rows r WHERE r.import_id=NEW.original_import_id AND r.row_number=NEW.original_row_number AND r.transaction_id=NEW.id) THEN
            RAISE EXCEPTION 'Canonical transaction must retain its original source occurrence' USING ERRCODE='23514';END IF;
    END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER bank_import_complete AFTER INSERT ON bank_statement_imports DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION reconcile_statement_import();
CREATE CONSTRAINT TRIGGER bank_origin_retained AFTER INSERT ON bank_statement_transactions DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION reconcile_statement_import();
CREATE FUNCTION validate_bank_match() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE next_revision INTEGER;originator UUID;
BEGIN
    PERFORM 1 FROM shg_loans WHERE id=NEW.loan_id FOR UPDATE;
    PERFORM 1 FROM bank_statement_transactions WHERE id=NEW.transaction_id FOR UPDATE;
    SELECT i.imported_by INTO originator FROM bank_statement_transactions t JOIN bank_statement_imports i ON i.id=t.original_import_id WHERE t.id=NEW.transaction_id;
    SELECT coalesce(max(revision),0)+1 INTO next_revision FROM bank_reconciliation_matches WHERE transaction_id=NEW.transaction_id;
    IF originator=NEW.matched_by OR NEW.revision<>next_revision OR NOT has_reconciliation_authority(NEW.matched_by,NEW.matched_at)
        OR EXISTS(SELECT 1 FROM active_bank_reconciliation_matches m WHERE m.transaction_id=NEW.transaction_id
          OR (m.loan_id=NEW.loan_id AND ((NEW.payment_batch_id IS NOT NULL AND m.payment_batch_id=NEW.payment_batch_id)
              OR (NEW.reversal_batch_id IS NOT NULL AND m.reversal_batch_id=NEW.reversal_batch_id)))) THEN
        RAISE EXCEPTION 'An independent Admin must match one currently unmatched bank transaction and exact ledger event' USING ERRCODE='23514';END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER bank_match_valid BEFORE INSERT ON bank_reconciliation_matches FOR EACH ROW EXECUTE FUNCTION validate_bank_match();
CREATE FUNCTION validate_bank_unlink() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE linked bank_reconciliation_matches%ROWTYPE;
BEGIN
    SELECT * INTO linked FROM bank_reconciliation_matches WHERE id=NEW.match_id;
    PERFORM 1 FROM shg_loans WHERE id=linked.loan_id FOR UPDATE;
    PERFORM 1 FROM bank_statement_transactions WHERE id=linked.transaction_id FOR UPDATE;
    IF NOT has_reconciliation_authority(NEW.unlinked_by,NEW.unlinked_at) OR NOT EXISTS(SELECT 1 FROM active_bank_reconciliation_matches WHERE id=NEW.match_id) THEN
        RAISE EXCEPTION 'Only an authorized Admin can unlink a current bank match' USING ERRCODE='23514';END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER bank_unlink_valid BEFORE INSERT ON bank_reconciliation_unlinks FOR EACH ROW EXECUTE FUNCTION validate_bank_unlink();

CREATE TRIGGER bank_import_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON bank_statement_imports FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER bank_transaction_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON bank_statement_transactions FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER bank_occurrence_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON bank_statement_import_rows FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER bank_match_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON bank_reconciliation_matches FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER bank_unlink_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON bank_reconciliation_unlinks FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
