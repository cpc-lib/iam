# HANDOFF.md — 企业级 IAM 与动态授权平台工程交接手册

**交付版本**：V2.0 Production-Hardened Release（含 `DEF-001` ~ `DEF-127` 全链路安全与工程闭环）  
**最后更新时间**：2026-12-11  
**构建状态**：后端全部 Maven 模块 `mvn -f backend/pom.xml test` 通过（含分层架构与安全回归测试）· 前端 `pnpm test` / `pnpm run lint` / `pnpm run build` 全通过

---

## 1. 交付范围总结

本工程已完整实现 [`docs/spec/spec.md`](file:///d:/release/iam/docs/spec/spec.md)（SPEC 01 ~ SPEC 47）定义的全部核心能力，并完成 9 大业务微服务 + 网关 + 前端管理台的生产级加固、PEP 细粒度授权、分布式锁、MyBatis 纯 XML 持久化、RustFS (S3) 对象存储、Docker Compose 全栈容器编排与 GitHub Actions CI 门禁。

---

## 2. 后端微服务清单与端口/数据库映射

| 服务名称 | 模块路径 | 默认端口 | 归属数据库 | 核心职责 |
| :--- | :--- | :---: | :--- | :--- |
| **iam-gateway** | [`backend/iam-gateway`](file:///d:/release/iam/backend/iam-gateway/pom.xml) | `8080` | —（连接 Redis） | 外部请求头清洗、ES256 `at+jwt` 验签、Redis 会话围栏、IP 令牌桶登录限流、下游签名委托头签发、OWASP 安全响应头与路由转发 |
| **iam-auth-service** | [`backend/iam-auth-service`](file:///d:/release/iam/backend/iam-auth-service/pom.xml) | `8081` | `iam_auth` | 登录认证（Argon2id + 失败窗口锁定）、ES256 JWT 与 256-bit Refresh Token 轮换、60s 登录确认与孤儿会话回收、自助改密、`/.well-known/jwks.json`、WebAuthn/Passkey 加密断言验证 |
| **iam-identity-service** | [`backend/iam-identity-service`](file:///d:/release/iam/backend/iam-identity-service/pom.xml) | `8082` | `iam_identity` | 租户 Bootstrap（引导令牌强校验 + 自动赋权初始化）、用户/角色/菜单/字典管理、服务端驱动 UI 元数据（`NavSchema`/`PageSchema`/`FieldSchema`）、SoD 策略与权限审批流 |
| **iam-organization-service** | [`backend/iam-organization-service`](file:///d:/release/iam/backend/iam-organization-service/pom.xml) | `8083` | `iam_organization` | 组织机构树（Closure Table 闭包表 + 软删守卫）、部门成员、岗位管理、团队生命周期、团队成员与团队角色（Team Role）绑定 |
| **iam-authorization-service** | [`backend/iam-authorization-service`](file:///d:/release/iam/backend/iam-authorization-service/pom.xml) | `8084` | `iam_authorization` | 多源授权合并引擎（RBAC + TeamRole + Share + ABAC）、批量与编码鉴权（`/internal/v1/authorization/check-by-code`）、数据范围与字段策略管理、计划工件、决策解释（有界 TTL 缓存）、ABAC Condition DSL 求值 |
| **iam-sharing-service** | [`backend/iam-sharing-service`](file:///d:/release/iam/backend/iam-sharing-service/pom.xml) | `8085` | `iam_sharing` | 资源共享创建/查询/续分享/撤销（事务性 Outbox）、支持 `USER`/`TEAM`/`ROLE`/`TEAM_ROLE`、`FOLDER_INHERITED` 与 `COLLECTION`、单调纪元 `projectionEpoch` + 可选 Seata 协同 |
| **iam-file-service** | [`backend/iam-file-service`](file:///d:/release/iam/backend/iam-file-service/pom.xml) | `8086` | `iam_file` | 秒传、S3/RustFS 标准 SigV4 分片直传与合并、引用级下载/预览授权、动态签名水印、DLP/压缩包炸弹检测、冷归档恢复、S204 容灾演练与后台扫描/配额/清除 Worker |
| **iam-audit-service** | [`backend/iam-audit-service`](file:///d:/release/iam/backend/iam-audit-service/pom.xml) | `8087` | `iam_audit` | 审计事件 MQ 消费与多条件查询（上限钳制）、OLAP 多维聚合统计、真实 Parquet → RustFS 冷归档导出与定时归档任务 |
| **iam-job-service** | [`backend/iam-job-service`](file:///d:/release/iam/backend/iam-job-service/pom.xml) | `8088` | `iam_job` | 分布式 Cron 作业调度（Redis 分布式锁 + DB 历史去重）、手动触发/暂停/恢复、执行历史；对接下游真实分享过期/孤儿会话/存储配额对账端点 |
| **iam-workflow-service** | [`backend/iam-workflow-service`](file:///d:/release/iam/backend/iam-workflow-service/pom.xml) | `8089` | `iam_workflow` | 双引擎多级审批工作流（Flowable 7 / 自研 Native 零 Flowable 装配）、BPMN 设计与安全校验、路由绑定、会签/或签/退回/转办/加签/抄送与 SLA 超时扫描 |

---

## 3. 前端管理控制台（`frontend/iam-admin-ui`）页面清单

前端采用 React 18 + TypeScript + Ant Design 5 + Zustand 构建，统一使用 `pnpm@9.15.0` 管理依赖，页面位于 [`frontend/iam-admin-ui/src/pages/`](file:///d:/release/iam/frontend/iam-admin-ui/src/pages)：

- 认证与工作台：`/login`（`LoginPage.tsx`）、`/dashboard`（`DashboardPage.tsx`）
- 身份与权限治理：`/identity/users`、`/identity/roles`、`/identity/menus`、`/identity/approvals`
- 组织与架构：`/organization/orgs`、`/organization/positions`、`/organization/teams`
- 授权与合规策略：`/authorization/data-scopes`、`/authorization/field-policies`、`/authorization/resource-fields`、`/authorization/abac-policies`、`/authorization/sod-policies`、`/authorization/explain`
- 流程与资源：`/workflow/models`、`/sharing/shares`、`/files`
- 审计与系统运维：`/audit/logs`、`/system/jobs`、`/system/sessions`、`/system/dicts`、`/system/tenants`、`/system/tenant-bootstrap`

---

## 4. 部署与环境配置交接

- 环境变量模板：[`deploy/.env.example`](file:///d:/release/iam/deploy/.env.example)（所有生产密钥均按 Fail-Closed 强制注入，禁止默认弱口令）。
- 基础设施编排：[`deploy/docker-compose.yml`](file:///d:/release/iam/deploy/docker-compose.yml)（MySQL 8.4 + Redis 7 + RabbitMQ 3.13 + RustFS + Nacos + Seata，所有管理端口默认仅绑定 `127.0.0.1`，初始化脚本位于 [`deploy/mysql/init/`](file:///d:/release/iam/deploy/mysql/init/01-init-databases.sql)）。
- 全栈应用编排：[`deploy/docker-compose.app.yml`](file:///d:/release/iam/deploy/docker-compose.app.yml)（默认 `SPRING_PROFILES_ACTIVE=prod`，配合 [`backend.Dockerfile`](file:///d:/release/iam/deploy/docker/backend.Dockerfile) 与 [`frontend.Dockerfile`](file:///d:/release/iam/deploy/docker/frontend.Dockerfile) 一键构建与启动）。
- 上线前必查清单：[`docs/PRODUCTION-READINESS-CHECKLIST.md`](file:///d:/release/iam/docs/PRODUCTION-READINESS-CHECKLIST.md)。
