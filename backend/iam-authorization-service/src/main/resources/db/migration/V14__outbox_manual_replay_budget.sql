-- Owner: iam-authorization-service / iam_authorization
-- 人工重投预算：记录每条 Outbox 事件被运维重投的次数，用于熔断"无效重投"。
-- 该服务当前未暴露 Outbox 管理端点，但 starter 的共享 XML 会读取该列，故表结构必须对齐。
-- 不加 CHECK 约束：sys_outbox_event 的 CHECK 集合由 OutboxSchemaParityTest 跨库保持一致。

ALTER TABLE sys_outbox_event
    ADD COLUMN manual_replay_count INT UNSIGNED NOT NULL DEFAULT 0
        COMMENT '人工重投次数（达到上限后拒绝继续重投，需先修根因）'
        AFTER retry_count;
