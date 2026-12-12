-- Owner: iam-authorization-service / iam_authorization
-- 新增 DISCARDED 终态：与 auth/sharing 保持同一状态机，starter 的共享 XML 假定三库一致。
-- 同时放开 ck_outbox_status 的状态取值；三库表达式必须逐字一致（OutboxSchemaParityTest 强校验）。

ALTER TABLE sys_outbox_event DROP CHECK ck_outbox_status;

ALTER TABLE sys_outbox_event
    ADD CONSTRAINT ck_outbox_status
        CHECK (event_status IN ('PENDING', 'CLAIMED', 'PUBLISHED', 'DEAD', 'DISCARDED'));
