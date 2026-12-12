-- Owner: iam-authorization-service / iam_authorization
-- 受控追加人工重投额度：starter 的共享 XML 会读取该列，故表结构必须与其他服务对齐。
-- 不加 CHECK 约束：sys_outbox_event 的 CHECK 集合由 OutboxSchemaParityTest 跨库保持一致。

ALTER TABLE sys_outbox_event
    ADD COLUMN manual_replay_budget INT UNSIGNED NOT NULL DEFAULT 0
        COMMENT '运维受控追加的人工重投额度（与 iam.outbox.admin.max-manual-replays 相加生效）'
        AFTER manual_replay_count;
