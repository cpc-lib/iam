# HANDOFF.md — 企业级 IAM 与动态授权平台工程交接手册

**交付版本**：V2.9 Production-Hardened Release（`D-1 ~ D-25`、`DEF-001 ~ DEF-200` 全部闭环、`SPEC 48` 全栈 100% 闭环）

**最后更新时间**：2026-12-16

**构建状态**：后端全部 33 个 Maven 模块 `mvn -f backend/pom.xml compile` 与 `mvn -f backend/pom.xml test` 通过（含分层架构、XML 租户谓词、Controller 路径覆盖、Flyway 版本唯一性及安全回归测试）· 前端 `pnpm@9.15.0` `run lint` 零告警 / `run build` / `run test` 全通过

---

## 1. 交付范围总结

本工程已实现 [`docs/spec/spec.md`](file:///d:/release/iam/docs/spec/spec.md)（SPEC 01 ~ SPEC 48 核心契约）定义的企业级多租户 IAM 平台能力，覆盖 9 大业务微服务 + API 网关 + 框架 Starter 层 + React/AntD 管理控制台。最新一轮演进已完成：

- **多租户隔离与安全基线（`DEF-150 ~ DEF-168`）**：内容拥有权证明秒传（`DEF-150`）、MyBatis XML 显式 `tenant_id` 强制谓词与构建期静态门禁 `TenantPredicateFence`（`DEF-151`/`DEF-162`）、Controller 路径覆盖门禁 `ControllerPathCoverageFence`（`DEF-160`）、Flyway 版本唯一性门禁 `FlywayVersionUniquenessFence`（`DEF-166`）、平台管理员根租户强绑定与保留角色码隔离（`DEF-167`）、服务间 HMAC-SHA256 租户范围内部凭据（`DEF-164`），以及基于 Outbox + MQ 本地投影表彻底消除 `iam-auth-service` → `iam-identity-service` 跨库 SQL 视图（`DEF-168`，`V13__login_identity_projection.sql`）。
- **统一审计、合规诚实化与死信治理（`DEF-171` / `DEF-175` / `DEF-180`）**：`iam-audit-spring-boot-starter` 统一审计客户端 + `iam-audit-service` 每租户 `SELECT ... FOR UPDATE` 原子 SHA-256 防篡改摘要链/链校验、按租户保留周期清理与 SIEM 外发；Outbox 死信治理面覆盖全部 5 个生产方（`auth`/`sharing`/`identity`/`authorization`/`workflow`）；平台作用域（`tenant=0`）MQ 死信独立入口；SoD / DLP / 冷归档 / DR 演练 / 水印密钥全面 Fail-Closed 诚实化。
- **用户多部门与多岗位任职解耦（`DEF-173 ②`）**：`iam-identity-service` 新增 `V16__user_department_assignments.sql`（`iam_user_department` + 存量回填）与 5 个 `/admin/v1/users/{userId}/assignments*` 端点（Expand-Contract Phase 1 同步主部门镜像列、Fail-Closed 远端目标校验）；`iam-organization-service` 支持 `includeSecondary` 成员查询与岗位在用防删（`409 IAM_POSITION_IN_USE`）；审批流支持显式 `applicantDepartmentId` 路由；`iam-common-core` `DataScopeSqlCompiler` 支持多部门集合 `DEPT` / `PRIMARY_DEPT` / `DEPT_AND_CHILDREN` 参数化编译（空集 Fail-Closed `1=0`）。
- **核心 RBAC / 分享 / 团队 / 工作台与在线模拟器闭环（`DEF-174` / `DEF-178` / `DEF-181`）**：修复网关 `/admin/v1/roles/permissions/catalog` 路由缺陷并落地前端角色「菜单可见性 + 后端 API 操作权限」一体化编辑器；落地字段级分享授权 UI（对接 `GET /admin/v1/resources/{resourceId}/fields`）、数据范围与字段策略全量 CRUD（`GET/POST/PUT/DELETE /admin/v1/data-scopes` 与 `/admin/v1/field-policies`，含权限版本递增/缓存驱逐/统一审计及前端编辑与删除）与团队/团队角色持久化只读接口（`GET /admin/v1/teams`、`GET /admin/v1/teams/{teamId}/roles`）；升级工作台真实统计指标（含服务端导航元数据裁剪）、登录页租户记忆与账号类型自动识别，以及后端 `POST /admin/v1/authorization/simulate` 与前端「在线授权模拟器（Policy Simulator）」。
- **租户级限流、强制改密、JIT 临时授权与个人中心（`DEF-170 ①` / `DEF-173 ④` / `DEF-176 ②` / `DEF-179 ③`）**：`iam-gateway` 新增基于已验签 `tenantId` 的 `TenantRateLimitGlobalFilter`（Fail-Closed 返回 429 `IAM_TENANT_RATE_LIMIT_EXCEEDED`，`prod` 默认开启）；管理员重置密码全链路置为 `RESET_REQUIRED`，登录返回 `passwordResetRequired=true` 并在前端强制弹窗改密后原子转回 `ACTIVE`；角色绑定全栈贯通可选 `expireAt`（JIT 临时授权）；前端新增员工自助个人中心 `/profile`（资料与多部门任职、有效角色、在线设备会话管理与权限申请）。
- **平台租户套餐、跨租户菜单与 API 权限治理（`SPEC 48` Phase 1 + Phase 2）**：`iam-identity-service` 新增 `V17__platform_tenant_governance_and_menu_entitlement.sql`、三因子 Fail-Closed `PlatformAdminGuard`、纯 XML `PlatformGovernanceMapper` 与 `/admin/v1/platform/**` 控制面端点，支持标准套餐/自定义菜单单分片原子下发、级联角色菜单回收、套餐 `dryRun` 预演与一键批量同步（`POST /admin/v1/platform/tenant-packages/{packageId}/sync`），并在回收菜单时自动联动 `iam-authorization-service` 内部端点 `POST /internal/v1/authorization/tenants/{tenantId}/sync-entitlement` 同步裁剪后端 API 权限绑定与驱逐决策缓存；前端 `TenantsPage.tsx` 落地「分配菜单」「菜单套餐管理与批量同步」治理流。
- **租户安全基线、硬配额与解约擦除、Saga 引导、受邀激活及双工作空间/i18n（`DEF-170 ③` / `DEF-172` / `DEF-173 ③④` / `DEF-179` / `DEF-182 ①③`）**：`TenantBootstrapUseCase` 重构为三阶段 Saga（消除 DB 事务内远端 HTTP 调用并在失败时自动补偿为 `SUSPENDED`）；`iam-identity-service` 新增 `V18__tenant_policy_and_quota.sql` 与 `V19__tenant_offboarding_and_user_invitations.sql`，落地租户写时硬配额（`403 IAM_TENANT_QUOTA_EXCEEDED`）、租户解约冷静期/合规快照/擦除状态机、员工停用 JML 角色与任职原子回收、批量 CSV 用户导入导出以及 `INVITED` 一次性 SHA-256 令牌邀请激活（`/activate`）；前端 `BasicLayout` 落地服务端驱动的「平台运营 / 租户管理」工作空间切换器与 `zh-CN / en-US` 国际化切换。
- **服务间熔断舱壁、访问认证与目录自注册、OIDC/TOTP/API Key（`DEF-170 ②` / `DEF-176 ①③` / `DEF-169 Phase 1`）**：`iam-common-web` 新增 Fail-Closed `InterServiceResilienceGuard`（熔断器 + 并发舱壁）接入 `InternalRestClientFactory`，`iam-common-observability` 扩展 OTLP 链路导出与采样配置；`iam-authorization-service` 新增 `V16__access_certification_campaigns.sql`、声明式权限目录自注册端点 `POST /internal/v1/authorization/tenants/{tenantId}/catalog/register` 与定期访问认证活动 `/admin/v1/authorization/certifications/**`；`iam-auth-service` 新增 `V14__totp_mfa_and_service_api_keys.sql`、标准 `GET /.well-known/openid-configuration`、RFC 6238 TOTP MFA（`/api/v1/auth/mfa/totp/**`）与仅存 SHA-256 哈希的 Service Account API Key（`/admin/v1/auth/api-keys/**`）；前端 `ProfilePage` 接入 TOTP 与 API 密钥管理，`ExplainPage` 接入定期访问认证面板。
- **统一消息通知中心、受控外部访客分享与 Keyset 游标分页（`DEF-177` / `DEF-182 ②`）**：`iam-common-core` 新增 `CursorPageCodec`/`CursorPageResult`，落地用户（`/admin/v1/users/cursor`）、审计（`/admin/v1/audit/logs/cursor`）与站内信的 `O(log N)` Keyset 游标分页；`iam-identity-service` 新增 `V20__notifications_and_channels.sql`、统一消息通知中心（`/api/v1/notifications/**`、`/admin/v1/notifications/**`）及顶栏通知抽屉；`iam-sharing-service` 新增 `V10__guest_share_links.sql`、受控外部访客分享链接（`/api/v1/shares/guest-links/**` 与网关限流公开验证 `/api/v1/public/guest-shares/verify`，支持限时/限次/提取码哈希/强制水印）及前端 `SharesPage` 访客链接面板。
- **全局自然人跨租户身份、JML 离职交接与 OIDC/PKCE/外部 IdP/SCIM 2.0（`DEF-173 ①` / `DEF-169 Phase 2`）**：`iam-identity-service` 新增 `V21__global_person_membership_and_handover.sql`（`iam_global_person`、`iam_user_tenant_membership`、`iam_offboarding_handover_task`）及 `/api/v1/memberships/me`、`/admin/v1/users/{userId}/global-membership`、`/admin/v1/users/{userId}/offboarding-handover`；`iam-auth-service` 新增 `V15__oidc_clients_federation_and_scim.sql`、RFC 7636 PKCE S256 校验、OIDC 客户端与 `/api/v1/oauth2/authorize|token`、外部 IdP 联邦 `/admin/v1/auth/identity-providers/**` 与 RFC 7643 `GET /scim/v2/ServiceProviderConfig`；前端 `ProfilePage` 接入跨租户归属与 OIDC/SSO 外部身份源管理面板。

---

## 2. 后端微服务清单与端口/数据库映射

| 服务名称 | 模块路径 | 默认端口 | 归属数据库 | 核心职责 |
| :--- | :--- | :---: | :--- | :--- |
| **iam-gateway** | [`backend/iam-gateway`](file:///d:/release/iam/backend/iam-gateway/pom.xml) | `8080` | —（连接 Redis） | 外部身份头无条件清洗、ES256 `at+jwt` 验签、Redis 会话围栏、IP 与租户级令牌桶限流（`TenantRateLimitGlobalFilter`）、下游签名委托头签发、OWASP 安全响应头与全量路由转发（含 `/admin/v1/roles/permissions/catalog` 与 `/admin/v1/platform/**`） |
| **iam-auth-service** | [`backend/iam-auth-service`](file:///d:/release/iam/backend/iam-auth-service/pom.xml) | `8081` | `iam_auth` | 登录认证（Argon2id + 失败窗口锁定）、本地登录身份投影表（`iam_auth_login_identity`，无跨库视图）、ES256 JWT 与 256-bit Refresh Token 轮换、60s 登录确认与孤儿会话回收、`RESET_REQUIRED` 强制改密与自助改密、`/.well-known/jwks.json` 与 `/.well-known/openid-configuration`、RFC 6238 TOTP MFA、Service Account API Key、WebAuthn/Passkey 加密断言验证与 Outbox 治理 |
| **iam-identity-service** | [`backend/iam-identity-service`](file:///d:/release/iam/backend/iam-identity-service/pom.xml) | `8082` | `iam_identity` | 租户管理（平台三因子鉴权通道 + 套餐与跨租户菜单授权治理 `V17` + 冷启动 Bootstrap）、用户/多部门多岗位任职（`iam_user_department`）/角色（含 JIT `expireAt`）/菜单/字典管理、服务端驱动 UI 元数据（`NavSchema`/`PageSchema`/`FieldSchema`）、SoD 策略、权限审批流（支持显式部门路由）、登录投影 Outbox 发布与统一审计埋点 |
| **iam-organization-service** | [`backend/iam-organization-service`](file:///d:/release/iam/backend/iam-organization-service/pom.xml) | `8083` | `iam_organization` | 组织机构树（物化路径 + 软删守卫）、部门成员（支持 `includeSecondary` 主兼岗视图）、岗位管理（在用防删 `409 IAM_POSITION_IN_USE`）、内部任职目标校验、持久化团队列表与团队角色（Team Role）生命周期 |
| **iam-authorization-service** | [`backend/iam-authorization-service`](file:///d:/release/iam/backend/iam-authorization-service/pom.xml) | `8084` | `iam_authorization` | 多源授权合并引擎（RBAC + TeamRole + Share + ABAC）、权限目录只读/自注册与角色权限替换、角色删改联动 `permissionVersion` 缓存失效、定期访问认证活动（`/admin/v1/authorization/certifications/**`）、数据范围/字段策略/资源字段持久化列表、计划工件、决策解释与在线授权模拟器（`POST /admin/v1/authorization/simulate`）、ABAC Condition DSL 求值与 Outbox 治理 |
| **iam-sharing-service** | [`backend/iam-sharing-service`](file:///d:/release/iam/backend/iam-sharing-service/pom.xml) | `8085` | `iam_sharing` | 资源共享持久化查询/创建/续分享/撤销（事务性 Outbox + 统一审计）、支持 `USER`/`TEAM`/`ROLE`/`TEAM_ROLE`、字段级分享授权（`iam_resource_share_field`）、`FOLDER_INHERITED` 与 `COLLECTION`、单调纪元 `projectionEpoch` + 可选 Seata 协同 |
| **iam-file-service** | [`backend/iam-file-service`](file:///d:/release/iam/backend/iam-file-service/pom.xml) | `8086` | `iam_file` | 租户内所有权证明秒传、S3/RustFS 标准 SigV4 分片直传与流式哈希校验、引用级下载/预览授权、外置密钥动态签名水印、DLP（诚实 `NOT_SCANNED` 语义）/容灾演练实测录入、宽限期孤儿对象回收与 Stale Purging 幂等续跑 |
| **iam-audit-service** | [`backend/iam-audit-service`](file:///d:/release/iam/backend/iam-audit-service/pom.xml) | `8087` | `iam_audit` | 统一审计事件与认证审计消费、每租户原子 SHA-256 防篡改摘要链及链校验（`/admin/v1/audit/chain-verification`）、租户保留周期策略与定时清理、SIEM 外发、租户/平台双作用域 MQ 死信治理、OLAP 聚合统计与 Parquet → RustFS 冷归档导出 |
| **iam-job-service** | [`backend/iam-job-service`](file:///d:/release/iam/backend/iam-job-service/pom.xml) | `8088` | `iam_job` | 平台共享分布式 Cron 作业调度（Redis 分布式锁 + DB 历史去重 + `initiator_tenant_id` 取证）、手动触发/暂停/恢复、执行历史；对接下游分享过期/孤儿会话/存储配额对账端点 |
| **iam-workflow-service** | [`backend/iam-workflow-service`](file:///d:/release/iam/backend/iam-workflow-service/pom.xml) | `8089` | `iam_workflow` | 双引擎多级审批工作流（Flowable 7 / 自研 Native 零 Flowable 装配）、BPMN 设计与安全校验、路由绑定、会签/或签/退回/转办/加签/抄送、SLA 超时扫描与 `iam_wf_callback_outbox` 管理端点 |

---

## 3. 前端管理控制台（`frontend/iam-admin-ui`）页面清单

前端采用 React 18 + TypeScript + Ant Design 5 + Zustand 构建，严格锁定 `pnpm@9.15.0` 管理依赖，页面位于 [`frontend/iam-admin-ui/src/pages/`](file:///d:/release/iam/frontend/iam-admin-ui/src/pages)：

- 认证与工作台：`/login`（`LoginPage.tsx`，支持 `?tenant=` / 记住租户 / 账号类型自动识别）、`/activate`（`ActivateAccountPage.tsx`，受邀账号一次性令牌激活设密）、`/dashboard`（`DashboardPage.tsx`，真实用户/角色/团队/分享/待审批指标 + 服务端导航裁剪）、`/profile`（`ProfilePage.tsx`，员工自助个人中心：资料与多部门任职、有效角色、在线会话设备管理、权限申请、双因素认证 TOTP 与 API 密钥管理）；顶部栏内置服务端驱动的「平台运营 / 租户管理」工作空间切换器与 `zh-CN / en-US` 国际化切换
- 身份与权限治理：`/identity/users`（含多部门多岗位任职管理）、`/identity/roles`（含「菜单可见性 + 后端 API 操作权限」一体化抽屉）、`/identity/menus`、`/identity/approvals`（含发起部门路由）
- 组织与架构：`/organization/orgs`（含主岗/含兼岗成员视图）、`/organization/positions`、`/organization/teams`（持久化团队与团队角色加载）
- 授权与合规策略：`/authorization/data-scopes`、`/authorization/field-policies`、`/authorization/resource-fields`、`/authorization/abac-policies`、`/authorization/sod-policies`、`/authorization/explain`（含在线授权模拟器 Policy Simulator + 历史决策解释 + 定期访问认证活动面板）
- 流程与资源：`/workflow/models`、`/sharing/shares`（含字段级分享授权配置）、`/files`
- 审计与系统运维：`/audit/logs`（含摘要链校验与保留策略配置）、`/system/jobs`、`/system/sessions`、`/system/dicts`、`/system/tenants`（含 SPEC 48 租户菜单分配与菜单套餐管理抽屉）、`/system/tenant-bootstrap`、`/system/dead-letters`（含本租户/平台作用域切换）、`/system/outbox-events`（覆盖全部 5 个 Outbox 来源）

---

## 4. 构建验证与静态门禁指令

每次修改交付前必须全量通过以下验证（Windows 环境下前端统一经 `npx.cmd -y pnpm@9.15.0` 执行）：

```powershell
# 1. 后端全模块编译（33 模块）
mvn -f backend/pom.xml compile

# 2. 后端全量测试（含 ArchUnit 分层、XML 租户谓词、Controller 路径覆盖、Flyway 版本唯一性围栏）
mvn -f backend/pom.xml test

# 3. 前端 ESLint 零告警、类型检查、生产打包与自动化契约测试
npx.cmd -y pnpm@9.15.0 -C frontend/iam-admin-ui run lint
npx.cmd -y pnpm@9.15.0 -C frontend/iam-admin-ui run build
npx.cmd -y pnpm@9.15.0 -C frontend/iam-admin-ui run test

# 4. 格式与空白差异检查
git diff --check
```

---

## 5. 部署、生产门禁与后续演进交接

- **环境变量与编排**：
  - 环境变量模板：[`deploy/.env.example`](file:///d:/release/iam/deploy/.env.example)（所有生产密钥均按 Fail-Closed 强制注入，禁止默认弱口令）。
  - 基础设施编排：[`deploy/docker-compose.yml`](file:///d:/release/iam/deploy/docker-compose.yml)（MySQL 8.4 + Redis 7 + RabbitMQ 3.13 + RustFS + Nacos + Seata，管理端口默认绑定 `127.0.0.1`，建库脚本位于 [`deploy/mysql/init/01-init-databases.sql`](file:///d:/release/iam/deploy/mysql/init/01-init-databases.sql)）。
  - 全栈应用编排：[`deploy/docker-compose.app.yml`](file:///d:/release/iam/deploy/docker-compose.app.yml)（默认 `SPRING_PROFILES_ACTIVE=prod`，配合 [`backend.Dockerfile`](file:///d:/release/iam/deploy/docker/backend.Dockerfile) 与 [`frontend.Dockerfile`](file:///d:/release/iam/deploy/docker/frontend.Dockerfile)）。
  - 上线前必查清单：[`docs/PRODUCTION-READINESS-CHECKLIST.md`](file:///d:/release/iam/docs/PRODUCTION-READINESS-CHECKLIST.md)。
- **投产前外部环境硬门禁**（详见 [`ISSUE.md`](file:///d:/release/iam/ISSUE.md) §3 与 §35.10）：
  1. 真实 MySQL 8.4 独立双库/多分片验证：`iam-auth` `V13` 登录投影回填与 `DROP VIEW`、`V14` TOTP/API Key 表与 `V15` OIDC/IdP 表、`iam-identity` `V16` 多部门任职回填、`V17` 平台菜单母版/套餐迁移、`V18` 租户安全策略/配额表、`V19` 解约状态机/邀请令牌表、`V20` 通知中心表与 `V21` 全局自然人/离职交接表、`iam-authorization` `V16` 访问认证活动表、`iam-sharing` `V10` 外部访客分享链接表、无谓词广播与 ds0 共享热点压测。
  2. 真实 RabbitMQ / Redis / RustFS / SIEM Webhook 端到端链路验证：登录投影同步、统一审计 WORM 摘要链高并发锁竞争、内部服务范围令牌下发与轮换。
  3. 外部 KMS/HSM 密钥托管（`DEC-002`）与跨站 Cookie 策略确认（`DEC-008`）。
- **数据库下一迁移基线**：
  - `iam-identity-service`：`V22__...`、`iam-auth-service`：`V16__...`、`iam-authorization-service`：`V17__...`、`iam-sharing-service`：`V11__...`、`iam-file-service`：`V9__...`、`iam-organization-service`：`V7__...`、`iam-job-service`：`V5__...`、`iam-workflow-service`：`V9__...`（`ISSUE.md` §35 全部 17 项 + 全服务统一审计 100% 闭环）。
