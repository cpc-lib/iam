# DEF-032 ~ DEF-040 完整修复总结报告

- 报告日期：2026-12-10
- 缺陷来源：审计师 V1.4 第三轮全仓深度复审（台账见 [ISSUE.md](../ISSUE.md) 第 6 章）
- 覆盖范围：2 项 P0、3 项 P1、4 项 P2，共 9 项安全与治理缺陷
- 结论：9 项全部闭环；后端全模块测试 0 失败，前端 lint/build 通过
- 说明：本报告覆盖完整范围，取代此前的 `DEF-034-040-FIX-REPORT.md`（部分范围版本）

---

## 1. 执行摘要

本轮修复聚焦三条主线：

1. **服务端授权执行（DEF-032）**：网关此前只做认证不做授权，已引入规范级 PEP（Policy Enforcement Point）——`@RequirePermission` 注解 + 拦截器 + PDP `check-by-code`，覆盖全部 9 个业务服务的写端点，Fail-Closed。
2. **身份信任边界（DEF-033 ~ DEF-037）**：修复 WebAuthn 跨租户 IDOR、审计跨租户读取、魔法超管 ID 提权、登录爆破、租户上下文 Fail-Open 回退。
3. **工程与部署治理（DEF-038 ~ DEF-040）**：审计查询上限钳制、清理死依赖、移除部署弱口令默认值。

| 编号 | 级别 | 分类 | 状态 |
| :---: | :---: | :--- | :---: |
| DEF-032 | **P0** | 服务端授权缺失（Broken Access Control） | ✅ |
| DEF-033 | **P0** | WebAuthn 跨租户 IDOR / 账号接管 | ✅ |
| DEF-034 | P1 | 审计日志跨租户越权读取 | ✅ |
| DEF-035 | P1 | 魔法租户 ID 作为超管判定 | ✅ |
| DEF-036 | P1 | 登录暴力破解无锁定 / 无限流 | ✅ |
| DEF-037 | P2 | 租户上下文硬编码回退（Fail-Open） | ✅ |
| DEF-038 | P2 | 审计查询 `limit` 无上限 | ✅ |
| DEF-039 | P2 | 前端未使用依赖 `immer` | ✅ |
| DEF-040 | P2 | 部署 compose 弱口令默认值 | ✅ |

---

## 2. DEF-032：服务端授权缺失（P0）

### 2.1 问题

网关过滤链只有认证与委托校验，无任何权限判定；全仓无 `@PreAuthorize` / `@Secured` / `@RolesAllowed`；`iam-authorization-service` 的决策端点无生产调用方。任意已登录普通用户只要拿到 Bearer，即可调用 `/admin/v1/users`、`/admin/v1/roles`、`/admin/v1/menus`、`/admin/v1/jobs` 等管理端点，自行创建用户、授予角色、修改菜单，属于典型纵向/横向越权。

### 2.2 修复方案：规范级 PEP

```text
请求 → 网关（认证 + 委托头注入）→ 业务服务
                                    ├─ PermissionEnforcementInterceptor
                                    │    ├─ 无委托上下文 → 401
                                    │    ├─ POST /internal/v1/authorization/check-by-code
                                    │    │     ├─ PDP 返回 DENY        → 403
                                    │    │     ├─ PDP 不可用/超时      → 503（Fail-Closed）
                                    │    │     └─ PDP 返回 ALLOW       → 放行
                                    │    └─ 端点无注解 → 不拦截（仅内部/自助端点）
```

**安全 Starter 新增**
- `@RequirePermission(resource, operation)` 注解；
- `PermissionEnforcementInterceptor`：仅拦截标注注解的处理方法；
- `PermissionDecisionClient` / `HttpPermissionDecisionClient`：2s 超时，异常一律拒绝；
- `IamAuthorizationEnforcementAutoConfiguration` + `IamAuthorizationEnforcementProperties`；
- `AutoConfiguration.imports` 已登记。

