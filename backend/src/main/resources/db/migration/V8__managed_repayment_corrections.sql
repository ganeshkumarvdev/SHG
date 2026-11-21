INSERT INTO permissions(code,description) VALUES
 ('REPAYMENT_MANAGE','Correct retained repayment drafts in explicitly assigned groups');

-- Every retained facts author is a contributor, even when another person submits.
CREATE OR REPLACE FUNCTION prevent_payment_self_review() RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF EXISTS(SELECT 1 FROM repayment_submissions s JOIN repayment_drafts d ON d.id=s.draft_id
        WHERE s.id=NEW.submission_id AND (s.submitted_by=NEW.reviewed_by OR d.created_by=NEW.reviewed_by
            OR EXISTS(SELECT 1 FROM repayment_draft_revisions r
                WHERE r.draft_id=d.id AND r.created_by=NEW.reviewed_by))) THEN
        RAISE EXCEPTION 'Payment contributors cannot review that payment' USING ERRCODE='23514';
    END IF;
    RETURN NEW;
END $$;
