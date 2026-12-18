-- DEF-175: honest DLP outcomes. NOT_SCANNED marks inspections without any byte/sample
-- evidence so an empty submission can no longer produce a fabricated PASS.
ALTER TABLE iam_file DROP CHECK ck_iam_file_dlp_status;
ALTER TABLE iam_file
    ADD CONSTRAINT ck_iam_file_dlp_status
    CHECK (dlp_status IN ('PASS', 'MASKED', 'BLOCKED', 'NOT_SCANNED'));
