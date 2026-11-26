-- Extend retained delivery snapshots without rewriting V15 notices.
ALTER TABLE in_app_notifications DROP CONSTRAINT in_app_notifications_kind_check;
ALTER TABLE in_app_notifications ALTER COLUMN installment_id DROP NOT NULL;
ALTER TABLE in_app_notifications ALTER COLUMN due_date DROP NOT NULL;
ALTER TABLE in_app_notifications ALTER COLUMN unpaid_amount DROP NOT NULL;
ALTER TABLE in_app_notifications ADD COLUMN submission_id UUID;
ALTER TABLE repayment_submissions ADD CONSTRAINT submission_reminder_loan UNIQUE(id,loan_id);
ALTER TABLE in_app_notifications ADD CONSTRAINT notification_submission_loan FOREIGN KEY(submission_id,loan_id) REFERENCES repayment_submissions(id,loan_id);
ALTER TABLE in_app_notifications ADD CONSTRAINT notification_source_kind CHECK(
    (kind IN ('UPCOMING','DUE','OVERDUE') AND installment_id IS NOT NULL AND due_date IS NOT NULL AND unpaid_amount IS NOT NULL AND submission_id IS NULL)
    OR (kind IN ('AWAITING_VERIFY','AWAITING_APPROVAL','PAYMENT_CORRECTION') AND submission_id IS NOT NULL AND installment_id IS NULL AND due_date IS NULL AND unpaid_amount IS NULL));
ALTER TABLE in_app_notifications ADD CONSTRAINT notification_run_submission UNIQUE(run_id,submission_id);
CREATE INDEX notification_payment_cooldown ON in_app_notifications(recipient_id,submission_id,kind,created_at DESC) WHERE submission_id IS NOT NULL;

CREATE TABLE reminder_schedule_revisions (
    id UUID PRIMARY KEY,
    loan_id UUID NOT NULL REFERENCES shg_loans(id),
    recipient_id UUID NOT NULL REFERENCES users(id),
    category VARCHAR(20) NOT NULL CHECK(category IN ('INSTALLMENTS','PAYMENT_REVIEW')),
    revision INTEGER NOT NULL CHECK(revision>0),
    enabled BOOLEAN NOT NULL,
    policy_revision INTEGER NOT NULL,
    poll_minutes INTEGER NOT NULL CHECK(poll_minutes BETWEEN 1 AND 1440),
    configured_by UUID NOT NULL REFERENCES users(id),
    authorization_version BIGINT NOT NULL,
    configured_at TIMESTAMPTZ NOT NULL,
    reason VARCHAR(1000) NOT NULL CHECK(length(btrim(reason))>0),
    UNIQUE(loan_id,recipient_id,category,revision),
    FOREIGN KEY(loan_id,policy_revision) REFERENCES loan_reminder_policies(loan_id,revision)
);
CREATE TABLE reminder_schedule_attempts (
    id UUID PRIMARY KEY,
    schedule_revision_id UUID NOT NULL REFERENCES reminder_schedule_revisions(id),
    attempted_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(30) NOT NULL CHECK(status IN ('DELIVERED','NO_ELIGIBLE_ITEMS','DISABLED','QUIET_HOURS','STALE_POLICY','AUTHORIZATION_REVOKED','RECIPIENT_UNAVAILABLE','FAILED')),
    run_id UUID UNIQUE REFERENCES reminder_runs(id)
);
CREATE INDEX reminder_schedule_latest ON reminder_schedule_revisions(loan_id,recipient_id,category,revision DESC);
CREATE INDEX reminder_schedule_last_attempt ON reminder_schedule_attempts(schedule_revision_id,attempted_at DESC);
CREATE FUNCTION validate_reminder_schedule_revision() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE current_revision INTEGER;
BEGIN
    PERFORM 1 FROM shg_loans WHERE id=NEW.loan_id FOR UPDATE;
    SELECT coalesce(max(revision),0) INTO current_revision FROM reminder_schedule_revisions
     WHERE loan_id=NEW.loan_id AND recipient_id=NEW.recipient_id AND category=NEW.category;
    IF NEW.revision<>current_revision+1 THEN RAISE EXCEPTION 'Reminder enrolment revision mismatch' USING ERRCODE='23514'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER reminder_schedule_sequence BEFORE INSERT ON reminder_schedule_revisions FOR EACH ROW EXECUTE FUNCTION validate_reminder_schedule_revision();
CREATE TRIGGER reminder_schedule_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON reminder_schedule_revisions FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER reminder_attempt_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON reminder_schedule_attempts FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
