# AGENTS.md — AI Coding Agent 协作规范与架构红线

本文档为在 `iam` 仓库中工作的 AI 编码助手提供权威工程约束、代码分层红线、持久化铁律、安全与前端交互准则、测试规范及构建验证清单。任何代码修改均不得违反以下规则。

---

## 1. 规格权威与契约先行

### 1.1 规格权威

- [`docs/spec/spec.md`](file:///d:/release/iam/docs/spec/spec.md)（v3.0.0-RELEASE）为本仓库最高优先级统一架构与业务规格说明书；架构裁决与开放决策台账见 [`ISSUE.md`](file:///d:/release/iam/ISSUE.md)。
- 在未显式配置外部 KMS/HSM 或定制阈值前，所有安全策略与鉴权逻辑必须保持 **Default Deny & Fail-Closed** 默认值。

### 1.2 契约先行（Contract-First）

- 新增或变更 HTTP 端点前，须先明确请求/响应 DTO、错误码与幂等语义，再落地代码并同步更新 `docs/spec/spec.md`。
- 网关路由表集中维护于 [`backend/iam-gateway/src/main/resources/application.yml`](file:///d:/release/iam/backend/iam-gateway/src/main/resources/application.yml)；业务服务新增受保护路径须同步登记至对应微服务的 `iam.security.delegation.protected-paths` 与 `iam.idempotency.paths`（`ControllerPathCoverageFenceTest` 强制校验）。
- 禁止在前端散落硬编码未知错误码或调用 `/internal/v1/**` 内部接口。

---

## 2. 后端架构与代码分层红线（DDD + 六边形架构）

仓库后端包含网关 `iam-gateway` 与 9 大业务微服务（`iam-auth-service`、`iam-identity-service`、`iam-organization-service`、`iam-authorization-service`、`iam-sharing-service`、`iam-file-service`、`iam-audit-service`、`iam-job-service`、`iam-workflow-service`），每个模块严格划分为四个顶层包：

```text
cc.ivera.iam.<service>
├── domain          # 领域层：聚合根、实体、值对象、枚举、纯内存领域服务（如 WorkingDaysCalculator、ConditionDslEvaluator）
├── application     # 应用层：用例服务 (*UseCase)、入站命令/查询、出站端口接口 (port.out.*)
├── infrastructure  # 基础设施层：MyBatis-Plus Mapper 接口、行对象 (*Row)、仓储适配器 (Jdbc*Repository)、MQ/Redis/S3 适配器、Spring @Configuration
└── interfaces      # 接口层：REST Controller、请求/响应 DTO、参数校验与统一异常处理
```

### 2.1 依赖方向铁律

- **`domain` 层**：纯 Java 实现，严禁导入 `application`、`infrastructure`、`interfaces`、Spring Web、MyBatis/MyBatis-Plus 或 `java.sql.*` / `javax.sql.*`。
- **`application` 层**：仅依赖 `domain` 与 `port.out.*` 接口，严禁直接依赖 `infrastructure` 实现类、Mapper 或 Spring MVC 注解；声明了 `@Transactional` 的 `*UseCase` 类**严禁使用 `final` 修饰**（避免 CGLIB 代理失败）。
- **`interfaces` 层**：仅调用 `application` 层的 `*UseCase`，严禁跨越应用层直接调用仓储适配器或 Mapper。

上述依赖方向由 [`LayeredArchitectureRules`](file:///d:/release/iam/backend/iam-test-support/src/main/java/cc/ivera/iam/testsupport/architecture/LayeredArchitectureRules.java) 在各服务 `LayeredArchitectureTest` 中强制校验，违规将导致构建失败。

### 2.2 命名约定

| 元素 | 命名模式 | 示例 |
| :--- | :--- | :--- |
| 应用用例 | `*UseCase` | `CreateUserUseCase`、`LeaveRequestUseCase` |
| 入站命令/查询 | `*Command` / `*Query` | `CreateUserCommand` |
| 出站端口 | `*Repository` / `*Port` | `UserRepository`、`LeaveRequestRepository` |
| 仓储适配器 | `Jdbc*Repository` | `JdbcUserRepository`、`JdbcLeaveRequestRepository` |
| Mapper 接口 | `*Mapper` | `IdentityPersistenceMapper`、`LeaveRequestMapper` |
| 持久化行对象 | `*Row` | `UserRow`、`LeaveRequestRow` |
| 控制器 | `*Controller` | `UserController`、`LeaveRequestController` |
| 请求/响应 DTO | `*Request` / `*Response` / `*Dto` | `CreateUserRequest`、`LeaveRequestResponse` |

---

## 3. 持久层铁律（MyBatis-Plus + 纯 XML Mapper）

1. **禁止内联 SQL 与注解 SQL**：生产代码严禁使用 `JdbcTemplate`、`NamedParameterJdbcTemplate`、原生 `Connection` 及 MyBatis `@Select`/`@Insert`/`@Update`/`@Delete` 注解。
2. **100% XML 集中管理**：所有持久化 SQL 必须位于 `src/main/resources/mapper/**/*.xml`，并与 `infrastructure.persistence.mapper.*Mapper` 方法同名对应；MyBatis `<constructor>` 映射原始类型必须使用 `_long` / `_int` 别名，避免与 Java `record` 构造器签名不匹配。
3. **防注入与强制租户隔离**：XML 中一律使用 `#{...}` 参数绑定，严禁 `${...}` 字符串拼接；所有多租户表 `SELECT`/`UPDATE`/`DELETE` 必须显式包含 `tenant_id = #{tenantId}` 谓词（`TenantPredicateFenceTest` 强制校验）。
4. **Flyway 不可变演进**：表结构变更必须新增 `src/main/resources/db/migration/V<N>__*.sql`，严禁修改已冻结的历史迁移文件（`FlywayVersionUniquenessFenceTest` 强制校验）。

### 3.1 业务申请单与审批单物理隔离规范

1. **物理表与职责严格隔离**：具体业务数据（如请假单 `iam_leave_request` 的请假类型、起止日期、工作日天数、请假事由与业务状态）必须存储在独立的业务数据表中；审批流程模型、实例、节点、待办任务、审批意见及流转轨迹必须存储在独立的审批/工作流表（`iam_wf_*` / Flowable）中，**严禁在业务表中混建 `process_instance_id`、`approver_user_id`、`decision_comment` 等审批流字段**。
2. **主键弱耦合关联**：业务域与审批域之间仅通过 `(businessType, businessKey)` 弱耦合关联，严禁建立跨库或跨领域的外键强耦合。
3. **回调驱动状态演进**：业务单据发起后经事务性 Outbox 触发工作流；审批到达终态（通过/驳回）后，由工作流回调业务服务的回调端点（如 `POST /api/v1/leave-requests/{id}/approval-callback`）更新业务单据状态并执行后续动作。

---

## 4. 安全、交互与序列化红线

### 4.1 64 位整数 ID 无损字符串化

JSON 响应中的所有 64 位业务 ID（`id`、`userId`、`tenantId`、`roleId`、`shareId`、`fileId` 等）统一序列化为十进制字符串。仅版本号（`version`、`permissionVersion`、`projectionEpoch`）或计数/秒数等数值字段保持 JSON 数值类型；前端对后端返回的数值字段做算术汇总时必须显式 `Number(...)` 转换，避免字符串拼接。

### 4.2 默认拒绝、故障闭合与职责分离（SoD）

- 授权决策在无匹配策略、投影纪元滞后（`expected_epoch > applied_epoch`）、Condition DSL 越界（长度 ≤ 1024 / 深度 ≤ 8 / Token ≤ 64）或依赖不可用时，一律返回 `DENY` 或 `403`/`503`。
- 字段脱敏在策略缺失、配置畸形或文本长度不足时，一律回退全掩码 `"***"`。
- **防自审铁律**：申请人严禁审批或驳回本人提交的申请单（后端必须通过网关可信委托上下文校验 `actorUserId != applicantUserId`，违规返回 `409 Conflict`）。

### 4.3 前端安全定位、无权限即不渲染与统一审批体验

- **严禁前端硬编码角色**：前端（[`frontend/iam-admin-ui`](file:///d:/release/iam/frontend/iam-admin-ui/package.json)）仅作为用户体验层，严禁硬编码 `role === 'ADMIN'` 等角色字面量判断；页面导航、快捷入口、按钮可见性与表格列定义统一通过服务端元数据（[`useServerMetadata.ts`](file:///d:/release/iam/frontend/iam-admin-ui/src/hooks/useServerMetadata.ts)）驱动。
- **无权限即不渲染（Fail-Closed 按钮可见性）**：所有写操作、审批操作及敏感功能按钮必须基于服务端权限元数据与业务归属状态条件渲染；当前用户不具备对应操作权限、元数据尚未加载或加载失败，以及不满足职责分离约束（如申请人查看本人申请单）时，一律**禁止渲染该按钮**（不得先渲染再靠点击报错拦截），同时后端必须保留同等级别的权威鉴权与 SoD 校验。
- **统一待审批入口与钉钉式 + BPMN 双模流程**：
  - 所有需要审批的业务（权限审批、请假审批等）在「我的业务台」统一收敛于单一 **「待审批申请」** 入口，进入 **「统一审批工作台」（`/identity/approvals`）** 集中处理并支持查看关联业务表数据；
  - 流程设计器与单据进度图默认提供**钉钉式可视化审批图**（支持直属主管、指定岗位、指定角色、指定成员、团队负责人、或签/会签、条件分支如工作日 `> 3` 天、节点状态高亮与当前节点催办），并支持一键切换同步至标准 **BPMN 2.0** 画布。
- **前端容器防缓存**：[`deploy/docker/nginx.conf`](file:///d:/release/iam/deploy/docker/nginx.conf) 必须对 `/index.html` 下发 `Cache-Control: no-cache, no-store, must-revalidate`，防止发版后浏览器命中旧版入口脚本。

---

## 5. 测试规范与质量围栏

仓库包含完整单测与静态架构围栏测试，严禁随意删除现有测试：

| 测试类型 | 位置 / 示例 | 职责 |
| :--- | :--- | :--- |
| 分层架构校验 | `LayeredArchitectureTest` | 调用 `LayeredArchitectureRules.verify()` 校验 DDD 依赖红线 |
| 上下文冒烟测试 | `*ApplicationTest` | 验证 Spring Boot 装配与生产配置绑定 |
| 静态安全围栏 | `TenantPredicateFenceTest` / `ControllerPathCoverageFenceTest` / `FlywayVersionUniquenessFenceTest` | 校验 XML 租户条件、Controller 委托路径覆盖与 Flyway 版本唯一性 |
| 领域纯单测 | `domain/**/*Test.java`（如 `WorkingDaysCalculatorTest`） | 无 Spring 上下文校验纯业务规则 |
| 用例/控制器单测 | `application/**/*Test.java`、`interfaces/**/*ControllerTest.java` | 验证用例流转、SoD 拦截、HTTP 契约与序列化 |
| 前端契约与红线单测 | `frontend/iam-admin-ui/tests/*.test.ts` | 校验零硬编码角色、零 `/internal/` 调用、API 契约与 BPMN 模板安全 |

---

## 6. 工作区整洁度与修改边界

- **外科手术式修改**：仅修改与当前任务直接相关的代码，不顺手重构无关模块或调整无关格式；同步清理本次修改引入的孤儿 import、变量与方法。
- **零临时文件与零硬编码凭据**：严禁在仓库内遗留调试脚本、`*.tmp`/`*.bak` 文件或硬编码真实密钥/密码（开发态占位仅允许 `${ENV:default}`）。一次性脚本与排查产物统一放置于对话工作目录的 `scratch/` 下。
- **`.gitkeep` 仅限 Maven 必需空目录**：业务代码删除后产生的空目录应同步清理。

---

## 7. 构建与验证指令

每次代码修改后须依次通过以下验证（前端锁定 `pnpm@9.15.0`）：

```powershell
# 1. 后端全模块编译与测试（含 33 个模块、ArchUnit 分层与安全围栏）
mvn -f backend/pom.xml compile
mvn -f backend/pom.xml test

# 2. 前端 ESLint 零告警、类型检查、生产构建与契约单测
pnpm -C frontend/iam-admin-ui run lint
pnpm -C frontend/iam-admin-ui run build
pnpm -C frontend/iam-admin-ui run test

# 3. 容器化单服务增量重启（仅重建变更服务，不触发无关依赖重建）
docker compose --env-file deploy/.env -f deploy/docker-compose.yml -f deploy/docker-compose.app.yml up -d --build --no-deps iam-admin-ui
```
