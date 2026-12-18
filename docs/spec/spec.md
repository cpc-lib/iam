# IAM Platform & Dynamic Authorization 统一架构与业务规格说明书

> - **版本标识**：`v3.0.0-RELEASE`（与当前仓库代码基线 `1.10.1-SNAPSHOT` 100% 同步）
> - **权威地位**：本仓库最高优先级系统架构与接口契约规格文档；配套协作规范见 [`AGENTS.md`](file:///d:/release/iam/AGENTS.md)，决策台账见 [`ISSUE.md`](file:///d:/release/iam/ISSUE.md)。
> - **核心架构准则**：`Permission As Data` · `Default Deny & Fail-Closed` · `Multi-Tenant Hard Isolation` · `Business-Approval Physical Isolation` · `Lossless 64-bit Decimal ID`

---

## 目录

1. [系统定位、技术基线与微服务边界](#1-系统定位技术基线与微服务边界)
2. [DDD 六边形分层、持久层与多租户硬隔离](#2-ddd-六边形分层持久层与多租户硬隔离)
3. [统一 API 契约、幂等性与网关可信委托](#3-统一-api-契约幂等性与网关可信委托)
4. [身份认证、凭据治理与会话安全](#4-身份认证凭据治理与会话安全)
5. [租户治理、组织架构与岗位主数据](#5-租户治理组织架构与岗位主数据)
6. [动态菜单与服务端驱动 UI（无权限即不渲染）](#6-动态菜单与服务端驱动-ui无权限即不渲染)
7. [统一授权引擎（RBAC / TeamRole / ShareACL / ABAC / 行列安全）](#7-统一授权引擎rbac--teamrole--shareacl--abac--行列安全)
8. [业务申请单与审批单物理隔离架构](#8-业务申请单与审批单物理隔离架构)
9. [请假业务域与工作日计算规格](#9-请假业务域与工作日计算规格)
10. [Flowable 7 引擎、钉钉式 + BPMN 2.0 双模设计器与统一审批工作台](#10-flowable-7-引擎钉钉式--bpmn-20-双模设计器与统一审批工作台)
11. [资源共享、企业文件、防篡改审计与作业调度](#11-资源共享企业文件防篡改审计与作业调度)
12. [容器化部署、Outbox 可靠投递与质量门禁](#12-容器化部署outbox-可靠投递与质量门禁)

---

## 1. 系统定位、技术基线与微服务边界

### 1.1 冻结技术栈基线

| 层面 | 组件与冻结版本 |
| :--- | :--- |
| 后端运行时 | Java 21 · Spring Boot `3.5.0` · Spring Cloud `2025.0.0` · Spring Cloud Alibaba `2025.0.0.0` |
| 持久层与分库 | MySQL 8.4 · MyBatis-Plus `3.5.16`（100% XML Mapper）· Flyway · ShardingSphere `5.5.2` |
| 工作流引擎 | Flowable `7.2.0`（BPMN 2.0） |
| 缓存、消息与存储 | Redis 7 + Redisson `4.6.1` · RabbitMQ 3.13 · RustFS (S3 / AWS SDK v2 `2.29.52`) · Nacos 2.3 · Seata 1.7 |
| 安全与加密 | Nimbus JOSE+JWT `10.9.1` (ES256) · Argon2id · BouncyCastle `1.85.2` |
| 前端工程 | React `18.3` · TypeScript `5.8` · Vite `6.3` · Ant Design `5.24` · Tailwind CSS `4.1` · Zustand `5.0` · `bpmn-js 18.33` · `pnpm@9.15.0` |
| 架构守护 | ArchUnit `1.4.2`（`LayeredArchitectureRules`）· 租户谓词围栏 · Controller 路径围栏 · Flyway 唯一性围栏 |

### 1.2 微服务与网关边界矩阵

| 模块 | 默认端口 | 物理库 | 核心职责 |
| :--- | :---: | :--- | :--- |
| `iam-gateway` | `8080` | — | 统一入口、限流、ES256 Access Token 验签、网关委托签名（Delegation JWT）与路由转发 |
| `iam-auth-service` | `8081` | `iam_auth` | 账号密码（Argon2id）/ WebAuthn / TOTP MFA / OIDC IdP 登录、双令牌签发、HttpOnly Refresh Cookie、会话交付确认、Redis 会话围栏与强退 |
| `iam-identity-service` | `8082` | `iam_identity` | 租户生命周期与套餐、用户与多部门任职、角色与 SoD 策略、动态菜单与 UI 元数据、权限审批申请单、**请假业务申请单（`iam_leave_request`）**、通知中心 |
| `iam-organization-service` | `8083` | `iam_organization` | 组织机构/部门树（闭包表防环）、独立岗位（`Position`）主数据、项目团队（`Team`）与成员 |
| `iam-authorization-service` | `8084` | `iam_authorization` | 统一 PDP 决策引擎、角色 API 权限目录、团队角色、ABAC Condition DSL、7 类行级数据范围、列级字段脱敏（TypedMasker）与 Explain 决策解释 |
| `iam-sharing-service` | `8085` | `iam_sharing` | 跨主体细粒度资源共享（Instance / Folder / Collection）、访客外链、传递性重分享防越权、投影纪元（Projection Epoch） |
| `iam-file-service` | `8086` | `iam_file` | Web Worker 哈希秒传、S3/RustFS 分片直传与 CAS 合并、可见/隐式数字水印、DLP/病毒检查与冷归档 |
| `iam-audit-service` | `8087` | `iam_audit` | 防篡改哈希链审计日志、校验与归档导出 |
| `iam-job-service` | `8088` | `iam_job` | 分布式定时任务、孤儿会话对账与死信巡检 |
| `iam-workflow-service` | `8089` | `iam_workflow` | Flowable 7 BPMN 模型建模/体检/发布、审批路由绑定、多级串行/会签/或签/条件分流/退回/转办/加签/抄送与审批回调 Outbox |
| `iam-admin-ui` | `3000` (Nginx) / `5173` (Dev) | — | 服务端元数据驱动管理与业务工作台（Nginx 代理 `/api/`、`/admin/` 至 `iam-gateway`，禁止缓存 `/index.html`） |

---

## 2. DDD 六边形分层、持久层与多租户硬隔离

1. **四层包结构与单向依赖**：
   - `domain`：纯 Java 聚合/值对象/枚举/领域服务，零 Spring/MyBatis/SQL 依赖；
   - `application`：`*UseCase` 与 `port.out.*` 接口，不依赖 `infrastructure` 与 Spring MVC；`@Transactional` 类禁止 `final`；
   - `infrastructure`：MyBatis-Plus `*Mapper` 接口、`*Row`、`Jdbc*Repository`、`@Configuration` 与外部适配；
   - `interfaces`：REST `*Controller` 与 `*Request`/`*Response` DTO，仅调用 `*UseCase`。
2. **100% 纯 XML 持久化**：
   - 严禁 `JdbcTemplate` 与 `@Select`/`@Insert`/`@Update`/`@Delete` 注解 SQL；
   - 全部 SQL 收敛至 `src/main/resources/mapper/**/*.xml`，一律使用 `#{...}` 参数绑定；
   - `record` 行对象构造映射中原始类型必须使用 `javaType="_long"` / `javaType="_int"`。
3. **多租户硬隔离**：
   - 所有业务表均含 `tenant_id BIGINT UNSIGNED NOT NULL`；
   - 每条 `SELECT` / `UPDATE` / `DELETE` 必须携带 `WHERE tenant_id = #{tenantId}`（由 `TenantPredicateFenceTest` 静态强制拦截）。

---

## 3. 统一 API 契约、幂等性与网关可信委托

### 3.1 统一响应信封（`ApiResponse<T>`）

```json
{
  "success": true,
  "code": "OK",
  "message": null,
  "data": {},
  "traceId": "w3c-trace-id"
}
```

- 全部 64 位业务 ID（`id`、`tenantId`、`userId`、`roleId`、`positionId` 等）以十进制字符串传输，杜绝 IEEE-754 精度丢失；
- 失败响应返回非空业务错误码（如 `IAM_AUTHENTICATION_REQUIRED`、`IAM_ACCESS_DENIED`、`LEAVE_BAD_REQUEST`、`LEAVE_STATE_CONFLICT`），前端经 [`errors.ts`](file:///d:/release/iam/frontend/iam-admin-ui/src/api/client/errors.ts) 映射为中文提示。

### 3.2 网关可信委托与防 IDOR

- 网关验签客户端 `Authorization: Bearer <accessToken>`（经 `iam-auth-service` JWKS）后，签发短生命周期 ES256 Delegation Token 透传下游，并对外暴露 `/internal/v1/gateway/delegation-jwks.json`。
- 下游 Controller 一律通过 `TrustedRequestContextResolver.resolveTenantId(request, headerTenantId)` 与 `resolveSubjectId(request, headerUserId)` 提取权威身份，客户端伪造不匹配的 `X-Tenant-Id` / `X-User-Id` 将触发 `TrustedContextViolationException` 拦截。
- 所有写操作路径强制要求 `Idempotency-Key` 请求头并登记在 `iam.idempotency.paths`。

---

## 4. 身份认证、凭据治理与会话安全

1. **凭据核验**：密码经 Unicode NFC 归一化 + `Argon2id` 哈希存储；连续失败触发账号锁定（`iam_user_security_state`）；支持 `RESET_REQUIRED` 强制改密、TOTP MFA、WebAuthn Passkey、Service API Key 与 OIDC PKCE 联邦登录。
2. **双令牌与登录交付确认**：
   - `POST /api/v1/auth/login` 签发短期内存态 ES256 `accessToken` 与 `HttpOnly` Refresh Cookie；
   - 客户端随即调用 `POST /api/v1/auth/login-deliveries/confirm` 确认会话交付；未确认的孤儿会话由定时对账任务回收；
   - 前端刷新令牌通过单飞刷新协调器（Single-Flight Refresh）防止并发刷新误触令牌复用撤销。
3. **会话围栏与并发限制**：基于 Redis 单调递增 `token_version` / 会话状态实现改密踢出、单会话强退与并发上限控制（`IAM_AUTH_SESSION_LIMIT_REACHED`）。

---

## 5. 租户治理、组织架构与岗位主数据

1. **租户引导与治理**：`POST /admin/v1/tenants/bootstrap`（冷启动，需 `X-IAM-Bootstrap-Token`）与 `POST /admin/v1/tenants`（平台超管）原子创建租户、初始管理员、默认角色与权限目录；支持平台套餐绑定、批量菜单同步、租户配额策略与下线离职交接。
2. **组织机构与闭包表**：`iam_organization` 与闭包表支持 O(1) 子树/祖先查询与移动防环校验。
3. **岗位与多部门任职**：岗位（`Position`）为独立主数据实体并具备在岗引用防删保护；单个用户支持主职（`PRIMARY`）、兼职（`SECONDARY`）与临时任职（`TEMPORARY`），并维护直属汇报人（`reportingManagerId`），供审批流动态解析直属主管。
4. **团队矩阵**：支持项目团队层级与团队角色绑定，与组织树正交授权。

---

## 6. 动态菜单与服务端驱动 UI（无权限即不渲染）

1. **三级元数据模型**：`DIRECTORY`（目录）→ `MENU`（页面路由）→ `BUTTON`（操作权限点），支持 `DRAFT` → `PUBLISHED` 两阶段发布状态机，前端导航树仅加载 `PUBLISHED` 且当前用户角色已授权的节点。
2. **无权限即不渲染（Fail-Closed 按钮可见性）**：
   - 前端通过 [`useServerMetadata.ts`](file:///d:/release/iam/frontend/iam-admin-ui/src/hooks/useServerMetadata.ts) 拉取 `/admin/v1/navigation/*` 页面与字段元数据，严禁硬编码角色字面量判断；
   - 权限缺失、元数据加载中/失败或违反职责分离（如本人查看自己的审批单）时，一律**不渲染**对应写操作/审批按钮，同时后端保留同等权威鉴权与 SoD 拦截。

---

## 7. 统一授权引擎（RBAC / TeamRole / ShareACL / ABAC / 行列安全）

1. **多轨决策合并**：PDP 按 `Default Deny` 原则依次评估 RBAC 角色权限、TeamRole 团队角色、ShareACL 资源共享及 ABAC 条件策略（Condition DSL 严格限制长度 ≤ 1024、深度 ≤ 8、Token ≤ 64）。
2. **行级数据范围（7 类）**：`ALL`、`TENANT`、`DEPT_AND_CHILDREN`、`DEPT_ONLY`、`CUSTOM_DEPTS`、`TEAM`、`SELF`，由 MyBatis 拦截器编译为参数化 AST 谓词，杜绝 SQL 注入。
3. **列级字段安全与脱敏**：支持 `READ` / `WRITE` / `HIDE` 策略及 7 类 `TypedMasker` 掩码算法，策略异常一律 Fail-Closed 回退为 `"***"`。
4. **Explain 决策解释**：提供事前仿真与事后决策链追溯。

---

## 8. 业务申请单与审批单物理隔离架构

为保证审批引擎通用可复用与业务域边界清晰，系统强制执行业务申请单与审批单物理隔离：

```mermaid
flowchart LR
  A["业务服务 (如 iam-identity-service)<br/>纯业务表: iam_leave_request"] -- "1. 事务性 Outbox<br/>(businessType, businessKey)" --> B["工作流服务 (iam-workflow-service)<br/>审批/流程表: iam_wf_* & Flowable"]
  B -- "2. 审批终态回调<br/>POST /api/v1/leave-requests/{id}/approval-callback" --> A
```

1. **零审批字段污染业务表**：业务表仅保存业务属性与自身业务状态，严禁冗余 `process_instance_id`、`workflow_key`、`approver_user_id`、`decision_comment` 等流程引擎字段。
2. **弱耦合主键映射**：仅通过 `(businessType, businessKey)` 跨服务关联，禁止跨库外键约束。
3. **职责分离（SoD）防自审**：任何业务审批回调与流程任务节点均强制校验 `actorUserId != applicantUserId`，申请人严禁同意或驳回本人单据。

---

## 9. 请假业务域与工作日计算规格

### 9.1 纯业务表 DDL（`iam-identity-service` Flyway `V22`）

源文件：[`V22__leave_request_business_table.sql`](file:///d:/release/iam/backend/iam-identity-service/src/main/resources/db/migration/V22__leave_request_business_table.sql)

```sql
CREATE TABLE iam_leave_request (
    id                      BIGINT UNSIGNED NOT NULL,
    tenant_id               BIGINT UNSIGNED NOT NULL,
    applicant_user_id       BIGINT UNSIGNED NOT NULL,
    applicant_department_id BIGINT UNSIGNED NULL,
    leave_type              VARCHAR(32) NOT NULL,         -- ANNUAL | SICK | PERSONAL | COMPENSATORY
    start_date              DATE NOT NULL,
    end_date                DATE NOT NULL,
    working_days            INT NOT NULL,                 -- 闭区间周一至周五工作日数（自动排除周六、周日）
    reason                  VARCHAR(512) NOT NULL,
    status                  VARCHAR(32) NOT NULL DEFAULT 'PENDING_APPROVAL', -- PENDING_APPROVAL | APPROVED | REJECTED | CANCELLED
    version                 BIGINT UNSIGNED NOT NULL DEFAULT 1,
    created_at              DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    updated_at              DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (id),
    KEY idx_leave_tenant_applicant (tenant_id, applicant_user_id, created_at),
    KEY idx_leave_tenant_status (tenant_id, status, created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
```

### 9.2 工作日折算规则（`WorkingDaysCalculator`）

- 实现位置：[`WorkingDaysCalculator.java`](file:///d:/release/iam/backend/iam-identity-service/src/main/java/cc/ivera/iam/identity/domain/service/WorkingDaysCalculator.java)（后端权威计算）与 [`leaveRequests.ts`](file:///d:/release/iam/frontend/iam-admin-ui/src/api/identity/leaveRequests.ts)（前端实时预览）。
- 规则：
  - 按 `[startDate, endDate]` 闭区间逐日遍历，仅计入周一至周五（`MONDAY`–`FRIDAY`），自动排除周六（`SATURDAY`）与周日（`SUNDAY`）；
  - 例如周五至下周二跨周末区间（如 `2026-04-10 ~ 2026-04-14`）折算为 **3 个工作日**；
  - `endDate < startDate` 或区间内有效工作日数为 `0`（纯周末）时拒绝提交（HTTP `400 LEAVE_BAD_REQUEST`）。

### 9.3 HTTP 端点契约（网关路由 `/api/v1/leave-requests/**` → `iam-identity-service`）

| 方法与路径 | 说明 | 权限/安全约束 |
| :--- | :--- | :--- |
| `POST /api/v1/leave-requests` | 发起请假申请，后端权威重算 `workingDays` 并落库（`201 Created`） | 需 `Idempotency-Key` 与可信委托上下文 |
| `GET /api/v1/leave-requests` | 分页查询当前租户请假列表（支持 `mineOnly`、`status`、`page`、`pageSize`） | 严格 `tenant_id` 隔离 |
| `GET /api/v1/leave-requests/{id}` | 查询单条请假业务详情 | 严格 `tenant_id` 隔离 |
| `POST /api/v1/leave-requests/{id}/cancel` | 申请人撤销处于 `PENDING_APPROVAL` 的本人请假单 | 仅限申请人本人（否则 `409`） |
| `POST /api/v1/leave-requests/{id}/approval-callback` | 接收审批终态回调（`{"status":"APPROVED"|"REJECTED"}`）并乐观锁推进业务状态 | 严格 SoD 防自审（`actorUserId == applicantUserId` 返回 `409`） |

---

## 10. Flowable 7 引擎、钉钉式 + BPMN 2.0 双模设计器与统一审批工作台

### 10.1 统一待审批入口原则

- **「我的业务台」（`/dashboard`）** 仅展示单一的 **「待审批申请」** 统计卡片（数值汇总当前用户的全部待办，不含本人提交的单据），点击直接进入 **「统一审批工作台」（`/identity/approvals`）**；
- **「统一审批工作台」（[`ApprovalsPage.tsx`](file:///d:/release/iam/frontend/iam-admin-ui/src/pages/identity/ApprovalsPage.tsx)）** 汇聚权限审批、请假审批等全部业务待办，分设 `待我审批`、`我发起的`、`我已处理`、`抄送我的`、`全部申请单` 五个页签，并在抽屉内直接展示关联业务表数据与实时审批流程图。

### 10.2 钉钉式 + BPMN 2.0 双模流程设计器

- 实现组件：[`DingTalkFlowDesigner.tsx`](file:///d:/release/iam/frontend/iam-admin-ui/src/components/workflow/DingTalkFlowDesigner.tsx) + [`BpmnDesigner.tsx`](file:///d:/release/iam/frontend/iam-admin-ui/src/components/workflow/BpmnDesigner.tsx) + [`WorkflowModelsPage.tsx`](file:///d:/release/iam/frontend/iam-admin-ui/src/pages/workflow/WorkflowModelsPage.tsx)。
- **审批人多维策略**（真实拉取租户主数据下拉选择）：
  - `DEPT_LEADER`（直属第 1–5 级主管，支持为空顺延上级）
  - `POSITION_HOLDERS`（指定岗位，`/admin/v1/positions`）
  - `ROLE_MEMBERS`（指定角色，`/admin/v1/roles`）
  - `SPECIFIC_USERS`（指定成员，`/admin/v1/users`）
  - `TEAM_ADMIN`（团队负责人）
- **多人审批与流转能力**：或签（`OR_SIGN`）、会签（`AND_SIGN`）、人数会签（`QUORUM_COUNT`）、审批人为空策略（`BLOCK` / `FALLBACK_APPROVER`）、退回、转办、前后加签、抄送（`CC`）与单节点催办。
- **可视化条件分支**：支持在画布中插入多路条件分支（如 `workingDays > 3` 走「部门总监复核」，`workingDays <= 3` 直接汇聚结束），双向实时编译为标准 Flowable `<bpmn:exclusiveGateway>` + `<bpmn:conditionExpression>` 并支持一键切换至 BPMN 2.0 画布与安全体检/发布部署。
- **单据审批进度双视图**（[`LeaveApprovalFlowPanel.tsx`](file:///d:/release/iam/frontend/iam-admin-ui/src/components/workflow/LeaveApprovalFlowPanel.tsx)）：支持 **钉钉式审批图（默认）** ↔ **BPMN 2.0 流程图** 一键切换，实时高亮已通过节点（绿）、当前待审批节点（蓝，本人可催办 / 审批人可同意或驳回）、已驳回节点（红）与未命中条件分支（灰）。

---

## 11. 资源共享、企业文件、防篡改审计与作业调度

1. **资源共享（`iam-sharing-service`）**：支持实例/目录/集合共享及访客外链校验，重分享权限不得超出分享人自身边界；经 Projection Epoch 围栏确保权限撤销后 Fail-Closed 生效。
2. **企业文件（`iam-file-service`）**：前端 Web Worker 计算 SHA-256 秒传、S3/RustFS 分片直传与 CAS 合并、下载动态水印、DLP/压缩包炸弹防护与冷归档生命周期。
3. **防篡改审计（`iam-audit-service`）**：关键认证、授权、角色、菜单、审批与离职事件经异步审计采集写入摘要链，支持完整性校验与归档导出。
4. **作业调度（`iam-job-service`）**：统一调度孤儿登录会话清理、Outbox 重试与跨服务对账任务。

---

## 12. 容器化部署、Outbox 可靠投递与质量门禁

1. **事务性 Outbox 与死信治理**：各核心写服务（auth / identity / authorization / sharing / workflow）使用本地事务表 `sys_outbox_event` 异步投递至 RabbitMQ / 下游回调，支持 `DEAD` 状态的人工重投、追加重投额度与带补偿说明的放弃操作。
2. **全栈 Docker Compose 编排**：
   - 基础设施层：[`deploy/docker-compose.yml`](file:///d:/release/iam/deploy/docker-compose.yml)（MySQL 8.4、Redis 7、RabbitMQ 3.13、RustFS、Nacos 2.3、Seata 1.7）；
   - 应用层：[`deploy/docker-compose.app.yml`](file:///d:/release/iam/deploy/docker-compose.app.yml)（`iam-gateway` + 9 大微服务 + `iam-admin-ui` Nginx 容器）；
   - Nginx 安全与防缓存配置：[`deploy/docker/nginx.conf`](file:///d:/release/iam/deploy/docker/nginx.conf)（`X-Frame-Options: DENY`、CSP 与 `/index.html` 强禁缓存）。
3. **交付质量门禁**：
   - `mvn -f backend/pom.xml test`：全部 33 个后端模块零失败（含 ArchUnit、租户谓词围栏、路径覆盖围栏、Flyway 围栏）；
   - `pnpm -C frontend/iam-admin-ui run lint`：ESLint `--max-warnings 0` 零告警；
   - `pnpm -C frontend/iam-admin-ui run build`：`tsc -b && vite build` 零错误；
   - `pnpm -C frontend/iam-admin-ui run test`：前端契约与安全红线单测全绿。