**PDP 新增端点**
- `POST /internal/v1/authorization/check-by-code`，入参 `AuthorizationCodeCheckRequest{tenantId, subjectId, sessionId, resourceCode, operationCode, resourceInstanceId, requestId, context}`；
- `PermissionCodeCheckUseCase` 按 `resourceCode` / `operationCode` 解析租户内 `iam_resource` / `iam_operation` ID，并取权威 `permissionVersion`；
- 资源或操作未定义时直接 `DENY(IAM_AUTHZ_NO_MATCHING_GRANT)`，不做隐式放行。

**配置语义**
- `iam.security.authorization.enabled`：开发默认 `false`，生产默认 `true`；
- `decision-url`：默认 `http://iam-authorization-service:8084/internal/v1/authorization/check-by-code`；
- 内部调用令牌：`X-IAM-Internal-Token`（`IAM_INTERNAL_SERVICE_TOKEN`）。

### 2.3 注解覆盖范围（9 个业务服务，共 87 处写端点）

| 服务 | 已接入控制器（注解数） | 资源编码 |
| :--- | :--- | :--- |
| iam-identity-service | User(6) / Role(8) / Menu(8) | `user`、`role`、`menu` |
| iam-organization-service | Organization(4) / Department(4) / Team(6) / Position(5) | `organization`、`department`、`team`、`position` |
| iam-authorization-service | AbacPolicy(4) / DataScope(1) / FieldPolicy(1) / ResourceField(1) / RolePermission(1) / RolePermissionBinding(2) / TeamRolePermission(1) | `abac-policy`、`data-scope`、`field-policy`、`resource-field`、`role-permission`、`role-permission-binding`、`team-role-permission` |
| iam-sharing-service | Share(3) | `share` |
| iam-file-service | FileReference(4) / FileUpload(5) / FileV2Governance(4) | `file`、`file-governance` |
| iam-audit-service | AuditAnalytics(1) | `audit-analytics` |
| iam-job-service | JobManagement(3) | `job` |
| iam-workflow-service | WorkflowModelAdmin(7) / WorkflowTask(8) | `workflow-model`、`workflow-task` |
| iam-auth-service | AdminSession(1) | `session` |

**明确豁免**：全部 `Internal*Controller`、`/internal/v1/**` 服务间端点、`AuthorizationCheckController`、`AuthController`（登录/刷新/登出）、`WebAuthnController`（登录 ceremony）、`AccessTokenJwksController`。

### 2.4 验证

- `PermissionEnforcementInterceptorTest` 5/5（401 / 403 / 503 / 放行 / 无注解跳过）；
- `PermissionCodeCheckUseCaseTest` 2/2；
- `AuthorizationCheckControllerExplainTest` 2/2、`BatchAuthorizationCheckControllerTest` 4/4；
- 9 个服务编译与 `*ApplicationTest` 上下文加载全部通过。

### 2.5 上线前置条件

需在目标租户的 `iam_resource` / `iam_operation` / `iam_permission` / `iam_role_permission` 中配置与注解一致的编码（如 `user/create`、`role/bind`、`menu/publish`、`share/create`、`file/upload`、`workflow-task/approve`），否则生产环境按 Fail-Closed 返回 `403`。

---

## 3. DEF-033：WebAuthn 跨租户 IDOR（P0）

### 3.1 问题

`WebAuthnController` 全部端点直接信任请求体/查询参数中的 `tenantId`、`userId`，完全不读取网关注入的 `X-Tenant-Id` / `X-User-Id`；且 `/api/v1/auth/webauthn/**` 未纳入 `delegation.protected-paths`。已登录用户可为任意租户、任意用户（含超管）注册 Passkey，随后用该凭据登录，实现账号接管；也可枚举或吊销他人 Passkey 造成拒登。

### 3.2 修复

- 注册、注册校验、凭据列表、凭据吊销端点统一改用 `TrustedRequestContextResolver`：
  - 客户端参数与网关签名上下文不一致 → `403`（`IAM_TENANT_CONTEXT_MISMATCH` / `IAM_SUBJECT_CONTEXT_MISMATCH`）；
  - 仅登录 ceremony 保留请求体身份（该场景用户尚未持有会话）。
