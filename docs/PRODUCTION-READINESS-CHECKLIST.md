# 上线前配置检查清单

> 适用范围：执行 DEF-001 ~ DEF-127 修复后的 `iam` 生产部署。
> 依据：`ISSUE.md` 第 4 ~ 20 章、`AGENTS.md` 安全红线、`deploy/docker-compose*.yml`、各服务 `application-prod.yml`。
> 使用方式：逐项勾选；标注 **阻塞** 的条目未完成时不得上线。

---

## 1. 部署配置（阻塞）

### 1.1 应用 Profile 与授权开关

- [ ] `SPRING_PROFILES_ACTIVE=prod`（compose 已默认 prod，仍建议在 `.env` 显式固定）
- [ ] 确认生产实例未设置 `IAM_AUTHORIZATION_ENFORCEMENT_ENABLED=false`
- [ ] 确认 `iam.security.authorization.enabled=true` 已由 `application-prod.yml` 生效
- [ ] `IAM_AUTHORIZATION_DECISION_URL` 指向 `http://iam-authorization:8084/internal/v1/authorization/check-by-code`（或生产实际地址）

### 1.2 必填密钥（缺失将导致启动失败或 Fail-Closed）

| 变量 | 要求 | 校验方式 |
| :--- | :--- | :--- |
| `MYSQL_ROOT_PASSWORD` | 强随机，禁止默认值 | 不得等于 `CHANGE_ME_*` |
| `IAM_DB_PASSWORD` | 强随机，不得与 root 相同 | 应用使用 `iam_app` 账户 |
| `REDIS_PASSWORD` | 强随机 | `redis-cli -a "$REDIS_PASSWORD" ping` 返回 PONG |
| `RABBITMQ_USER` / `RABBITMQ_PASS` | 非 guest 弱口令 | 管理台可登录 |
| `RUSTFS_ACCESS_KEY` / `RUSTFS_SECRET_KEY` | 强随机 | 文件上传冒烟通过 |
| `NACOS_AUTH_TOKEN` | Base64，解码后 ≥ 32 字节 | Nacos 控制台需登录 |
| `NACOS_AUTH_IDENTITY_KEY` / `NACOS_AUTH_IDENTITY_VALUE` | 身份值强随机 | 同上 |
| `IAM_INTERNAL_SERVICE_TOKEN` | ≥ 16 字符，所有服务一致 | 内部端点带 token 可访问 |
| `IAM_BOOTSTRAP_TOKEN` | ≥ 32 字符 | 未携带时 bootstrap 返回 403 |
| `IAM_GATEWAY_DELEGATION_PRIVATE_KEY_PEM` | EC P-256 PKCS#8 私钥 PEM | 网关委托令牌签发启动成功 |
| `IAM_AUTH_CRYPTO_ACCESS_TOKEN_PRIVATE_KEY_PEM` | EC P-256 PKCS#8 私钥 PEM | 认证服务签发 ES256 访问令牌成功 |
| `IAM_AUTH_CRYPTO_REFRESH_TOKEN_HMAC_SECRET` | ≥ 32 字符强随机 | 刷新令牌签发与轮换正常 |

- [ ] `.env` 中无任何 `CHANGE_ME_*` 残留：`Select-String -Path deploy\.env -Pattern "CHANGE_ME"`
- [ ] `IAM_SEED_DEMO_ACCOUNTS=false`（生产禁止加载演示账号）
- [ ] 如已用旧初始化脚本建过 `superadmin`，已改密或删除

### 1.3 网络与暴露面

- [ ] MySQL / Redis / RabbitMQ / RustFS / Nacos 仅绑定 `127.0.0.1`（compose 已配置，主机侧复核 `netstat -ano | findstr :3306`）
- [ ] 仅网关 `8080` 与 UI `3000`（或反代）对公网开放
- [ ] Redis `protected-mode yes` 且设置 `requirepass`
- [ ] Nacos `NACOS_AUTH_ENABLE=true`
- [ ] MySQL `MYSQL_ROOT_HOST=127.0.0.1`，业务使用 `iam_app` 最小权限账户

