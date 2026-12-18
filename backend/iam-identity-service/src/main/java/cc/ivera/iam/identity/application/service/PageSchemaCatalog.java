package cc.ivera.iam.identity.application.service;

import cc.ivera.iam.identity.domain.model.navigation.PageColumn;
import cc.ivera.iam.identity.domain.model.navigation.PageOperation;
import cc.ivera.iam.identity.domain.model.navigation.PageSchema;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 内置页面元数据目录（离线降级基线）：页面键 → 操作按钮与表格列定义。
 */
final class PageSchemaCatalog {

    private static final Map<String, PageSchema> PAGE_CATALOG = new HashMap<>();

    static {
        PAGE_CATALOG.put("identity-users", new PageSchema(
                "identity-users",
                "用户管理",
                "USER",
                List.of(
                        new PageOperation("btn-create-user", "user:create", "创建用户", "CREATE"),
                        new PageOperation("btn-update-user", "user:update", "编辑用户", "UPDATE"),
                        new PageOperation("btn-disable-user", "user:disable", "停用用户", "DISABLE"),
                        new PageOperation("btn-toggle-status", "user:toggle-status", "启停用户", "UPDATE"),
                        new PageOperation("btn-bind-role", "user:bind-role", "分配角色", "UPDATE"),
                        new PageOperation("btn-reset-password", "user:reset-password", "重置密码", "UPDATE"),
                        new PageOperation("btn-kick-user", "user:kick", "强退会话", "DELETE")
                ),
                List.of(
                        new PageColumn("id", "用户ID", "STRING", true, false),
                        new PageColumn("displayName", "显示名称", "STRING", true, true),
                        new PageColumn("status", "状态", "ENUM", false, true),
                        new PageColumn("createdAt", "创建时间", "DATETIME", true, false)
                )
        ));

        PAGE_CATALOG.put("identity-roles", new PageSchema(
                "identity-roles",
                "角色管理",
                "ROLE",
                List.of(
                        new PageOperation("btn-create-role", "role:create", "创建角色", "CREATE"),
                        new PageOperation("btn-edit-permissions", "role:edit-permissions", "编辑权限", "UPDATE"),
                        new PageOperation("btn-toggle-role", "role:toggle-status", "启停角色", "UPDATE"),
                        new PageOperation("btn-delete-role", "role:delete", "删除角色", "DELETE")
                ),
                List.of(
                        new PageColumn("id", "角色ID", "STRING", true, false),
                        new PageColumn("roleCode", "角色标识", "STRING", true, true),
                        new PageColumn("roleName", "角色名称", "STRING", true, true),
                        new PageColumn("status", "状态", "ENUM", false, true),
                        new PageColumn("createdAt", "创建时间", "DATETIME", true, false)
                )
        ));

        PAGE_CATALOG.put("organization-orgs", new PageSchema(
                "organization-orgs",
                "组织机构",
                "ORGANIZATION",
                List.of(
                        new PageOperation("btn-create-org", "org:create", "创建组织", "CREATE"),
                        new PageOperation("btn-create-child-org", "org:create-child", "添加子部门", "CREATE"),
                        new PageOperation("btn-update-org", "org:update", "编辑组织", "UPDATE"),
                        new PageOperation("btn-toggle-org", "org:toggle-status", "启停组织", "UPDATE"),
                        new PageOperation("btn-delete-org", "org:delete", "删除组织", "DELETE")
                ),
                List.of(
                        new PageColumn("id", "组织ID", "STRING", true, false),
                        new PageColumn("orgName", "组织名称", "STRING", true, true),
                        new PageColumn("status", "状态", "ENUM", false, true),
                        new PageColumn("createdAt", "创建时间", "DATETIME", true, false)
                )
        ));

        PAGE_CATALOG.put("organization-positions", new PageSchema(
                "organization-positions",
                "岗位管理",
                "POSITION",
                List.of(
                        new PageOperation("btn-create-position", "position:create", "新建岗位", "CREATE"),
                        new PageOperation("btn-update-position", "position:update", "编辑岗位", "UPDATE"),
                        new PageOperation("btn-toggle-position", "position:toggle-status", "启停岗位", "UPDATE"),
                        new PageOperation("btn-delete-position", "position:delete", "删除岗位", "DELETE")
                ),
                List.of(
                        new PageColumn("id", "岗位ID", "STRING", true, false),
                        new PageColumn("positionCode", "岗位编码", "STRING", true, true),
                        new PageColumn("positionName", "岗位名称", "STRING", true, true),
                        new PageColumn("status", "状态", "ENUM", false, true)
                )
        ));

        PAGE_CATALOG.put("system-menus", new PageSchema(
                "system-menus",
                "菜单与导航管理",
                "MENU",
                List.of(
                        new PageOperation("btn-create-menu", "menu:create", "新建菜单", "CREATE"),
                        new PageOperation("btn-create-child-menu", "menu:create-child", "新建子菜单", "CREATE"),
                        new PageOperation("btn-update-menu", "menu:update", "编辑菜单", "UPDATE"),
                        new PageOperation("btn-publish-menu", "menu:publish", "发布菜单", "EXECUTE"),
                        new PageOperation("btn-publish-all-menus", "menu:publish-all", "一键发布全部", "EXECUTE"),
                        new PageOperation("btn-toggle-menu", "menu:toggle-status", "启停菜单", "UPDATE"),
                        new PageOperation("btn-delete-menu", "menu:delete", "删除菜单", "DELETE")
                ),
                List.of(
                        new PageColumn("id", "菜单ID", "STRING", true, false),
                        new PageColumn("title", "菜单名称", "STRING", true, true),
                        new PageColumn("menuCode", "菜单编码", "STRING", true, true),
                        new PageColumn("status", "状态", "ENUM", false, true)
                )
        ));

        PAGE_CATALOG.put("organization-teams", new PageSchema(
                "organization-teams",
                "团队管理",
                "TEAM",
                List.of(
                        new PageOperation("btn-create-team", "team:create", "创建团队", "CREATE"),
                        new PageOperation("btn-move-team", "team:move", "移动团队层级", "UPDATE"),
                        new PageOperation("btn-add-team-member", "team:add-member", "添加成员", "UPDATE"),
                        new PageOperation("btn-remove-team-member", "team:remove-member", "移出成员", "DELETE"),
                        new PageOperation("btn-create-team-role", "team:create-role", "团队角色授权", "UPDATE")
                ),
                List.of(
                        new PageColumn("id", "团队ID", "STRING", true, false),
                        new PageColumn("teamName", "团队名称", "STRING", true, true),
                        new PageColumn("status", "状态", "ENUM", false, true),
                        new PageColumn("createdAt", "创建时间", "DATETIME", true, false)
                )
        ));

        PAGE_CATALOG.put("system-dicts", new PageSchema(
                "system-dicts",
                "数据字典",
                "DICT",
                List.of(
                        new PageOperation("btn-create-dict", "dict:create", "新增字典项", "CREATE"),
                        new PageOperation("btn-update-dict", "dict:update", "编辑字典项", "UPDATE"),
                        new PageOperation("btn-delete-dict", "dict:delete", "删除字典项", "DELETE")
                ),
                List.of(
                        new PageColumn("id", "字典ID", "STRING", true, false),
                        new PageColumn("dictCode", "字典编码", "STRING", true, true),
                        new PageColumn("dictName", "字典名称", "STRING", false, true),
                        new PageColumn("updatedAt", "更新时间", "DATETIME", false, true)
                )
        ));

        PAGE_CATALOG.put("tenant-management", new PageSchema(
                "tenant-management",
                "租户管理",
                "TENANT",
                List.of(
                        new PageOperation("btn-update-tenant", "tenant:update", "编辑租户", "UPDATE"),
                        new PageOperation("btn-enable-tenant", "tenant:enable", "启用租户", "UPDATE"),
                        new PageOperation("btn-disable-tenant", "tenant:disable", "停用租户", "UPDATE")
                ),
                List.of(
                        new PageColumn("id", "租户ID", "STRING", true, false),
                        new PageColumn("tenantName", "租户名称", "STRING", true, true),
                        new PageColumn("status", "状态", "ENUM", false, true),
                        new PageColumn("createdAt", "创建时间", "DATETIME", true, false)
                )
        ));

        PAGE_CATALOG.put("system-sessions", new PageSchema(
                "system-sessions",
                "在线会话",
                "SESSION",
                List.of(
                        new PageOperation("btn-revoke-session", "session:revoke", "强制下线", "DELETE")
                ),
                List.of(
                        new PageColumn("sessionId", "会话ID", "STRING", true, false),
                        new PageColumn("subjectId", "用户ID", "STRING", false, true),
                        new PageColumn("status", "状态", "ENUM", false, true),
                        new PageColumn("createdAt", "创建时间", "DATETIME", false, true)
                )
        ));

        PAGE_CATALOG.put("authz-data-scopes", new PageSchema(
                "authz-data-scopes",
                "数据范围",
                "DATA_SCOPE",
                List.of(
                        new PageOperation("btn-create-data-scope", "data-scope:create", "新增数据范围", "CREATE"),
                        new PageOperation("btn-update-data-scope", "data-scope:update", "编辑数据范围", "UPDATE"),
                        new PageOperation("btn-delete-data-scope", "data-scope:delete", "删除数据范围", "DELETE"),
                        new PageOperation("btn-bind-data-scope", "role-permission:replace", "数据范围绑定替换", "UPDATE")
                ),
                List.of(
                        new PageColumn("id", "范围ID", "STRING", true, false),
                        new PageColumn("scopeName", "范围名称", "STRING", true, true),
                        new PageColumn("createdAt", "创建时间", "DATETIME", true, false)
                )
        ));

        PAGE_CATALOG.put("authz-field-policies", new PageSchema(
                "authz-field-policies",
                "字段策略",
                "FIELD_POLICY",
                List.of(
                        new PageOperation("btn-create-field-policy", "field-policy:create", "新增字段策略", "CREATE"),
                        new PageOperation("btn-update-field-policy", "field-policy:update", "编辑字段策略", "UPDATE"),
                        new PageOperation("btn-delete-field-policy", "field-policy:delete", "删除字段策略", "DELETE"),
                        new PageOperation("btn-bind-field-policy", "role-permission:replace", "字段策略绑定替换", "UPDATE")
                ),
                List.of(
                        new PageColumn("id", "策略ID", "STRING", true, false),
                        new PageColumn("policyName", "策略名称", "STRING", true, true),
                        new PageColumn("createdAt", "创建时间", "DATETIME", true, false)
                )
        ));

        PAGE_CATALOG.put("shares", new PageSchema(
                "shares",
                "资源分享",
                "SHARE",
                List.of(
                        new PageOperation("btn-create-share", "share:create", "发起分享", "CREATE"),
                        new PageOperation("btn-revoke-share", "share:revoke", "撤销分享", "REVOKE")
                ),
                List.of(
                        new PageColumn("id", "分享ID", "STRING", true, false),
                        new PageColumn("resourceId", "资源ID", "STRING", true, true),
                        new PageColumn("targetType", "目标类型", "ENUM", false, true),
                        new PageColumn("targetId", "目标ID", "STRING", false, false),
                        new PageColumn("status", "状态", "ENUM", false, true),
                        new PageColumn("expireTime", "过期时间", "DATETIME", true, false)
                )
        ));

        PAGE_CATALOG.put("files", new PageSchema(
                "files",
                "文件管理",
                "FILE",
                List.of(
                        new PageOperation("btn-upload-file", "file:upload", "上传文件", "UPLOAD"),
                        new PageOperation("btn-download-file", "file:download", "下载文件", "DOWNLOAD"),
                        new PageOperation("btn-delete-file", "file:delete", "删除文件", "DELETE")
                ),
                List.of(
                        new PageColumn("id", "文件ID", "STRING", true, false),
                        new PageColumn("fileName", "文件名", "STRING", true, true),
                        new PageColumn("fileSize", "大小", "INTEGER", true, false),
                        new PageColumn("status", "状态", "ENUM", false, true),
                        new PageColumn("createdAt", "创建时间", "DATETIME", true, false)
                )
        ));

        PAGE_CATALOG.put("audit-logs", new PageSchema(
                "audit-logs",
                "审计日志",
                "AUDIT",
                List.of(
                        new PageOperation("btn-verify-audit-chain", "audit:verify", "校验审计链", "EXECUTE"),
                        new PageOperation("btn-read-audit-retention", "audit:retention-read", "查看保留策略", "EXECUTE"),
                        new PageOperation("btn-update-audit-retention", "audit:retention-update", "调整保留策略", "UPDATE")
                ),
                List.of(
                        new PageColumn("id", "日志ID", "STRING", true, false),
                        new PageColumn("actorId", "操作人ID", "STRING", false, true),
                        new PageColumn("action", "操作动作", "STRING", true, true),
                        new PageColumn("resourceType", "资源类型", "STRING", false, true),
                        new PageColumn("createdAt", "记录时间", "DATETIME", true, false)
                )
        ));

        PAGE_CATALOG.put("outbox-events", new PageSchema(
                "outbox-events",
                "Outbox 死信重投",
                "OUTBOX_EVENT",
                List.of(
                        new PageOperation("btn-replay-outbox-event", "outbox-event:replay", "重投事件", "EXECUTE"),
                        new PageOperation("btn-grant-outbox-budget", "outbox-event:grant-budget", "追加重投额度", "EXECUTE"),
                        new PageOperation("btn-discard-outbox-event", "outbox-event:discard", "放弃事件", "DELETE")
                ),
                List.of(
                        new PageColumn("id", "Outbox ID", "STRING", true, false),
                        new PageColumn("eventType", "事件类型", "STRING", true, true),
                        new PageColumn("aggregateType", "聚合类型", "STRING", false, true),
                        new PageColumn("aggregateVersion", "聚合版本", "NUMBER", false, true),
                        new PageColumn("retryCount", "失败次数", "NUMBER", false, true),
                        new PageColumn("manualReplayCount", "人工重投", "NUMBER", false, true),
                        new PageColumn("status", "状态", "STRING", false, true),
                        new PageColumn("lastErrorCode", "失败原因", "STRING", false, true),
                        new PageColumn("createdAt", "创建时间", "DATETIME", true, false)
                )
        ));

        PAGE_CATALOG.put("mq-dead-letters", new PageSchema(
                "mq-dead-letters",
                "MQ 死信管理",
                "MQ_DEAD_LETTER",
                List.of(
                        new PageOperation("btn-replay-dead-letter", "mq-dead-letter:replay", "重投消息", "EXECUTE"),
                        new PageOperation("btn-discard-dead-letter", "mq-dead-letter:discard", "丢弃消息", "DELETE")
                ),
                List.of(
                        new PageColumn("id", "死信ID", "STRING", true, false),
                        new PageColumn("queueName", "死信队列", "STRING", true, true),
                        new PageColumn("originalQueue", "原始队列", "STRING", false, true),
                        new PageColumn("routingKey", "原始路由键", "STRING", false, true),
                        new PageColumn("errorCode", "失败原因", "STRING", false, true),
                        new PageColumn("status", "处置状态", "ENUM", false, true),
                        new PageColumn("firstSeenAt", "首次进入", "DATETIME", true, false)
                )
        ));

        PAGE_CATALOG.put("system-jobs", new PageSchema(
                "system-jobs",
                "调度中心",
                "JOB",
                List.of(
                        new PageOperation("btn-trigger-job", "job:trigger", "立即执行", "EXECUTE"),
                        new PageOperation("btn-pause-job", "job:pause", "暂停任务", "UPDATE"),
                        new PageOperation("btn-resume-job", "job:resume", "恢复任务", "UPDATE")
                ),
                List.of(
                        new PageColumn("id", "任务ID", "STRING", true, false),
                        new PageColumn("jobCode", "任务代码", "STRING", true, true),
                        new PageColumn("jobName", "任务名称", "STRING", true, true),
                        new PageColumn("cronExpression", "Cron 表达式", "STRING", false, false),
                        new PageColumn("status", "状态", "ENUM", false, true),
                        new PageColumn("description", "描述", "STRING", false, false),
                        new PageColumn("lastExecutionTime", "上次执行时间", "DATETIME", true, false),
                        new PageColumn("nextExecutionTime", "下次执行时间", "DATETIME", true, false)
                )
        ));

        PAGE_CATALOG.put("identity-approvals", new PageSchema(
                "identity-approvals",
                "权限审批流",
                "APPROVAL",
                List.of(
                        new PageOperation("btn-submit-approval", "approval:submit", "发起权限申请", "CREATE"),
                        new PageOperation("btn-approve-request", "approval:approve", "批准申请", "UPDATE"),
                        new PageOperation("btn-reject-request", "approval:reject", "驳回申请", "UPDATE"),
                        new PageOperation("btn-return-request", "approval:return", "退回审批", "UPDATE"),
                        new PageOperation("btn-transfer-request", "approval:transfer", "转办审批", "UPDATE"),
                        new PageOperation("btn-add-sign-request", "approval:add-sign", "加签审批", "UPDATE"),
                        new PageOperation("btn-cancel-request", "approval:cancel", "撤回申请", "DELETE")
                ),
                List.of(
                        new PageColumn("id", "申请单ID", "STRING", true, false),
                        new PageColumn("applicantUserId", "申请人ID", "STRING", false, true),
                        new PageColumn("requestType", "申请类型", "ENUM", false, true),
                        new PageColumn("targetName", "目标名称", "STRING", true, true),
                        new PageColumn("durationHours", "有效时长(h)", "INTEGER", true, false),
                        new PageColumn("status", "审批状态", "ENUM", false, true),
                        new PageColumn("createdAt", "提交时间", "DATETIME", true, false)
                )
        ));

        PAGE_CATALOG.put("identity-leave-requests", new PageSchema(
                "identity-leave-requests",
                "请假申请管理",
                "LEAVE_REQUEST",
                List.of(
                        new PageOperation("btn-submit-leave", "approval:submit", "发起请假", "CREATE"),
                        new PageOperation("btn-approve-leave", "approval:approve", "同意请假", "UPDATE"),
                        new PageOperation("btn-reject-leave", "approval:reject", "驳回请假", "UPDATE"),
                        new PageOperation("btn-cancel-leave", "approval:cancel", "撤销请假", "DELETE")
                ),
                List.of(
                        new PageColumn("id", "业务单号", "STRING", true, false),
                        new PageColumn("leaveType", "请假类型", "ENUM", false, true),
                        new PageColumn("workingDays", "请假工作日", "INTEGER", true, false),
                        new PageColumn("status", "业务状态", "ENUM", false, true),
                        new PageColumn("createdAt", "提交时间", "DATETIME", true, false)
                )
        ));

        PAGE_CATALOG.put("workflow-models", new PageSchema(
                "workflow-models",
                "审批流程设计器",
                "WORKFLOW_MODEL",
                List.of(
                        new PageOperation("btn-create-workflow", "workflow-model:create", "新建流程模型", "CREATE"),
                        new PageOperation("btn-edit-workflow", "workflow-model:update", "编辑流程图", "UPDATE"),
                        new PageOperation("btn-validate-workflow", "workflow-model:validate", "安全体检", "EXECUTE"),
                        new PageOperation("btn-publish-workflow", "workflow-model:publish", "发布部署", "EXECUTE"),
                        new PageOperation("btn-manage-routes", "workflow-model:update-route", "配置审批路由", "UPDATE")
                ),
                List.of(
                        new PageColumn("modelKey", "流程编码", "STRING", true, true),
                        new PageColumn("modelName", "流程名称", "STRING", true, true),
                        new PageColumn("status", "发布状态", "ENUM", false, true),
                        new PageColumn("latestVersion", "已部署版本", "INTEGER", true, false),
                        new PageColumn("updatedAt", "更新时间", "DATETIME", true, false)
                )
        ));

        PAGE_CATALOG.put("authz-abac-policies", new PageSchema(
                "authz-abac-policies",
                "ABAC 条件策略",
                "ABAC_POLICY",
                List.of(
                        new PageOperation("btn-create-abac", "abac:create", "新建条件策略", "CREATE"),
                        new PageOperation("btn-evaluate-abac", "abac:evaluate", "策略仿真推演", "EXECUTE")
                ),
                List.of(
                        new PageColumn("id", "策略ID", "STRING", true, false),
                        new PageColumn("policyCode", "策略编码", "STRING", true, true),
                        new PageColumn("policyName", "策略名称", "STRING", true, true),
                        new PageColumn("resourceType", "资源类型", "STRING", false, true),
                        new PageColumn("action", "动作", "STRING", false, true),
                        new PageColumn("effect", "策略效果", "ENUM", false, true),
                        new PageColumn("status", "状态", "ENUM", false, true)
                )
        ));

        PAGE_CATALOG.put("authz-sod-policies", new PageSchema(
                "authz-sod-policies",
                "职责分离 (SoD)",
                "SOD_POLICY",
                List.of(
                        new PageOperation("btn-create-sod", "sod:create", "新建互斥策略", "CREATE"),
                        new PageOperation("btn-evaluate-sod", "sod:evaluate", "冲突检测验证", "EXECUTE")
                ),
                List.of(
                        new PageColumn("id", "策略ID", "STRING", true, false),
                        new PageColumn("policyCode", "策略编码", "STRING", true, true),
                        new PageColumn("policyName", "策略名称", "STRING", true, true),
                        new PageColumn("enforcementMode", "执行模式", "ENUM", false, true),
                        new PageColumn("severity", "风险等级", "ENUM", false, true),
                        new PageColumn("status", "状态", "ENUM", false, true)
                )
        ));
    }

    private PageSchemaCatalog() {
    }

    static Optional<PageSchema> find(String pageKey) {
        return Optional.ofNullable(PAGE_CATALOG.get(pageKey));
    }
}
