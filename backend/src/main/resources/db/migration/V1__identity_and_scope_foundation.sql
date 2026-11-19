-- No accounts or role entitlements are created automatically.
CREATE TABLE users (
    id UUID PRIMARY KEY,
    login_normalized VARCHAR(150) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT FALSE,
    preferred_language VARCHAR(2) NOT NULL DEFAULT 'en' CHECK (preferred_language IN ('en', 'ta')),
    authorization_version BIGINT NOT NULL DEFAULT 0 CHECK (authorization_version >= 0),
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK (login_normalized = lower(btrim(login_normalized)) AND length(login_normalized) > 0),
    CHECK (length(password_hash) >= 60)
);

CREATE TABLE roles (
    id UUID PRIMARY KEY,
    code VARCHAR(60) NOT NULL UNIQUE,
    display_name VARCHAR(150) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    version BIGINT NOT NULL DEFAULT 0
);
CREATE TABLE permissions (
    code VARCHAR(60) PRIMARY KEY,
    description VARCHAR(250) NOT NULL
);
CREATE TABLE role_permissions (
    role_id UUID NOT NULL REFERENCES roles(id) ON DELETE RESTRICT,
    permission_code VARCHAR(60) NOT NULL REFERENCES permissions(code) ON DELETE RESTRICT,
    PRIMARY KEY (role_id, permission_code)
);
CREATE INDEX ix_role_permissions_permission ON role_permissions(permission_code);
CREATE TABLE user_roles (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    role_id UUID NOT NULL REFERENCES roles(id) ON DELETE RESTRICT,
    valid_from TIMESTAMPTZ NOT NULL,
    valid_to TIMESTAMPTZ,
    granted_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    CHECK (valid_to IS NULL OR valid_to > valid_from)
);
CREATE INDEX ix_user_roles_user_validity ON user_roles(user_id, valid_from, valid_to);
CREATE INDEX ix_user_roles_role ON user_roles(role_id);
CREATE INDEX ix_user_roles_grantor ON user_roles(granted_by);