- `iam-auth-service/application.yml` 将 4 条精确路径纳入委托保护：
  `/api/v1/auth/webauthn/register/options`、`/register/verify`、`/credentials`、`/credentials/{id}`。
- `PathPatternDelegationRequestMatcher` 允许精确 `/api` 路径中的 `{id}` 模板，仍拒绝 `/api/**` 通配，避免保护面被弱化。

### 3.3 验证

- `WebAuthnControllerTrustedContextTest` 5/5：跨租户拒绝、跨用户拒绝、可信上下文正常取值；
- `PathPatternDelegationRequestMatcherTest` 6/6：模板匹配与通配拒绝。

---

## 4. DEF-034：审计日志跨租户读取（P1）

**问题**：`GET /admin/v1/audit/logs` 中 `tenantId` 查询参数优先于可信请求头，并存在 `10001L` 兜底，任意用户可读取其他租户审计日志。

**修复**：[AuditLogController.java](../backend/iam-audit-service/src/main/java/com/enterprise/iam/audit/interfaces/rest/AuditLogController.java#L76) 改为 `TrustedRequestContextResolver.resolveTenantId(httpRequest, queryTenantId)`：
- 委托上下文存在时以 `X-Tenant-Id` 为准，参数不一致返回 `403`；
- 无委托上下文时保留显式租户参数（受网关鉴权保护）；
- 移除 `10001L` 兜底。

**验证**：`iam-audit-service` 18/18 通过。

**缺口**：尚无“跨租户查询 → 403”的定向用例，依赖模块级测试与代码审查守门。

---

## 5. DEF-035：魔法超管 ID 提权（P1）

**问题**：`ResetUserPasswordUseCase`、`UnbindUserRoleUseCase`、`RoleController`、`UserController`、`GetNavigationSchemaUseCase` 均以 `callerTenantId == 10001L`（或 `20001L`）判定平台/租户管理员。租户 ID 是数据属性而非角色凭证，租户 `10001` 内任意普通用户都会被当作超管，可跨租户重置密码、解绑任意角色、读取全部导航。

**修复**：
- 删除全部魔法 ID 判定；
- [UserRepository.java](../backend/iam-identity-service/src/main/java/com/enterprise/iam/identity/application/port/out/UserRepository.java#L59) 新增 `hasRoleCode` / `isPlatformAdmin` / `isTenantAdministrator`；
- `IdentityPersistenceMapper.xml` 新增 `countUserRolesByCode`，按 `iam_user_role` + `iam_role` 实查角色编码；
- 重置密码、绑定/解绑角色、导航查询改为基于角色的判权。

**验证**：`iam-identity-service` 16/16；静态扫描 `interfaces/http/*.java` 中 `10001L|20001L` 引用数为 0。

**缺口**：尚无“ID=10001 的普通用户不得提权”的定向用例。

---

## 6. DEF-036：登录暴力破解防护（P1）

**问题**：认证失败无计数、无锁定，`Slf4jAuthenticationAttemptSink` 只写日志；数据库已有 `login_failure_count` / `failure_window_start_at` / `lock_until` 字段但业务从未使用；网关对登录端点无限流。

**修复**：
- 新增 [JdbcAuthenticationAttemptSink.java](../backend/iam-auth-service/src/main/java/com/enterprise/iam/auth/infrastructure/persistence/JdbcAuthenticationAttemptSink.java)，替换原日志实现：
  - 15 分钟统计窗口；
  - 连续 5 次失败锁定 15 分钟；
  - 登录成功清零；
  - 成功/失败尝试均落库，支持审计溯源。
- [AuthPersistenceMapper.java](../backend/iam-auth-service/src/main/java/com/enterprise/iam/auth/infrastructure/persistence/mapper/AuthPersistenceMapper.java#L280) 与 XML 新增 `insertSecurityStateIfAbsent` / `recordLoginFailure` / `resetLoginFailures`，全部 `#{}` 参数化。
- 网关新增 `iam-auth-login` 路由与 [GatewayRateLimitConfiguration.java](../backend/iam-gateway/src/main/java/com/enterprise/iam/gateway/config/GatewayRateLimitConfiguration.java#L19) Redis 令牌桶（5 r/s，突发 10），并登记 `public-routes`。

**验证**：
- `JdbcAuthenticationAttemptSinkTest` 4/4；
- `AuthenticateLoginUseCaseTest` 4/4（成功登录写入一条 `successful=true` 记录）；
- `iam-gateway` 52/52（含限流配置上下文加载）。

---

## 7. DEF-037：租户上下文 Fail-Open 回退（P2）

**问题**：`MenuController`、`NavigationController`、`RoleController`、`UserController` 在缺少 `X-Tenant-Id` 时回退到 `10001L` / `20001L`；叠加 DEF-035 可放大为超管能力。

**修复**：移除硬编码回退，统一由 `TrustedRequestContextResolver` 解析；缺失租户上下文返回 `400`，同时清理相关控制器中的 `10001/20001` 分支。

**验证**：`iam-identity-service` 16/16；魔法 ID 引用数为 0。

**缺口**：尚无“缺失租户 → 400”的定向用例。

---

## 8. DEF-038：审计查询 limit 上限（P2）

**问题**：客户端 `limit` 直接透传数据库，`limit=100000000` 可触发全表扫描与内存放大，形成低成本 DoS。

**修复**：[QueryAuditLogUseCase.java](../backend/iam-audit-service/src/main/java/com/enterprise/iam/audit/application/service/QueryAuditLogUseCase.java#L13) 增加 `MAX_LIMIT = 500`，执行 `Math.min(query.limit(), MAX_LIMIT)`；`limit <= 0` 使用默认值。

**验证**：`QueryAuditLogUseCaseTest` 2/2。

---

## 9. DEF-039：清理未使用依赖（P2）

**问题**：前端声明 `immer: ^10.1.1`，但 `src` 全量检索零引用，增加安装体积与供应链攻击面。

**修复**：从 `package.json` 删除 `immer`，同步 `pnpm-lock.yaml`（仅保留 zustand 可选 peer 元数据）。

**验证**：`npm run lint` 0 告警；`npm run build` 成功；`package.json` / `pnpm-lock.yaml` 中 `immer` 引用数为 0。

---

## 10. DEF-040：部署弱口令默认值（P2）

**问题**：compose 使用 `${MYSQL_ROOT_PASSWORD:-root}`、`${RABBITMQ_PASS:-guest}`、`${RUSTFS_SECRET_KEY:-rustfsadmin}`，漏设环境变量时会以弱口令静默启动。

**修复**：
- 所有敏感变量改为 `${VAR:?must be set}`，缺失时 compose 直接失败；
- `.env.example` 改为 `CHANGE_ME_*` 占位。

**验证**：弱口令默认值扫描 = 0；`must be set` 强制守卫 = 13 处。

---

## 11. 验证矩阵

| 模块 / 检查 | 命令 | 结果 |
| :--- | :--- | :--- |
| 安全 Starter | `mvn -pl iam-framework/iam-security-spring-boot-starter -am test` | 31/31 |
| 授权服务 | `mvn -pl iam-authorization-service -am test` | 92/92 |
| 认证服务 | `mvn -pl iam-auth-service -am test` | 108/108 |
| 身份服务 | `mvn -pl iam-identity-service -am test` | 16/16 |
| 审计服务 | `mvn -pl iam-audit-service -am test` | 18/18 |
| 网关 | `mvn -pl iam-gateway -am test` | 52/52 |
| 全仓后端 | `mvn -f backend/pom.xml test` | 0 失败 / 0 错误 |
| 前端静态检查 | `npm run lint` | 0 告警 |
| 前端生产构建 | `npm run build` | 成功 |
| 部署弱口令 | compose 静态扫描 | 弱口令 0 / 守卫 13 |
| 魔法租户 ID | `grep 10001L\|20001L`（identity 控制器） | 0 |
| immer 残留 | `grep immer`（package.json / lock） | 0 |

---

## 12. 遗留风险与后续建议

1. **PEP 数据初始化**：生产开启授权后，必须预先配置资源/操作/权限/角色授权数据，否则所有写端点返回 403。建议提供租户初始化 SQL 或管理台引导页。
2. **定向回归测试**：DEF-034 / DEF-035 / DEF-037 当前由模块级测试与静态扫描守门，建议补充：
   - 跨租户审计查询 → `403`；
   - 普通用户 ID 为 `10001` 时不得获得平台管理员能力；
   - 缺失租户上下文 → `400`。
3. **登录锁定参数**：5 次失败 / 15 分钟为默认值，建议后续配置化并支持租户级覆盖。
4. **部署变量**：`docker compose up` 前必须提供全部密码变量，缺失即失败，属预期安全行为，需在部署文档中明确。
5. **授权拦截性能**：每次写请求同步调用 PDP（2s 超时），建议后续引入短 TTL 决策缓存，并监控 `503` 比例。

---

## 13. 主要涉及文件

**安全框架**
- `backend/iam-framework/iam-security-spring-boot-starter/src/main/java/com/enterprise/iam/security/permission/*`
- `backend/iam-framework/iam-security-spring-boot-starter/src/main/java/com/enterprise/iam/security/autoconfigure/IamAuthorizationEnforcementAutoConfiguration.java`
- `backend/iam-framework/iam-security-spring-boot-starter/src/main/java/com/enterprise/iam/security/delegation/PathPatternDelegationRequestMatcher.java`

**授权服务**
- `backend/iam-authorization-service/src/main/java/com/enterprise/iam/authorization/interfaces/http/AuthorizationCheckController.java`
- `backend/iam-authorization-service/src/main/java/com/enterprise/iam/authorization/application/service/PermissionCodeCheckUseCase.java`
- `backend/iam-authorization-service/src/main/resources/mapper/**/AuthorizationPolicyMapper.xml`

**认证 / 网关**
- `backend/iam-auth-service/src/main/java/com/enterprise/iam/auth/interfaces/http/WebAuthnController.java`
- `backend/iam-auth-service/src/main/java/com/enterprise/iam/auth/infrastructure/persistence/JdbcAuthenticationAttemptSink.java`
- `backend/iam-auth-service/src/main/resources/application.yml`
- `backend/iam-gateway/src/main/java/com/enterprise/iam/gateway/config/GatewayRateLimitConfiguration.java`
- `backend/iam-gateway/src/main/resources/application.yml`

**身份 / 审计**
- `backend/iam-identity-service/src/main/java/com/enterprise/iam/identity/application/port/out/UserRepository.java`
- `backend/iam-identity-service/src/main/resources/mapper/**/IdentityPersistenceMapper.xml`
- `backend/iam-identity-service/src/main/java/com/enterprise/iam/identity/interfaces/http/*.java`
- `backend/iam-audit-service/src/main/java/com/enterprise/iam/audit/interfaces/rest/AuditLogController.java`
- `backend/iam-audit-service/src/main/java/com/enterprise/iam/audit/application/service/QueryAuditLogUseCase.java`

**业务服务注解接入**
- `iam-organization-service`、`iam-authorization-service`、`iam-sharing-service`、`iam-file-service`、`iam-audit-service`、`iam-job-service`、`iam-workflow-service` 各 `interfaces/**` 控制器及 `application.yml` / `application-prod.yml`

**前端 / 部署**
- `frontend/iam-admin-ui/package.json`
- `frontend/iam-admin-ui/pnpm-lock.yaml`
- `deploy/docker-compose.yml`
- `deploy/docker-compose.app.yml`
- `deploy/.env.example`
