CREATE EXTENSION IF NOT EXISTS btree_gist;

INSERT INTO permissions(code, description) VALUES
 ('GEOGRAPHY_MANAGE', 'Manage geographical master data'),
 ('MEMBER_CONTACT_VIEW', 'View permitted current member contacts');

ALTER TABLE geographical_units ADD COLUMN created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP;
ALTER TABLE geographical_units ADD COLUMN created_by UUID REFERENCES users(id) ON DELETE RESTRICT;
ALTER TABLE shg_groups ADD COLUMN created_by UUID REFERENCES users(id) ON DELETE RESTRICT;
CREATE INDEX ix_geography_created_by ON geographical_units(created_by);
CREATE INDEX ix_groups_created_by ON shg_groups(created_by);

-- Refuse legacy cycles rather than masking an ambiguous authorization hierarchy.
DO $$ BEGIN
    IF EXISTS (
        WITH RECURSIVE paths AS (
            SELECT id, parent_id, ARRAY[id] AS path, FALSE AS cycle FROM geographical_units
            UNION ALL
            SELECT parent.id, parent.parent_id, paths.path || parent.id, parent.id = ANY(paths.path)
            FROM geographical_units parent JOIN paths ON parent.id = paths.parent_id WHERE NOT paths.cycle
        ) SELECT 1 FROM paths WHERE cycle
    ) THEN RAISE EXCEPTION 'Geography cycles must be repaired before migration' USING ERRCODE = '23514'; END IF;
END $$;

CREATE FUNCTION validate_geography_hierarchy() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    PERFORM id FROM security_policy_lock WHERE id = 1 FOR UPDATE;
    IF NEW.parent_id IS NOT NULL AND EXISTS (
        WITH RECURSIVE ancestors AS (
            SELECT id, parent_id FROM geographical_units WHERE id = NEW.parent_id
            UNION
            SELECT parent.id, parent.parent_id FROM geographical_units parent JOIN ancestors ON parent.id = ancestors.parent_id
        ) SELECT 1 FROM ancestors WHERE id = NEW.id
    ) THEN RAISE EXCEPTION 'Geography cycle is not allowed' USING ERRCODE = '23514'; END IF;
    IF NEW.unit_type <> 'VILLAGE' AND EXISTS (SELECT 1 FROM shg_groups WHERE village_id = NEW.id) THEN
        RAISE EXCEPTION 'A referenced group village must retain its type' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER geography_hierarchy_valid BEFORE INSERT OR UPDATE ON geographical_units
    FOR EACH ROW EXECUTE FUNCTION validate_geography_hierarchy();

CREATE FUNCTION validate_group_village() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM geographical_units WHERE id = NEW.village_id AND unit_type = 'VILLAGE') THEN
        RAISE EXCEPTION 'Group location must be a village' USING ERRCODE = '23514';
    END IF;
    RETURN NEW;
END $$;
CREATE TRIGGER group_village_valid BEFORE INSERT OR UPDATE OF village_id ON shg_groups
    FOR EACH ROW EXECUTE FUNCTION validate_group_village();

CREATE TABLE members (
    id UUID PRIMARY KEY,
    name VARCHAR(200) NOT NULL CHECK (length(btrim(name)) > 0),
    mobile VARCHAR(30),
    alternate_mobile VARCHAR(30),
    address VARCHAR(1000),
    village_id UUID REFERENCES geographical_units(id) ON DELETE RESTRICT,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'INACTIVE', 'EXITED')),
    version BIGINT NOT NULL DEFAULT 0,
    created_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX ix_members_name ON members(name, id);
CREATE INDEX ix_members_village ON members(village_id);
CREATE INDEX ix_members_created_by ON members(created_by);

CREATE TABLE group_memberships (
    id UUID PRIMARY KEY,
    member_id UUID NOT NULL REFERENCES members(id) ON DELETE RESTRICT,
    group_id UUID NOT NULL REFERENCES shg_groups(id) ON DELETE RESTRICT,
    start_date DATE NOT NULL,
    end_date DATE,
    version BIGINT NOT NULL DEFAULT 0,
    created_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CHECK (end_date IS NULL OR end_date > start_date),
    CONSTRAINT membership_pair_no_overlap EXCLUDE USING gist (
        member_id WITH =, group_id WITH =, daterange(start_date, end_date, '[)') WITH &&
    )
);
CREATE INDEX ix_membership_group_dates ON group_memberships(group_id, start_date, end_date);
CREATE INDEX ix_membership_member ON group_memberships(member_id);
CREATE INDEX ix_membership_created_by ON group_memberships(created_by);