### 1.4 网关

- [ ] `IAM_GATEWAY_CORS_ALLOWED_ORIGIN_PATTERNS` 收窄为真实前端域名，禁止 `*`
- [ ] 如位于反向代理/NLB 之后，`IAM_GATEWAY_LOGIN_RATE_LIMIT_TRUSTED_PROXIES` 配置为代理网段 CIDR；直连部署保持为空
- [ ] 网关访问令牌验签：`IAM_GATEWAY_ACCESS_AUTHENTICATION_JWKS_URI=http://iam-auth:8081/.well-known/jwks.json`，`IAM_GATEWAY_ACCESS_AUTHENTICATION_JWKS_ALLOWED_HOSTS=iam-auth`
- [ ] 下游服务委托令牌验签：`IAM_DELEGATION_JWKS_URI=http://iam-gateway:8080/internal/v1/gateway/delegation-jwks.json`，`IAM_DELEGATION_JWKS_ALLOWED_HOSTS=iam-gateway`
- [ ] `IAM_DELEGATION_JWKS_ALLOW_HTTP=true` 与 `IAM_GATEWAY_ACCESS_AUTHENTICATION_JWKS_ALLOW_HTTP=true` 仅用于容器内网明文；若链路有 TLS，改为 `false` 并换成 https 地址

---

## 2. 权限数据初始化（阻塞）

> 授权拦截器按 `resource + operation` 查 PDP。生产环境未配置对应编码时，写操作一律 403（Fail-Closed）。

### 2.1 生成编码清单

在仓库根目录执行，输出即为需要落库的资源/操作全集：

```powershell
Get-ChildItem backend -Recurse -Filter *.java |
  Select-String -Pattern '@RequirePermission\(resource = "([^"]+)", operation = "([^"]+)"\)' |
  ForEach-Object { "$($_.Matches[0].Groups[1].Value)/$($_.Matches[0].Groups[2].Value)" } |
  Sort-Object -Unique
```

- [ ] 清单已导出并归档
- [ ] 每个编码均存在于 `iam_resource`（code 唯一、status 启用）
- [ ] 每个操作均存在于 `iam_operation`（code 唯一、status 启用）
- [ ] 已建立 `iam_permission` 关联（resource + operation）
- [ ] 已通过 `iam_role_permission` 将权限授予对应角色

### 2.2 关键资源编码（至少覆盖）

| 资源 code | 操作（示例） | 授权对象 |
| :--- | :--- | :--- |
| `tenant` | `read/update/enable/disable` | 平台管理员 |
| `user` / `role` / `menu` | 以扫描结果为准 | 租户管理员 |
| `approval` | `submit/cancel/approve/reject` | 申请人 / 审批人 |
| `sod-policy` | `create/update/evaluate` | 安全管理员 |
| `dict` | `create/update/delete` | 平台管理员 |
| `organization` / `department` / `team` / `position` | 以扫描结果为准 | 组织管理员 |
| `share` | `create/revoke/reshare` | 业务用户 |
| `file` / `file-governance` | 以扫描结果为准 | 文件管理员 |
| `job` | `execute/pause/resume` | 运维管理员 |
| `outbox-event` | `read/replay/grant-budget/discard` | 运维管理员（`read` 供排查看板；`replay`、`grant-budget`、`discard` 三者风险递增，建议分别单授，`discard` 仅授予值班主管，见 spec §14.2.5/§14.2.6） |
| `mq-dead-letter` | `read/replay/discard` | 运维管理员（MQ 消费死信人工介入，见 spec §14.2.4） |
| `workflow-model` | `create/update/publish/disable/create-route/update-route/delete-route/validate/preview-route` | 流程管理员 |
| `workflow-task` | 以扫描结果为准 | 审批人 |
| `session` | `revoke` | 安全管理员 |
| `audit-analytics` | `archive-export` | 审计管理员 |
| `abac-policy` / `data-scope` / `field-policy` / `resource-field` / 角色绑定类 | 以扫描结果为准 | 授权管理员 |

