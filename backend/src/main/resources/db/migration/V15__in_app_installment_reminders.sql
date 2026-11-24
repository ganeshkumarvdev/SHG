CREATE TABLE loan_reminder_policies (
    loan_id UUID NOT NULL REFERENCES shg_loans(id),
    revision INTEGER NOT NULL CHECK(revision>0),
    enabled BOOLEAN NOT NULL,
    interval_hours INTEGER NOT NULL CHECK(interval_hours BETWEEN 1 AND 8760),
    upcoming_days INTEGER NOT NULL CHECK(upcoming_days BETWEEN 0 AND 365),
    quiet_start TIME,
    quiet_end TIME,
    configured_by UUID NOT NULL REFERENCES users(id),
    configured_at TIMESTAMPTZ NOT NULL,
    reason VARCHAR(1000) NOT NULL CHECK(length(btrim(reason))>0),
    PRIMARY KEY(loan_id,revision),
    CHECK((quiet_start IS NULL AND quiet_end IS NULL) OR (quiet_start IS NOT NULL AND quiet_end IS NOT NULL AND quiet_start<>quiet_end))
);
CREATE TABLE reminder_runs (
    id UUID PRIMARY KEY,
    loan_id UUID NOT NULL,
    policy_revision INTEGER NOT NULL,
    recipient_id UUID NOT NULL REFERENCES users(id),
    status VARCHAR(30) NOT NULL CHECK(status IN ('DELIVERED','NO_ELIGIBLE_ITEMS','DISABLED','QUIET_HOURS')),
    delivered_count INTEGER NOT NULL CHECK(delivered_count BETWEEN 0 AND 1000),
    initiated_by UUID NOT NULL REFERENCES users(id),
    initiated_at TIMESTAMPTZ NOT NULL,
    reason VARCHAR(1000) NOT NULL CHECK(length(btrim(reason))>0),
    FOREIGN KEY(loan_id,policy_revision) REFERENCES loan_reminder_policies(loan_id,revision)
);
CREATE TABLE in_app_notifications (
    id UUID PRIMARY KEY,
    run_id UUID NOT NULL REFERENCES reminder_runs(id),
    loan_id UUID NOT NULL REFERENCES shg_loans(id),
    installment_id UUID NOT NULL REFERENCES loan_schedules(id),
    recipient_id UUID NOT NULL REFERENCES users(id),
    kind VARCHAR(20) NOT NULL CHECK(kind IN ('UPCOMING','DUE','OVERDUE')),
    due_date DATE NOT NULL,
    unpaid_amount NUMERIC(19,2) NOT NULL CHECK(unpaid_amount>0),
    created_at TIMESTAMPTZ NOT NULL,
    UNIQUE(run_id,installment_id)
);
CREATE INDEX notifications_inbox ON in_app_notifications(recipient_id,created_at DESC,id);
CREATE INDEX notifications_cooldown ON in_app_notifications(recipient_id,installment_id,created_at DESC);
CREATE INDEX reminder_runs_history ON reminder_runs(loan_id,initiated_at DESC,id);
CREATE TABLE notification_reads (
    notification_id UUID PRIMARY KEY REFERENCES in_app_notifications(id),
    read_by UUID NOT NULL REFERENCES users(id),
    read_at TIMESTAMPTZ NOT NULL
);
ALTER TABLE reminder_runs ADD CONSTRAINT reminder_run_identity UNIQUE(id,loan_id,recipient_id);
ALTER TABLE in_app_notifications ADD CONSTRAINT notification_run_identity FOREIGN KEY(run_id,loan_id,recipient_id) REFERENCES reminder_runs(id,loan_id,recipient_id);
ALTER TABLE in_app_notifications ADD CONSTRAINT notification_installment_loan FOREIGN KEY(installment_id,loan_id) REFERENCES loan_schedules(id,loan_id);
ALTER TABLE in_app_notifications ADD CONSTRAINT notification_recipient_identity UNIQUE(id,recipient_id);
ALTER TABLE notification_reads ADD CONSTRAINT notification_read_recipient FOREIGN KEY(notification_id,read_by) REFERENCES in_app_notifications(id,recipient_id);
CREATE FUNCTION validate_reminder_policy_revision() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE current_revision INTEGER;
BEGIN
    PERFORM 1 FROM shg_loans WHERE id=NEW.loan_id FOR UPDATE;
    SELECT coalesce(max(revision),0) INTO current_revision FROM loan_reminder_policies WHERE loan_id=NEW.loan_id;
    IF NEW.revision<>current_revision+1 THEN RAISE EXCEPTION 'Reminder policy revision mismatch' USING ERRCODE='23514'; END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER reminder_policy_sequence BEFORE INSERT ON loan_reminder_policies FOR EACH ROW EXECUTE FUNCTION validate_reminder_policy_revision();
CREATE TRIGGER reminder_policy_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON loan_reminder_policies FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER reminder_run_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON reminder_runs FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER notification_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON in_app_notifications FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER notification_read_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON notification_reads FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
