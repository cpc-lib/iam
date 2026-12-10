# DEF-034 ~ DEF-040 修复总结报告

- 报告日期：2026-12-10
- 缺陷来源：审计师 V1.4 深度复审（见 [ISSUE.md](../ISSUE.md) 第 6 章）
- 验证基线：`mvn -f backend/pom.xml test` 全模块通过；`npm run lint` + `npm run build` 通过

---

## 1. 总览

| 编号 | 级别 | 缺陷 | 修复策略 | 状态 |
| :---: | :---: | :--- | :--- | :---: |
| DEF-034 | P1 | 审计日志查询信任客户端 `tenantId`，可跨租户读取 | 可信委托上下文优先，参数不一致返回 403 | ✅ |
| DEF-035 | P1 | `10001/20001` 魔法超管 ID 判定导致提权 | 删除魔法值，改为按角色编码实查数据库 | ✅ |
| DEF-036 | P1 | 登录无失败计数与锁定，可被暴力破解 | 持久化失败计数 + 15 分钟锁定 + 网关令牌桶限流 | ✅ |
| DEF-037 | P2 | 租户上下文缺失时硬编码回退 | 移除回退，缺失即拒绝（Fail-Closed） | ✅ |
| DEF-038 | P2 | 审计查询 `limit` 无上限，可拖垮数据库 | 服务端钳制上限 500 | ✅ |
| DEF-039 | P2 | 前端残留未使用 `immer` 依赖 | 移除依赖并同步锁文件 | ✅ |
| DEF-040 | P2 | 部署 compose 内置弱口令默认值 | 强制环境变量，缺失即拒绝启动 | ✅ |

---

## 2. 逐条修复详情

### DEF-034 审计日志租户越权

**问题**：`GET /admin/v1/audit/logs` 直接采用客户端传入的 `tenantId` 查询参数，任意已登录用户可读取其他租户审计日志。

