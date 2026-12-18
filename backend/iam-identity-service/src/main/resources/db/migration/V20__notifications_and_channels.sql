CREATE TABLE IF NOT EXISTS iam_notification_message (
    id BIGINT NOT NULL PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    recipient_user_id BIGINT NOT NULL,
    category VARCHAR(32) NOT NULL DEFAULT 'SYSTEM',
    severity VARCHAR(16) NOT NULL DEFAULT 'INFO',
    title VARCHAR(160) NOT NULL,
    content VARCHAR(2000) NOT NULL,
    action_url VARCHAR(512) NULL,
    channel_type VARCHAR(32) NOT NULL DEFAULT 'IN_APP',
    delivery_status VARCHAR(32) NOT NULL DEFAULT 'DELIVERED',
    read_at TIMESTAMP(3) NULL,
    created_by BIGINT NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    INDEX idx_notif_msg_tenant_user_read (tenant_id, recipient_user_id, read_at, id)
);

CREATE TABLE IF NOT EXISTS iam_notification_channel (
    id BIGINT NOT NULL PRIMARY KEY,
    tenant_id BIGINT NOT NULL,
    channel_type VARCHAR(32) NOT NULL,
    channel_name VARCHAR(128) NOT NULL,
    endpoint_url VARCHAR(512) NULL,
    enabled TINYINT(1) NOT NULL DEFAULT 1,
    quiet_hours_start VARCHAR(8) NULL,
    quiet_hours_end VARCHAR(8) NULL,
    updated_by BIGINT NULL,
    created_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at TIMESTAMP(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    UNIQUE KEY uk_notif_channel_tenant_type (tenant_id, channel_type)
);
