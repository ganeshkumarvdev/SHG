INSERT INTO permissions(code,description) VALUES ('LOAN_APPROVE','Select allocation settings and approve loans with organization-level authority');

CREATE TABLE loan_allocation_settings (
    id UUID PRIMARY KEY,loan_id UUID NOT NULL REFERENCES shg_loans(id) ON DELETE RESTRICT,
    revision INTEGER NOT NULL CHECK(revision>0),mode VARCHAR(20) NOT NULL CHECK(mode IN ('MANUAL','AUTOMATIC')),
    selected_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,selected_at TIMESTAMPTZ NOT NULL,
    reason VARCHAR(1000) NOT NULL CHECK(length(btrim(reason))>0),
    UNIQUE(loan_id,revision),UNIQUE(loan_id,id)
);
CREATE INDEX ix_loan_allocation_actor ON loan_allocation_settings(selected_by);
CREATE TABLE loan_approvals (
    id UUID PRIMARY KEY,loan_id UUID NOT NULL UNIQUE REFERENCES shg_loans(id) ON DELETE RESTRICT,
    terms_version_id UUID NOT NULL,schedule_version_id UUID NOT NULL,allocation_setting_id UUID NOT NULL,
    approved_loan_version BIGINT NOT NULL CHECK(approved_loan_version>=0),
    approved_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,approved_at TIMESTAMPTZ NOT NULL,
    approval_date DATE NOT NULL,reason VARCHAR(1000) NOT NULL CHECK(length(btrim(reason))>0),
    FOREIGN KEY(loan_id,terms_version_id) REFERENCES loan_term_versions(loan_id,id),
    FOREIGN KEY(loan_id,schedule_version_id) REFERENCES loan_schedule_versions(loan_id,id),
    FOREIGN KEY(loan_id,allocation_setting_id) REFERENCES loan_allocation_settings(loan_id,id)
);
CREATE INDEX ix_loan_approval_actor ON loan_approvals(approved_by);
CREATE INDEX ix_loan_approval_terms ON loan_approvals(loan_id,terms_version_id);
CREATE INDEX ix_loan_approval_schedule ON loan_approvals(loan_id,schedule_version_id);
CREATE INDEX ix_loan_approval_setting ON loan_approvals(loan_id,allocation_setting_id);

CREATE FUNCTION has_loan_administration(actor UUID,at_time TIMESTAMPTZ) RETURNS BOOLEAN LANGUAGE SQL STABLE AS $$
    SELECT EXISTS(SELECT 1 FROM users u JOIN user_roles ur ON ur.user_id=u.id
        JOIN roles r ON r.id=ur.role_id AND r.enabled JOIN role_permissions rp ON rp.role_id=r.id
        JOIN user_organization_assignments a ON a.user_role_id=ur.id
        WHERE u.id=actor AND u.active AND NOT u.must_change_password AND rp.permission_code='LOAN_APPROVE'
          AND ur.revoked_at IS NULL AND ur.valid_from<=at_time AND (ur.valid_to IS NULL OR ur.valid_to>at_time)
          AND a.valid_from<=at_time AND (a.valid_to IS NULL OR a.valid_to>at_time))
$$;

CREATE FUNCTION validate_loan_allocation_setting() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE current_loan shg_loans%ROWTYPE;next_revision INTEGER;
BEGIN
    SELECT * INTO current_loan FROM shg_loans WHERE id=NEW.loan_id FOR UPDATE;
    SELECT coalesce(max(revision),0)+1 INTO next_revision FROM loan_allocation_settings WHERE loan_id=NEW.loan_id;
    IF current_loan.status IS DISTINCT FROM 'DRAFT' OR NEW.revision<>next_revision
        OR NOT has_loan_administration(NEW.selected_by,NEW.selected_at) THEN
        RAISE EXCEPTION 'Allocation selection requires an unapproved draft and organization authority' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER allocation_setting_valid BEFORE INSERT ON loan_allocation_settings FOR EACH ROW EXECUTE FUNCTION validate_loan_allocation_setting();

