-- Owner: iam-sharing-service / iam_sharing
-- 受控追加人工重投额度：把"预算耗尽后只能 DBA 改库"变成受权限保护、可审计的接口能力。
-- 单独列而非重置 manual_replay_count，保留"已被人工重投过几次"的审计事实。
-- 不加 CHECK 约束：sys_outbox_event 的 CHECK 集合由 OutboxSchemaParityTest 跨库保持一致。

ALTER TABLE sys_outbox_event
    ADD COLUMN manual_replay_budget INT UNSIGNED NOT NULL DEFAULT 0
        COMMENT '运维受控追加的人工重投额度（与 iam.outbox.admin.max-manual-replays 相加生效）'
        AFTER manual_replay_count;
