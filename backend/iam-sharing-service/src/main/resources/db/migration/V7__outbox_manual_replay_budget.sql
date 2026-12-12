-- Owner: iam-sharing-service / iam_sharing
-- 人工重投预算：记录每条 Outbox 事件被运维重投的次数，用于熔断"无效重投"。
-- 不加 CHECK 约束：sys_outbox_event 的 CHECK 集合由 OutboxSchemaParityTest 跨库保持一致。

ALTER TABLE sys_outbox_event
    ADD COLUMN manual_replay_count INT UNSIGNED NOT NULL DEFAULT 0
        COMMENT '人工重投次数（达到上限后拒绝继续重投，需先修根因）'
        AFTER retry_count;
