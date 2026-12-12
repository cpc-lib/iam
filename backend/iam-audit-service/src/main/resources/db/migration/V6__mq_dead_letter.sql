-- Owner: iam-audit-service / iam_audit
-- MQ dead-letter ledger: every dead-lettered business message is archived here before
-- the DLQ delivery is acknowledged, so operators can inspect / replay / discard it
-- without losing the broker payload (spec §14.2.4).

CREATE TABLE IF NOT EXISTS iam_mq_dead_letter (
    `id`                 BIGINT UNSIGNED NOT NULL,
    `tenant_id`          BIGINT UNSIGNED NULL COMMENT '从 iam-tenant-id 头解析；缺失时为 NULL（全局运维消息）',
    `queue_name`         VARCHAR(128) NOT NULL COMMENT '死信队列名（<业务队列>.dlq）',
    `message_id`         VARCHAR(128) NOT NULL COMMENT 'AMQP messageId；缺失时由服务端按队列+摘要生成',
    `original_queue`     VARCHAR(128) NULL COMMENT 'x-death.queue：原始业务队列',
    `original_exchange`  VARCHAR(128) NULL COMMENT 'x-death.exchange：原始交换机，重投必须原路返回',
    `routing_key`        VARCHAR(255) NULL COMMENT 'x-death.routing-keys[0]：原始路由键',
    `event_type`         VARCHAR(128) NULL COMMENT 'iam-event-type 头',
    `payload`            MEDIUMTEXT NOT NULL COMMENT '原始消息体（UTF-8）',
    `headers_json`       TEXT NULL COMMENT '除 x-death/x-first-death 外的原始消息头 JSON',
    `error_code`         VARCHAR(128) NULL COMMENT 'x-first-death-reason 或异常类名',
    `error_message`      VARCHAR(1024) NULL COMMENT 'x-exception-message',
    `message_status`     VARCHAR(32) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING / REPLAYED / DISCARDED',
    `replay_count`       INT NOT NULL DEFAULT 0,
    `resolution_note`    VARCHAR(512) NULL COMMENT '人工处置备注',
    `first_seen_at`      DATETIME(3) NOT NULL,
    `last_seen_at`       DATETIME(3) NOT NULL,
    `resolved_at`        DATETIME(3) NULL,
    `resolved_by`        BIGINT UNSIGNED NULL COMMENT '处置人 userId（可信委托上下文）',
    `version`            INT NOT NULL DEFAULT 0,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_mq_dead_letter_message` (`queue_name`, `message_id`),
    KEY `idx_mq_dead_letter_status_seen` (`message_status`, `first_seen_at`),
    KEY `idx_mq_dead_letter_tenant_seen` (`tenant_id`, `first_seen_at`),
    CONSTRAINT `ck_mq_dead_letter_status` CHECK (`message_status` IN ('PENDING', 'REPLAYED', 'DISCARDED')),
    CONSTRAINT `ck_mq_dead_letter_replay_count` CHECK (`replay_count` >= 0 AND `replay_count` <= 20)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci
  COMMENT='MQ 死信消息归档与人工处置台账';
