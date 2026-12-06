INSERT INTO permissions(code,description) VALUES ('PASSWORD_RESET_ISSUE','Issue and revoke assisted account recovery grants with organization authority');
CREATE TABLE password_reset_grants (
 id UUID PRIMARY KEY,user_id UUID NOT NULL REFERENCES users(id),token_hash VARCHAR(64) NOT NULL UNIQUE CHECK(token_hash ~ '^[0-9a-f]{64}$'),
 user_version BIGINT NOT NULL,user_authorization_version BIGINT NOT NULL,issued_by UUID NOT NULL REFERENCES users(id),issuer_authorization_version BIGINT NOT NULL,
 issued_at TIMESTAMPTZ NOT NULL,expires_at TIMESTAMPTZ NOT NULL,reason VARCHAR(1000) NOT NULL CHECK(length(btrim(reason))>0),
 CHECK(user_id<>issued_by),CHECK(expires_at>issued_at AND expires_at<=issued_at+INTERVAL '60 minutes')
);
CREATE INDEX reset_grants_target ON password_reset_grants(user_id,issued_at DESC,id);
CREATE TABLE password_reset_endings (
 grant_id UUID PRIMARY KEY REFERENCES password_reset_grants(id),outcome VARCHAR(20) NOT NULL CHECK(outcome IN ('REDEEMED','REVOKED')),
 ended_by UUID NOT NULL REFERENCES users(id),ended_at TIMESTAMPTZ NOT NULL
);
CREATE FUNCTION validate_password_reset_grant() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
 PERFORM 1 FROM users WHERE id=NEW.user_id FOR UPDATE;
 IF NOT EXISTS(SELECT 1 FROM users WHERE id=NEW.user_id AND active AND version=NEW.user_version AND authorization_version=NEW.user_authorization_version)
  OR EXISTS(SELECT 1 FROM password_reset_grants g WHERE g.user_id=NEW.user_id AND NOT EXISTS(SELECT 1 FROM password_reset_endings e WHERE e.grant_id=g.id)) THEN
  RAISE EXCEPTION 'Recovery grant must retain current account and supersede pending grants' USING ERRCODE='23514'; END IF;
 RETURN NEW;
END $$;
CREATE TRIGGER reset_grant_valid BEFORE INSERT ON password_reset_grants FOR EACH ROW EXECUTE FUNCTION validate_password_reset_grant();
CREATE FUNCTION require_password_reset_completion() RETURNS TRIGGER LANGUAGE plpgsql AS $$
DECLARE g password_reset_grants%ROWTYPE;
BEGIN
 SELECT * INTO g FROM password_reset_grants WHERE id=NEW.grant_id;
 IF NEW.outcome='REDEEMED' AND (NEW.ended_by<>g.user_id OR NEW.ended_at>=g.expires_at OR NOT EXISTS(
   SELECT 1 FROM users WHERE id=g.user_id AND active AND NOT must_change_password AND version=g.user_version+1 AND authorization_version=g.user_authorization_version+1)) THEN
  RAISE EXCEPTION 'Recovery redemption must atomically rotate the current credential' USING ERRCODE='23514'; END IF;
 RETURN NULL;
END $$;
CREATE CONSTRAINT TRIGGER reset_completion_valid AFTER INSERT ON password_reset_endings DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION require_password_reset_completion();
CREATE TRIGGER reset_grant_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON password_reset_grants FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
CREATE TRIGGER reset_ending_retained BEFORE UPDATE OR DELETE OR TRUNCATE ON password_reset_endings FOR EACH STATEMENT EXECUTE FUNCTION reject_financial_snapshot_mutation();