-- Group/geography identity is needed here to enforce real scope foreign keys.
-- Business write APIs and hierarchy transition rules remain closed.
CREATE TABLE geographical_units (
    id UUID PRIMARY KEY,
    parent_id UUID REFERENCES geographical_units(id) ON DELETE RESTRICT,
    unit_type VARCHAR(30) NOT NULL,
    code VARCHAR(60) NOT NULL UNIQUE,
    name VARCHAR(200) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CHECK (parent_id IS NULL OR parent_id <> id)
);
CREATE INDEX ix_geographical_units_parent ON geographical_units(parent_id);
CREATE TABLE shg_groups (
    id UUID PRIMARY KEY,
    code VARCHAR(60) NOT NULL UNIQUE,
    name VARCHAR(200) NOT NULL,
    registration_reference VARCHAR(150),
    formation_date DATE,
    village_id UUID NOT NULL REFERENCES geographical_units(id) ON DELETE RESTRICT,
    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT'
        CHECK (status IN ('DRAFT', 'ACTIVE', 'INACTIVE', 'CLOSURE_PENDING', 'CLOSED')),
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX ix_shg_groups_geography_status ON shg_groups(village_id, status);

-- Scope binds an exact dated user-role grant, not a user independently of role.
CREATE TABLE user_group_assignments (
    id UUID PRIMARY KEY,
    user_role_id UUID NOT NULL REFERENCES user_roles(id) ON DELETE RESTRICT,
    group_id UUID NOT NULL REFERENCES shg_groups(id) ON DELETE RESTRICT,
    valid_from TIMESTAMPTZ NOT NULL,
    valid_to TIMESTAMPTZ,
    granted_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    CHECK (valid_to IS NULL OR valid_to > valid_from)
);
CREATE INDEX ix_group_assignments_role_validity ON user_group_assignments(user_role_id, valid_from, valid_to);
CREATE INDEX ix_group_assignments_group ON user_group_assignments(group_id);
CREATE INDEX ix_group_assignments_grantor ON user_group_assignments(granted_by);
CREATE TABLE user_geography_assignments (
    id UUID PRIMARY KEY,
    user_role_id UUID NOT NULL REFERENCES user_roles(id) ON DELETE RESTRICT,
    geographical_unit_id UUID NOT NULL REFERENCES geographical_units(id) ON DELETE RESTRICT,
    include_descendants BOOLEAN NOT NULL DEFAULT FALSE,
    valid_from TIMESTAMPTZ NOT NULL,
    valid_to TIMESTAMPTZ,
    granted_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    CHECK (valid_to IS NULL OR valid_to > valid_from)
);
CREATE INDEX ix_geography_assignments_role_validity ON user_geography_assignments(user_role_id, valid_from, valid_to);
CREATE INDEX ix_geography_assignments_unit ON user_geography_assignments(geographical_unit_id);
CREATE INDEX ix_geography_assignments_grantor ON user_geography_assignments(granted_by);
CREATE TABLE user_organization_assignments (
    id UUID PRIMARY KEY,
    user_role_id UUID NOT NULL REFERENCES user_roles(id) ON DELETE RESTRICT,
    valid_from TIMESTAMPTZ NOT NULL,
    valid_to TIMESTAMPTZ,
    granted_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    CHECK (valid_to IS NULL OR valid_to > valid_from)
);
CREATE INDEX ix_organization_assignments_role_validity ON user_organization_assignments(user_role_id, valid_from, valid_to);
CREATE INDEX ix_organization_assignments_grantor ON user_organization_assignments(granted_by);

CREATE TABLE audit_logs (
    id UUID PRIMARY KEY,
    actor_id UUID REFERENCES users(id) ON DELETE RESTRICT,
    action VARCHAR(100) NOT NULL,
    entity_type VARCHAR(100) NOT NULL,
    entity_id UUID NOT NULL,
    reason TEXT NOT NULL CHECK (length(btrim(reason)) > 0),
    role_snapshot JSONB NOT NULL DEFAULT '[]'::jsonb,
    scope_snapshot JSONB NOT NULL DEFAULT '{}'::jsonb,
    safe_changes JSONB NOT NULL DEFAULT '{}'::jsonb,
    correlation_id UUID,
    occurred_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX ix_audit_entity_time ON audit_logs(entity_type, entity_id, occurred_at);
CREATE INDEX ix_audit_actor_time ON audit_logs(actor_id, occurred_at);
CREATE FUNCTION reject_audit_mutation() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'audit_logs is append-only';
END;
$$;
CREATE TRIGGER audit_logs_append_only
    BEFORE UPDATE OR DELETE OR TRUNCATE ON audit_logs
    FOR EACH STATEMENT EXECUTE FUNCTION reject_audit_mutation();

INSERT INTO roles(id, code, display_name) VALUES
 ('00000000-0000-0000-0000-000000000001', 'ADMIN', 'Admin'),
 ('00000000-0000-0000-0000-000000000002', 'SHG_LEADER', 'SHG Leader'),
 ('00000000-0000-0000-0000-000000000003', 'SHG_MEMBER', 'SHG Member'),
 ('00000000-0000-0000-0000-000000000004', 'CO', 'CO'),
 ('00000000-0000-0000-0000-000000000005', 'ASSISTANT', 'Assistant'),
 ('00000000-0000-0000-0000-000000000006', 'CRP', 'CRP');
INSERT INTO permissions(code, description) VALUES
 ('GROUP_VIEW', 'View permitted groups'), ('GROUP_CREATE', 'Create groups'),
 ('GROUP_UPDATE', 'Update permitted groups'), ('GROUP_ASSIGN', 'Manage permitted scope assignments'),
 ('MEMBER_VIEW', 'View permitted member information'), ('MEMBER_CREATE', 'Register members'),
 ('MEMBER_UPDATE', 'Update permitted members'), ('LOAN_VIEW', 'View permitted loans'),
 ('LOAN_CREATE', 'Register bank loans'), ('LOAN_UPDATE', 'Update permitted loan terms'),
 ('REPAYMENT_RECORD', 'Submit repayment information'), ('REPAYMENT_VERIFY', 'Verify repayments'),
 ('REPAYMENT_APPROVE', 'Approve verified repayments'), ('REPAYMENT_REJECT', 'Reject repayments'),
 ('REMINDER_SEND', 'Send permitted reminders'), ('FOLLOWUP_RECORD', 'Record follow-up activities'),
 ('REPORT_VIEW', 'View permitted reports'), ('REPORT_EXPORT', 'Export permitted reports'),
 ('LOAN_CLOSURE_REQUEST', 'Request loan closure'), ('LOAN_CLOSURE_APPROVE', 'Approve loan closure'),
 ('USER_MANAGE', 'Manage permitted user accounts'), ('ROLE_MANAGE', 'Manage delegated roles and permissions');