### 2.3 验证矩阵

- [ ] 普通用户调用 `POST /admin/v1/users` → 403
- [ ] 普通用户调用 `POST /api/v1/approvals/{id}/approve` → 403
- [ ] 普通用户调用 `POST /api/v1/sod-policies/{id}/status` → 403
- [ ] 未授权用户调用 `PUT /admin/v1/tenants/{id}` → 403
- [ ] 有授权管理员调用同类接口 → 2xx
- [ ] PDP 不可用时写接口返回 503（可临时停 iam-authorization 验证）

---

## 3. 数据与引导

- [ ] 数据库为空时，通过 `POST /admin/v1/tenants/bootstrap` 创建首个租户与管理员
  - 请求头：`X-IAM-Bootstrap-Token: <IAM_BOOTSTRAP_TOKEN>`
  - 初始密码 ≥ 15 位，禁止复用演示口令
- [ ] 引导完成后轮换 `IAM_BOOTSTRAP_TOKEN` 并重启身份服务
- [ ] 确认 Flyway 迁移全部成功（各服务启动日志无 `FlywayException`）
- [ ] 已有数据卷的手工确认：`iam_app` 账户存在且拥有 9 个业务库权限

---

## 4. 启动后冒烟

- [ ] 9 个服务 + 网关 + UI 全部 `healthy`
- [ ] `GET /actuator/health` 返回 `UP`（仅 health/info 暴露）
- [ ] 登录成功，响应不含明文令牌日志
- [ ] 登录失败 5 次触发 15 分钟锁定（DEF-036）
- [ ] 携带伪造 `X-Forwarded-For` 连续登录，限流仍生效（DEF-050）
- [ ] 刷新令牌重放触发会话族吊销
- [ ] 文件上传/下载、分享创建/撤销、工作流提交/审批主链路可用
- [ ] 审计日志可查询，`limit` 被钳制在 500 以内
- [ ] Outbox 死信重投入口可用：`GET /admin/v1/auth/outbox-events` 与 `GET /admin/v1/sharing/outbox-events` 返回 200（无数据时为空列表，说明台账可访问）；无 `outbox-event:replay` 的用户调用 `POST .../{id}/replay` 返回 403；对同一 DEAD 事件重复重投超过预算（默认 3 次）返回 `409 IAM_OUTBOX_REPLAY_BUDGET_EXHAUSTED`
- [ ] Outbox 追加额度入口可用：无 `outbox-event:grant-budget` 的用户调用 `POST .../{id}/budget-grant` 返回 403；`grantedReplays` 超过单次上限（默认 5）返回 400；累计追加超过单事件上限（默认 20）返回 `409 IAM_OUTBOX_REPLAY_BUDGET_CAP_EXCEEDED`
- [ ] Outbox 放弃入口可用：无 `outbox-event:discard` 的用户调用 `POST .../{id}/discard` 返回 403；对同一事件重复放弃返回 `409 IAM_OUTBOX_EVENT_NOT_DEAD`；放弃后事件不再出现在 DEAD 列表且 `sys_outbox_event.event_status='DISCARDED'`
- [ ] MQ 死信管理入口可用：`GET /admin/v1/audit/dead-letters` 返回 200；人为投递毒消息后可查到 `PENDING` 记录并成功 `POST .../{id}/discard`（spec §14.2.4）
- [ ] 服务端页面元数据全覆盖：`GET /admin/v1/navigation/page-schemas/{pageKey}` 对 `identity-users`、`system-dicts`、`tenant-management`、`system-sessions`、`authz-data-scopes`、`authz-field-policies`、`organization-teams`、`workflow-models`、`outbox-events`、`mq-dead-letters` 均返回 200；用缺少对应权限的账号登录，这些页面的写按钮必须不可见（若可见说明 `hasOperation` 传的是 `btn-*` 而非 `resource:action`，见 spec §20 与 DEF-146/147）

