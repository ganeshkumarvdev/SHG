-- Operational contact observations only; no ledger, allocation or payment-state writes.
CREATE TABLE loan_followups (
    id UUID NOT NULL,
    revision INTEGER NOT NULL CHECK(revision>0),
    loan_id UUID NOT NULL REFERENCES shg_loans(id),
    group_id UUID NOT NULL REFERENCES shg_groups(id),
    assigned_user_id UUID NOT NULL REFERENCES users(id),
    followup_date DATE NOT NULL CHECK(followup_date>='0001-01-01'),
    method VARCHAR(100) NOT NULL CHECK(length(btrim(method))>0),
    outcome VARCHAR(500) NOT NULL CHECK(length(btrim(outcome))>0),
    remarks VARCHAR(2000) NOT NULL CHECK(length(btrim(remarks))>0),
    next_followup_date DATE CHECK(next_followup_date>followup_date),
    no_payment_reported BOOLEAN NOT NULL,
    recorded_by UUID NOT NULL REFERENCES users(id),
    recorded_at TIMESTAMPTZ NOT NULL,
    reason VARCHAR(1000) NOT NULL CHECK(length(btrim(reason))>0),
    PRIMARY KEY(id,revision)
);
CREATE INDEX loan_followups_history ON loan_followups(loan_id,recorded_at DESC,id,revision DESC);
CREATE INDEX loan_followups_staff_next ON loan_followups(assigned_user_id,next_followup_date);
CREATE FUNCTION validate_loan_followup() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE actual_group UUID; previous loan_followups%ROWTYPE;
BEGIN
    SELECT group_id INTO actual_group FROM shg_loans WHERE id=NEW.loan_id FOR UPDATE;
    IF actual_group IS DISTINCT FROM NEW.group_id THEN RAISE EXCEPTION 'Follow-up loan/group mismatch' USING ERRCODE='23514'; END IF;
    SELECT * INTO previous FROM loan_followups WHERE id=NEW.id ORDER BY revision DESC LIMIT 1;
    IF NEW.revision<>coalesce(previous.revision,0)+1 OR (previous.id IS NOT NULL AND previous.loan_id<>NEW.loan_id) THEN
        RAISE EXCEPTION 'Follow-up revision mismatch' USING ERRCODE='23514'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER loan_followup_valid BEFORE INSERT ON loan_followups FOR EACH ROW EXECUTE FUNCTION validate_loan_followup();
CREATE TRIGGER loan_followup_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON loan_followups FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