CREATE FUNCTION validate_loan_approval() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE current_loan shg_loans%ROWTYPE;
BEGIN
    SELECT * INTO current_loan FROM shg_loans WHERE id=NEW.loan_id FOR UPDATE;
    IF current_loan.status IS DISTINCT FROM 'DRAFT' OR current_loan.version<>NEW.approved_loan_version
        OR current_loan.latest_terms_id IS DISTINCT FROM NEW.terms_version_id
        OR current_loan.latest_schedule_id IS DISTINCT FROM NEW.schedule_version_id
        OR NOT has_loan_administration(NEW.approved_by,NEW.approved_at)
        OR NOT EXISTS(SELECT 1 FROM loan_allocation_settings a WHERE a.id=NEW.allocation_setting_id AND a.loan_id=NEW.loan_id
            AND a.mode='MANUAL' AND a.revision=(SELECT max(revision) FROM loan_allocation_settings WHERE loan_id=NEW.loan_id))
        OR NOT EXISTS(SELECT 1 FROM loan_schedule_versions s JOIN loan_term_versions t ON t.id=s.terms_version_id AND t.loan_id=s.loan_id
            WHERE s.id=NEW.schedule_version_id AND s.loan_id=NEW.loan_id AND t.id=NEW.terms_version_id
              AND s.effective_from<=NEW.approval_date AND t.effective_from<=NEW.approval_date
              AND EXISTS(SELECT 1 FROM loan_schedules e WHERE e.schedule_version_id=s.id))
        OR NOT EXISTS(SELECT 1 FROM bank_branches b JOIN banks bank ON bank.id=b.bank_id JOIN shg_groups g ON g.id=current_loan.group_id
            WHERE b.id=current_loan.branch_id AND b.active AND bank.active AND g.status NOT IN ('CLOSED','CLOSURE_PENDING')) THEN
        RAISE EXCEPTION 'Loan approval requires current effective bank snapshots, manual settings and organization authority' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER loan_approval_valid BEFORE INSERT ON loan_approvals FOR EACH ROW EXECUTE FUNCTION validate_loan_approval();

CREATE FUNCTION require_loan_activation_approval() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE target UUID;actual shg_loans%ROWTYPE;approval loan_approvals%ROWTYPE;
BEGIN
    IF TG_TABLE_NAME='loan_approvals' THEN target=NEW.loan_id;
    ELSE
        target=NEW.id;
        IF TG_OP='UPDATE' THEN
            IF NOT(OLD.status='DRAFT' AND NEW.status='ACTIVE') THEN RETURN NULL; END IF;
        ELSIF NEW.status<>'ACTIVE' THEN RETURN NULL; END IF;
    END IF;
    SELECT * INTO actual FROM shg_loans WHERE id=target;
    SELECT * INTO approval FROM loan_approvals WHERE loan_id=target;
    IF approval.id IS NULL OR actual.status IS DISTINCT FROM 'ACTIVE'
        OR actual.version<>approval.approved_loan_version+1
        OR actual.latest_terms_id IS DISTINCT FROM approval.terms_version_id
        OR actual.latest_schedule_id IS DISTINCT FROM approval.schedule_version_id THEN
        RAISE EXCEPTION 'Activation and retained loan approval must commit together' USING ERRCODE='23514';
    END IF;
    RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER loan_activation_approved AFTER INSERT OR UPDATE ON shg_loans
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION require_loan_activation_approval();
CREATE CONSTRAINT TRIGGER loan_approval_activated AFTER INSERT ON loan_approvals
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION require_loan_activation_approval();

CREATE FUNCTION protect_approved_loan_context() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS(SELECT 1 FROM loan_approvals WHERE loan_id=OLD.id) THEN
        IF NEW.id IS DISTINCT FROM OLD.id OR NEW.group_id IS DISTINCT FROM OLD.group_id
            OR NEW.branch_id IS DISTINCT FROM OLD.branch_id OR NEW.currency IS DISTINCT FROM OLD.currency
            OR NEW.registration_reference IS DISTINCT FROM OLD.registration_reference
            OR NEW.created_by IS DISTINCT FROM OLD.created_by OR NEW.created_at IS DISTINCT FROM OLD.created_at
            OR NEW.latest_terms_id IS DISTINCT FROM OLD.latest_terms_id OR NEW.latest_schedule_id IS DISTINCT FROM OLD.latest_schedule_id
            OR NEW.status='DRAFT' OR NEW.version<>OLD.version+1 THEN
            RAISE EXCEPTION 'Approved loan context requires a separate revision workflow' USING ERRCODE='23514';
        END IF;
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER approved_loan_context_frozen BEFORE UPDATE ON shg_loans FOR EACH ROW EXECUTE FUNCTION protect_approved_loan_context();
CREATE TRIGGER loan_allocation_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON loan_allocation_settings
    FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER loan_approval_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON loan_approvals
    FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