**修复**：
- [AuditLogController.java](../backend/iam-audit-service/src/main/java/com/enterprise/iam/audit/interfaces/rest/AuditLogController.java#L76) 改用 `TrustedRequestContextResolver.resolveTenantId(httpRequest, queryTenantId)`：
  - 网关已注入 `X-Tenant-Id` 时，以可信上下文为准；与查询参数不一致返回 `403`；
  - 无委托上下文（如内部直连场景）保留显式租户参数，由网关注入鉴权保护。
- 内部审计写入端点 `/internal/v1/audit/logs` 保持豁免，不做租户改写。

**验证**：`iam-audit-service` 全模块 18 个测试通过，0 失败。

---

### DEF-035 魔法超管 ID 提权

**问题**：identity 服务控制器使用 `10001L` / `20001L` 字面量判定平台管理员与租户管理员，任何租户中恰好命中该 ID 的普通用户都会获得超管能力。

**修复**：
- 删除全部魔法 ID 判定；
- [UserRepository.java](../backend/iam-identity-service/src/main/java/com/enterprise/iam/identity/application/port/out/UserRepository.java#L59) 新增 `hasRoleCode` / `isPlatformAdmin` / `isTenantAdministrator` 端口方法；
- `IdentityPersistenceMapper.xml` 新增 `countUserRolesByCode`，按 `iam_user_role` + `iam_role` 实查角色编码；
- `ResetUserPassword`、`BindUserRole`、`UnbindUserRole`、`GetNavigationSchema` 四个用例改为基于角色的判权。

**验证**：`iam-identity-service` 16 个测试通过；静态扫描 `interfaces/http/*.java` 中 `10001L|20001L` 引用数为 0。

---

### DEF-036 登录暴力破解防护

**问题**：认证服务对密码登录无失败计数与锁定，攻击者可无限次尝试；网关对登录端点无限流。

**修复**：
- 新增 [JdbcAuthenticationAttemptSink.java](../backend/iam-auth-service/src/main/java/com/enterprise/iam/auth/infrastructure/persistence/JdbcAuthenticationAttemptSink.java)，替换原 `Slf4jAuthenticationAttemptSink`：
  - 15 分钟统计窗口；
  - 连续 5 次失败锁定 15 分钟；
  - 登录成功清零计数；
  - 成功与失败尝试均落库，便于审计。
- [AuthPersistenceMapper.java](../backend/iam-auth-service/src/main/java/com/enterprise/iam/auth/infrastructure/persistence/mapper/AuthPersistenceMapper.java#L280) 与对应 XML 新增 `insertSecurityStateIfAbsent` / `recordLoginFailure` / `resetLoginFailures`；
- 网关新增 `iam-auth-login` 路由与 [GatewayRateLimitConfiguration.java](../backend/iam-gateway/src/main/java/com/enterprise/iam/gateway/config/GatewayRateLimitConfiguration.java#L19) Redis 令牌桶（5 r/s，突发 10），并加入 `public-routes`。

**验证**：
- `JdbcAuthenticationAttemptSinkTest` 4/4；
- `AuthenticateLoginUseCaseTest` 4/4（成功登录记录一条 successful=true 的尝试）；
- `iam-gateway` 52/52（含限流配置上下文加载）。

---

### DEF-037 租户上下文硬编码回退

**问题**：多个身份写用例在租户上下文缺失时回退到硬编码租户（`10001/20001`），可能造成跨租户误操作。

**修复**：移除回退分支，租户缺失即返回参数错误（`400`），不再猜测租户。

**验证**：`iam-identity-service` 16 个测试通过；魔法 ID 静态扫描为 0。

---

### DEF-038 审计查询 limit 钳制

**问题**：审计查询 `limit` 由客户端任意指定，超大值会导致大结果集扫描与内存膨胀。

**修复**：[QueryAuditLogUseCase.java](../backend/iam-audit-service/src/main/java/com/enterprise/iam/audit/application/service/QueryAuditLogUseCase.java#L13) 增加 `MAX_LIMIT = 500`，查询时执行 `Math.min(query.limit(), MAX_LIMIT)`。

**验证**：`QueryAuditLogUseCaseTest` 2/2。

---

### DEF-039 移除未使用 immer 依赖

**问题**：前端 `package.json` 保留未使用的 `immer`，增加安装体积与供应链面。

**修复**：从 `package.json` 移除 `immer`，并同步 `pnpm-lock.yaml`（仅保留 zustand 的可选 peer 元数据）。

**验证**：`npm run lint` 零告警；`npm run build` 成功；`package.json` / `pnpm-lock.yaml` 中 `immer` 引用数为 0。

---

### DEF-040 部署弱口令默认值

**问题**：`docker-compose.yml` / `docker-compose.app.yml` 中存在 `:-root`、`:-guest` 等弱口令默认值，未设置环境变量时会以弱口令启动。

**修复**：
- 所有敏感变量改为 `${VAR:?must be set}`，缺失时 compose 直接报错退出；
- `.env.example` 改为 `CHANGE_ME_*` 占位，避免复制即用。

**验证**：弱口令默认值扫描 = 0；`must be set` 强制守卫 = 13 处。

---

## 3. 验证证据

| 验证项 | 命令 | 结果 |
| :--- | :--- | :--- |
| 安全 starter 专项 | `mvn -pl iam-framework/iam-security-spring-boot-starter -am test` | 31/31 通过 |
| 授权服务 | `mvn -pl iam-authorization-service -am test` | 92/92 通过 |
| 认证服务 | `mvn -pl iam-auth-service -am test` | 108/108 通过 |
| 身份服务 | `mvn -pl iam-identity-service -am test` | 16/16 通过 |
| 审计服务 | `mvn -pl iam-audit-service -am test` | 18/18 通过 |
| 网关 | `mvn -pl iam-gateway -am test` | 52/52 通过 |
| 前端静态检查 | `npm run lint` | 0 告警 |
| 前端生产构建 | `npm run build` | 成功 |
| 部署弱口令 | compose 静态扫描 | 弱口令 0，守卫 13 |

全仓累计 `Failures=0 / Errors=0`。

---

## 4. 遗留事项与上线注意事项

1. **权限编码配置（DEF-032 关联）**：生产环境已开启 `iam.security.authorization`，需在目标租户配置与 `@RequirePermission` 一致的 `iam_resource` / `iam_operation` / `iam_permission` / `iam_role_permission`，否则按 Fail-Closed 返回 403。
2. **定向回归测试缺口**：DEF-034 / DEF-035 / DEF-037 当前由模块级测试与静态扫描守门，建议补充三条定向用例：
   - 跨租户审计查询 → 403；
   - 普通用户 ID 为 `10001` 时不得获得平台管理员能力；
   - 缺失租户上下文 → 400。
3. **登录锁定参数**：5 次失败 / 15 分钟锁定为当前默认值，如需按租户调整应走配置项，不建议硬编码。
4. **部署变量**：`docker compose up` 前必须提供 `.env` 中的全部密码变量，缺失即启动失败，这是预期安全行为。

---

## 5. 涉及文件清单

**审计**
- `backend/iam-audit-service/src/main/java/com/enterprise/iam/audit/interfaces/rest/AuditLogController.java`
- `backend/iam-audit-service/src/main/java/com/enterprise/iam/audit/application/service/QueryAuditLogUseCase.java`

**认证 / 网关**
- `backend/iam-auth-service/src/main/java/com/enterprise/iam/auth/infrastructure/persistence/JdbcAuthenticationAttemptSink.java`
- `backend/iam-auth-service/src/main/java/com/enterprise/iam/auth/infrastructure/persistence/mapper/AuthPersistenceMapper.java`
- `backend/iam-auth-service/src/main/resources/mapper/**/AuthPersistenceMapper.xml`
- `backend/iam-gateway/src/main/java/com/enterprise/iam/gateway/config/GatewayRateLimitConfiguration.java`
- `backend/iam-gateway/src/main/resources/application.yml`

**身份**
- `backend/iam-identity-service/src/main/java/com/enterprise/iam/identity/application/port/out/UserRepository.java`
- `backend/iam-identity-service/src/main/java/com/enterprise/iam/identity/infrastructure/persistence/JdbcUserRepository.java`
- `backend/iam-identity-service/src/main/resources/mapper/**/IdentityPersistenceMapper.xml`
- `backend/iam-identity-service/src/main/java/com/enterprise/iam/identity/interfaces/http/*.java`

**前端 / 部署**
- `frontend/iam-admin-ui/package.json`
- `frontend/iam-admin-ui/pnpm-lock.yaml`
- `deploy/docker-compose.yml`
- `deploy/docker-compose.app.yml`
- `deploy/.env.example`
