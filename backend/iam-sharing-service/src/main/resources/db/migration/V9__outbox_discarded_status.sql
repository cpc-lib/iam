-- Owner: iam-sharing-service / iam_sharing
-- 新增 DISCARDED 终态：单事件追加额度达到上限后仍反复失败，说明重投无法修复，
-- 需要一条"承认放弃、转人工数据补偿"的受控出口，避免事件永久卡在 DEAD。
-- 同时放开 ck_outbox_status 的状态取值；三库表达式必须逐字一致（OutboxSchemaParityTest 强校验）。

ALTER TABLE sys_outbox_event DROP CHECK ck_outbox_status;

ALTER TABLE sys_outbox_event
    ADD CONSTRAINT ck_outbox_status
        CHECK (event_status IN ('PENDING', 'CLAIMED', 'PUBLISHED', 'DEAD', 'DISCARDED'));