---

## 5. 已知残余风险（需书面接受或排期）

> ISSUE.md 中 DEF-001 ~ DEF-147 的**全部安全与工程缺陷已闭环**。本节记录生产前置运维确认事项。

| 编号/事项 | 说明 | 建议 |
| :--- | :--- | :--- |
| 审计冷归档管线（原 DEF-052） | ✅ 已落地真实 Parquet→RustFS 导出管线；未配置时 Fail-Closed 返回 `503 IAM_AUDIT_ARCHIVE_NOT_CONFIGURED`，已配置时返回真实导出摘要（含 `exportedCount` 与 `storageTarget`） | 上线前确认 prod 的 RustFS `iam-audit-cold-archive` bucket 与 `RUSTFS_*` 凭据就绪；prod 默认 `iam.audit.archive.enabled=true`，可用 `IAM_AUDIT_ARCHIVE_ENABLED=false` 关闭 |
| Outbox `DEAD` 人工处置闭环（DEF-138 ~ DEF-142 / `DEC-012`） | ✅ 四段式出口：`{id}/replay` 重投（预算默认 3 次）→ `{id}/budget-grant` 追加额度（单次 ≤5、单事件累计 ≤20）→ `{id}/discard` 放弃为终态 `DISCARDED`（保留审计、不删行） | 重投≠修根因：每次重投前必须先看 `lastErrorCode`；放弃是"承认 MQ 无法修复"，必须同步完成业务侧数据补偿，否则业务事实永久缺失。新增 Outbox 使用方须按 spec §14.2.5 检查清单同步迁移列/状态约束、三个写端点、网关路由与前端 `OUTBOX_SOURCES`；放弃端点的请求/响应/校验/审计细节见 spec §14.2.6 |
| Outbox `DEAD` 无自动兜底 | `DEAD` 为终态，relay 不再扫描，也不会自动清理，只能人工重投；`PUBLISHED` 记录按保留期清理 | 需对 `iam.outbox.delivery{result="dead"}` 计数与 relay 侧 `dead` 日志配置告警（relay 已暴露 `iam.outbox.claimed` / `iam.outbox.delivery` / `iam.outbox.delivery.duration`），避免事件长期滞留无人处置 |

- [x] 审计冷归档管线已实现并通过后端全量测试；如需关闭导出，设置 `IAM_AUDIT_ARCHIVE_ENABLED=false` 并重启审计服务

---

## 6. 回滚与应急

- [ ] 保留上一版本镜像 tag（`IAM_IMAGE_TAG`）
- [ ] 保留数据库备份与 Flyway 版本记录
- [ ] 紧急关闭授权仅允许在安全负责人审批后执行：设置 `IAM_AUTHORIZATION_ENFORCEMENT_ENABLED=false` 并重启，同时记录事件与恢复时间
- [ ] 回滚后复核：`.env` 密钥未被回退为默认值、端口绑定仍为 `127.0.0.1`

---

## 7. 命令速查

```powershell
# compose 配置校验（需先注入必填环境变量）
docker compose -f deploy/docker-compose.yml -f deploy/docker-compose.app.yml config --quiet

# 残留默认值扫描
Select-String -Path deploy\.env -Pattern "CHANGE_ME"

# 弱口令/默认 token 扫描（应无输出）
Select-String -Path deploy\docker-compose*.yml -Pattern "dev-internal-service-token|Admin@123456"

# 权限编码清单
Get-ChildItem backend -Recurse -Filter *.java |
  Select-String -Pattern '@RequirePermission\(resource = "([^"]+)", operation = "([^"]+)"\)' |
  ForEach-Object { "$($_.Matches[0].Groups[1].Value)/$($_.Matches[0].Groups[2].Value)" } |
  Sort-Object -Unique
```
