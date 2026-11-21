CREATE TABLE repayment_evidence_files (
    id UUID PRIMARY KEY,
    draft_id UUID NOT NULL,
    revision_id UUID NOT NULL,
    original_name VARCHAR(200) NOT NULL,
    media_type VARCHAR(30) NOT NULL CHECK (media_type IN ('application/pdf','image/png','image/jpeg')),
    byte_size BIGINT NOT NULL CHECK (byte_size > 0 AND byte_size <= 10485760),
    sha256 VARCHAR(64) NOT NULL CHECK (sha256 ~ '^[0-9a-f]{64}$'),
    created_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY(draft_id,revision_id) REFERENCES repayment_draft_revisions(draft_id,id) ON DELETE RESTRICT,
    UNIQUE(id,sha256)
);
CREATE INDEX ix_repayment_evidence_revision ON repayment_evidence_files(draft_id,revision_id,created_at,id);
CREATE INDEX ix_repayment_evidence_author ON repayment_evidence_files(created_by);
CREATE TABLE repayment_evidence_scan_results (
    id UUID PRIMARY KEY,
    evidence_id UUID NOT NULL UNIQUE,
    sha256 VARCHAR(64) NOT NULL,
    verdict VARCHAR(20) NOT NULL CHECK (verdict IN ('CLEAN','REJECTED')),
    scanner VARCHAR(30) NOT NULL CHECK (scanner='CLAMAV_INSTREAM'),
    requested_by UUID NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    scanned_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY(evidence_id,sha256) REFERENCES repayment_evidence_files(id,sha256) ON DELETE RESTRICT
);
CREATE INDEX ix_repayment_evidence_scanner_actor ON repayment_evidence_scan_results(requested_by);
CREATE TRIGGER repayment_evidence_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON repayment_evidence_files
    FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER repayment_evidence_scan_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON repayment_evidence_scan_results
    FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
