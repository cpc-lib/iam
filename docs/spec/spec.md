# IAM Platform & Dynamic Authorization 权威架构与业务领域总体规格说明书 (SPEC 01 \~ SPEC 47 完整重构整合版)

> - **版本标识**：2.0.0-RELEASE (IAM Platform Frozen Architecture Baseline)
> - **权威地位**：最高优先级统一架构规范（超越并整合 SPEC 01 \~ SPEC 46，收敛 D-1 \~ D-25 架构裁决与 DEC-001 \~ DEC-014 生产准入清单）
> - **核心架构准则**：Permission As Data · Default Deny · Fail Closed · Multi-Tenant Hard Isolation · Lossless 64-bit Decimal ID
> - **工程实施铁律**：100% MyBatis-Plus + XML 参数化绑定 · DDD 六边形架构分层 · 前端 UX Enforcement 元数据动态驱动

***

## 目录索引

\[TOC]

- [第一部分 系统定位 架构准则与规范权威 (Architecture and Authority)](#第一部分-系统定位-架构准则与规范权威-architecture-and-authority)
  - [1.1 平台定位与设计哲学](#11-平台定位与设计哲学)
  - [1.2 规格权威优先级 (Authority Precedence)](#12-规格权威优先级-authority-precedence)
  - [1.3 八大微服务上下文职责与物理库归属矩阵](#13-八大微服务上下文职责与物理库归属矩阵)
  - [1.4 DDD 六边形架构分层铁律与纯 XML 持久化规约](#14-ddd-六边形架构分层铁律与纯-xml-持久化规约)
  - [1.5 PEP PDP PIP 分布式授权架构体系](#15-pep-pdp-pip-分布式授权架构体系)
  - [1.6 全局统一 API 响应契约与错误处理模型](#16-全局统一-api-响应契约与错误处理模型)
- [第二部分 身份认证 凭据与会话治理领域 (Identity, Authentication and Session)](#第二部分-身份认证-凭据与会话治理领域-identity-authentication-and-session)
  - [2.1 租户生命周期 状态机与原子引导 (Tenant Bootstrap)](#21-租户生命周期-状态机与原子引导-tenant-bootstrap)
  - [2.2 用户主数据模型与账号生命周期](#22-用户主数据模型与账号生命周期)
  - [2.3 现代化凭据核验体系 (Argon2id WebAuthn Passkey)](#23-现代化凭据核验体系-argon2id-webauthn-passkey)
  - [2.4 双令牌体系与安全轮换协议 (ES256 Token Refresh Cookie)](#24-双令牌体系与安全轮换协议-es256-token-refresh-cookie)
  - [2.5 Redis 单调递增会话围栏 (Session Version Fence) 与全端强退](#25-redis-单调递增会话围栏-session-version-fence-与全端强退)
  - [2.6 职责分离 (SoD) 静态与动态互斥矩阵](#26-职责分离-sod-静态与动态互斥矩阵)
  - [2.7 员工入职与离职端到端闭环流水线](#27-员工入职与离职端到端闭环流水线)
  - [2.8 全局在线会话看板与精细化会话强退治理](#28-全局在线会话看板与精细化会话强退治理)
  - [2.9 通用数据字典扩展管理 (Data Dictionary Master Data)](#29-通用数据字典扩展管理-data-dictionary-master-data)
- [第三部分 组织机构 部门与岗位主数据领域 (Organization, Department and Position Master Data)](#第三部分-组织机构-部门与岗位主数据领域-organization-department-and-position-master-data)
  - [3.1 组织机构与部门 (Department) 树形层级治理模型](#31-组织机构与部门-department-树形层级治理模型)
  - [3.2 组织闭包表 (Closure Table) 高性能树遍历与防环算法](#32-组织闭包表-closure-table-高性能树遍历与防环算法)
  - [3.3 独立岗位 (Position) 业务主数据模型与防删保护](#33-独立岗位-position-业务主数据模型与防删保护)
  - [3.4 团队 (Team) 与团队角色 (Team Role) 矩阵式协作授权](#34-团队-team-与团队角色-team-role-矩阵式协作授权)
  - [3.5 部门-岗位-人员三维模型与直属成员查询闭环](#35-部门-岗位-人员三维模型与直属成员查询闭环)
- [第四部分 动态菜单与功能权限发布领域 (Dynamic Menu and Server-Driven UI)](#第四部分-动态菜单与功能权限发布领域-dynamic-menu-and-server-driven-ui)
  - [4.1 目录 (DIRECTORY) 菜单 (MENU) 与按钮 (BUTTON) 三级元数据模型](#41-目录-directory-菜单-menu-与按钮-button-三级元数据模型)
  - [4.2 路由组件与权限标识 (Permission String) 绑定机制](#42-路由组件与权限标识-permission-string-绑定机制)
  - [4.3 草稿与发布两阶段状态机 (DRAFT to PUBLISHED)](#43-草稿与发布两阶段状态机-draft-to-published)
  - [4.4 服务端驱动前端表现层 (useServerMetadata 与平滑降级)](#44-服务端驱动前端表现层-useservermetadata-与平滑降级)
- [第五部分 权限审批流与业务执行闭环领域 (Approval and Real Action Execution)](#第五部分-权限审批流与业务执行闭环领域-approval-and-real-action-execution)
  - [5.1 权限申请类型与数据模型](#51-权限申请类型与数据模型)
  - [5.2 审批生命周期状态机](#52-审批生命周期状态机)
  - [5.3 审批批准后真实业务动作执行闭环](#53-审批批准后真实业务动作执行闭环)
- [第六部分 多维统一授权与决策引擎领域 (Unified Authorization and Decision Engine)](#第六部分-多维统一授权与决策引擎领域-unified-authorization-and-decision-engine)
  - [6.1 应用-服务-资源-操作 (Application-Service-Resource-Operation) 模型](#61-应用-服务-资源-操作-application-service-resource-operation-模型)
  - [6.2 RBAC 与 TeamRole 与 ShareACL 多轨合并决策流水线与算法伪代码](#62-rbac-与-teamrole-与-shareacl-多轨合并决策流水线与算法伪代码)
  - [6.3 统一授权决策流水线与 API 映射机制](#63-统一授权决策流水线与-api-映射机制)
  - [6.4 ABAC 策略与受限安全 Condition DSL 规约 (DEC-014)](#64-abac-策略与受限安全-condition-dsl-规约-dec-014)
  - [6.5 决策解释器 (Explain Engine 与数据脱敏推理追溯)](#65-决策解释器-explain-engine-与数据脱敏推理追溯)
- [第七部分 行级数据范围与列级字段安全领域 (Data Scope and Field Policy)](#第七部分-行级数据范围与列级字段安全领域-data-scope-and-field-policy)
  - [7.1 7 类行级数据范围模型与 AST 谓词生成模板](#71-7-类行级数据范围模型与-ast-谓词生成模板)
  - [7.2 数据范围 SQL 谓词编译与 MyBatis 拦截器防注入](#72-数据范围-sql-谓词编译与-mybatis-拦截器防注入)
  - [7.3 列级字段读写隐藏策略 (READ WRITE HIDE)](#73-列级字段读写隐藏策略-read-write-hide)
  - [7.4 字段动态脱敏引擎 (TypedMasker 7 类掩码算法)](#74-字段动态脱敏引擎-typedmasker-7-类掩码算法)
- [第八部分 细粒度资源跨主体共享领域 (Resource Sharing and ACL)](#第八部分-细粒度资源跨主体共享领域-resource-sharing-and-acl)
  - [8.1 共享范围与继承机制 (Instance Folder Collection)](#81-共享范围与继承机制-instance-folder-collection)
  - [8.2 共享权限边界校验与传递性重分享 (Reshare) 防越权](#82-共享权限边界校验与传递性重分享-reshare-防越权)
  - [8.3 跨服务投影纪元单调围栏 (Projection Epoch Fence)](#83-跨服务投影纪元单调围栏-projection-epoch-fence)
  - [8.4 Seata 分布式事务与跨库撤销最终一致性](#84-seata-分布式事务与跨库撤销最终一致性)
- [第九部分 企业文件传输与数据安全防泄漏领域 (Corporate File and DLP)](#第九部分-企业文件传输与数据安全防泄漏领域-corporate-file-and-dlp)
  - [9.1 前端 Web Worker 哈希秒传与 S3 兼容对象存储分片直传及 CAS 合并](#91-前端-web-worker-哈希秒传与-s3-兼容对象存储分片直传及-cas-合并)
  - [9.2 动态防篡改可见与隐式数字指纹签名水印](#92-动态防篡改可见与隐式数字指纹签名水印)
  - [9.3 内容安全检查状态机 (DLP ZIP Bomb 病毒扫描 SPI)](#93-内容安全检查状态机-dlp-zip-bomb-病毒扫描-spi)
  - [9.4 存储生命周期 Glacier 冷归档与 S204 容灾恢复演练](#94-存储生命周期-glacier-冷归档与-s204-容灾恢复演练)
- [第十部分 物理数据库设计与 Flyway Schema 规格 (Physical Database Schema)](#第十部分-物理数据库设计与-flyway-schema-规格-physical-database-schema)
  - [10.1 数据库总体策略与基线规范](#101-数据库总体策略与基线规范)
  - [10.2 iam\_auth 数据库核心表 DDL 与索引](#102-iam_auth-数据库核心表-ddl-与索引)
  - [10.3 iam\_identity 数据库核心表 DDL 与索引](#103-iam_identity-数据库核心表-ddl-与索引)
  - [10.4 iam\_organization 数据库核心表 DDL 与索引](#104-iam_organization-数据库核心表-ddl-与索引)
  - [10.5 iam\_authorization 数据库核心表 DDL 与索引](#105-iam_authorization-数据库核心表-ddl-与索引)
  - [10.6 iam\_sharing 数据库核心表 DDL 与索引](#106-iam_sharing-数据库核心表-ddl-与索引)
  - [10.7 iam\_file 数据库核心表 DDL 与索引](#107-iam_file-数据库核心表-ddl-与索引)
  - [10.8 iam\_audit 与 iam\_job 数据库核心表 DDL 与索引](#108-iam_audit-与-iam_job-数据库核心表-ddl-与索引)
- [第十一部分 查询模型 仓储契约与 MyBatis-Plus XML 持久化架构 (Query Model and Repository)](#第十一部分-查询模型-仓储契约与-mybatis-plus-xml-持久化架构-query-model-and-repository)
  - [11.1 CQRS Lite 读写分离架构与模型映射](#111-cqrs-lite-读写分离架构与模型映射)
  - [11.2 仓储适配器模式 (Domain Port to Jdbc Repository)](#112-仓储适配器模式-domain-port-to-jdbc-repository)
  - [11.3 100% MyBatis-Plus XML Mapper 规约与参数化防注入](#113-100-mybatis-plus-xml-mapper-规约与参数化防注入)
  - [11.4 租户多租户隔离拦截器与物理逻辑双层防串包](#114-租户多租户隔离拦截器与物理逻辑双层防串包)
  - [11.5 深度分页防护与游标查询机制](#115-深度分页防护与游标查询机制)
- [第十二部分 应用服务 领域聚合与分布式一致性 (Domain Aggregate and Consistency)](#第十二部分-应用服务-领域聚合与分布式一致性-domain-aggregate-and-consistency)
  - [12.1 核心领域聚合根与值对象清单](#121-核心领域聚合根与值对象清单)
  - [12.2 入站命令 (Command) 与查询 (Query) 规范与入参校验](#122-入站命令-command-与查询-query-规范与入参校验)
  - [12.3 Transactional Outbox 事务边界与投递机制](#123-transactional-outbox-事务边界与投递机制)
  - [12.4 Redis Lua 原子租约幂等机制与状态机](#124-redis-lua-原子租约幂等机制与状态机)
  - [12.5 跨服务领域事件全目录 (Domain Events Schema and Payloads)](#125-跨服务领域事件全目录-domain-events-schema-and-payloads)
- [第十三部分 安全威胁模型与 STRIDE 防御矩阵 (Threat Modeling and STRIDE)](#第十三部分-安全威胁模型与-stride-防御矩阵-threat-modeling-and-stride)
  - [13.1 STRIDE 威胁矩阵与防御落地清单](#131-stride-威胁矩阵与防御落地清单)
  - [13.2 20 大安全滥用案例 (Abuse Cases) 与系统级防范策略](#132-20-大安全滥用案例-abuse-cases-与系统级防范策略)
  - [13.3 零信任内部服务互信与网关签名委托头机制](#133-零信任内部服务互信与网关签名委托头机制)
- [第十四部分 统一安全审计 可观测性与生产运营 (Observability, Audit and Operations)](#第十四部分-统一安全审计-可观测性与生产运营-observability-audit-and-operations)
  - [14.1 全链路安全审计模型与 MDC TraceId 贯通](#141-全链路安全审计模型与-mdc-traceid-贯通)
  - [14.2 ClickHouse/OLAP 高速聚合与审计冷归档导出](#142-clickhouseolap-高速聚合与审计冷归档导出)
  - [14.3 分布式调度中心 (iam-job-service) 定时任务全量清单](#143-分布式调度中心-iam-job-service-定时任务全量清单)
  - [14.4 生产 SLO 指标体系与容量规划](#144-生产-slo-指标体系与容量规划)
  - [14.5 基础中间件 Docker Compose 运行时部署规格与编排架构](#145-基础中间件-docker-compose-运行时部署规格与编排架构)
- [第十五部分 架构裁决台账与开放决策寄存器 (Architecture Decisions Register and Gates)](#第十五部分-架构裁决台账与开放决策寄存器-architecture-decisions-register-and-gates)
  - [15.1 D-1 至 D-25 架构裁决全面拆解与执行标准](#151-d-1-至-d-25-架构裁决全面拆解与执行标准)
  - [15.2 DEC-001 至 DEC-014 生产准入清单与 Fail-Closed 默认安全值](#152-dec-001-至-dec-014-生产准入清单与-fail-closed-默认安全值)

***

## 第一部分 系统定位 架构准则与规范权威 (Architecture and Authority)

### 1.1 平台定位与设计哲学

IAM Platform & Dynamic Authorization 专为大型复杂企业组织、矩阵式业务协同、多租户 SaaS 及多云微服务环境设计。平台摒弃“在业务代码中写死硬编码角色或权限字符串”的传统粗放模式，提出并贯彻 **Permission As Data（权限即数据）** 现代化授权理念。

```mermaid
graph TD
    A["企业级架构基石"] --> B["Permission As Data<br/>权限逻辑与业务代码彻底解耦，元数据动态驱动"]
    A --> C["Default Deny<br/>默认拒绝，无正向允许授权则一律阻断"]
    A --> D["Fail-Closed<br/>网络异常、超时、解析越界时故障闭合"]
    A --> E["Multi-Tenant Isolation<br/>全链路多租户强隔离，严禁越权串包"]
    A --> F["Lossless 64-bit ID<br/>雪花 ID 传输统一转换为十进制字符串"]
```

#### 核心安全准则详解

1. **Permission As Data, Not Permission As Code**：
   - 生产业务代码中严禁出现 `@PreAuthorize("hasRole('ADMIN')")`、`hasAuthority("user:update")`、`if (user.isAdmin)` 等字面量或硬编码逻辑。
   - 所有页面按钮、菜单路由、表格数据列读写掩码、数据查询过滤均通过运行时元数据（`Resource`、`Operation`、`Role`、`TeamRole`、`DataScope`、`FieldPolicy`、`ABAC Policy`）统一驱动。
   - 业务微服务仅需嵌入轻量级 PEP Starter，通过标准元数据键触发鉴权，业务代码只关心业务处理，彻底解耦权限规则与业务发布周期。
2. **Default Deny & Fail-Closed（默认拒绝与故障闭合）**：
   - 系统决策引擎在“无匹配授权”、“跨服务投影纪元落后”、“Condition DSL 解析错误或超限”、“外部安全组件宕机”时，必须无条件执行 Fail-Closed 阻断，返回 `DENY` 或 `503 Service Unavailable`，绝对禁止降级放行。
   - 脱敏策略在格式畸形、配置损坏或源文本不足以切分时，一律回退为全掩码 `"***"`，绝不泄露原始敏感明文。
3. **主数据解耦**：
   - **部门（Department）**：行政隶属树形主数据，支撑组织树构建与成员归属查询。
   - **岗位（Position）**：业务职位主数据，与角色彻底解耦，杜绝混淆。
   - **角色（Role / TeamRole）**：授权主体，仅用于权限承载与授权绑定。
4. **全链路防精度丢失（Lossless 64-bit Decimal ID）**：
   - 所有 64 位大整数 ID（如 Snowflake 生成的 `userId`, `tenantId`, `roleId`, `shareId`, `fileId` 等）在对外 HTTP JSON 传输时一律序列化为十进制字符串（正则：`^[1-9][0-9]{0,18}$`），彻底杜绝前端 JavaScript `Number.MAX_SAFE_INTEGER`（2⁵³ - 1）引起的精度截断风险。
   - 仅纯数值控制字段（如版本号 `version`, `permissionVersion`, `projectionEpoch` 或时效秒数 `expiresIn`）显式标注 `@NumericLong` 保留 JSON 数值类型。

***

### 1.2 规格权威优先级 (Authority Precedence)

当不同阶段的文档、历史设计说明或代码实现存在表述冲突时，所有模块设计、代码编写与验收测试严格遵循以下权威裁决优先级（由高至低）：

```text
SPEC 47 (一致性修订与 D-1 ~ D-25 收敛裁决)
  > SPEC 46 (事务性登录会话与令牌签发冻结)
  > SPEC 45 (会话投影事务性 Outbox 冻结)
  > SPEC 44 (HTTPS JWKS 与 Redis 会话投影适配器冻结)
  > SPEC 43 (网关访问认证与会话围栏冻结)
  > SPEC 42 (委托密钥轮转与服务装配冻结)
  > SPEC 41 (认证与委托密码学实现冻结)
  > SPEC 40 (Phase-01 安全核心实现冻结)
  > SPEC 39 (后端构建与 Reactor 基础冻结)
  > SPEC 38 (核心授权机器契约冻结)
  > SPEC 37 (Code-Ready 实现契约冻结)
  > SPEC 36 (一致性审查与准入冻结)
  > SPEC 24 ~ 35 (各专业领域详细设计与冻结)
  > SPEC 01 ~ 23 (早期概念基线与规划)
```

- **开放决策寄存器（`DEC-001`** **\~** **`DEC-014`）**：在生产环境未接入外部 HSM/KMS 或定制阈值前，系统代码必须严格保持 **Fail-Closed 安全默认值**。

***

### 1.3 八大微服务上下文职责与物理库归属矩阵

系统严格按领域驱动设计（DDD）划分为八大独立微服务上下文（Bounded Context），各服务独占物理数据库与 Schema，杜绝跨库直连与跨库 JOIN：

| 微服务模块                           | 物理库名                 | 核心上下文职责                                                                                             | 核心实体 / 聚合根                                                               | 依赖边界与通讯模式                               |
| :------------------------------ | :------------------- | :-------------------------------------------------------------------------------------------------- | :----------------------------------------------------------------------- | :-------------------------------------- |
| **`iam-gateway`**               | 无 (无状态)              | 统一接入网关、ES256 令牌验签、Redis 会话版本单调围栏拦截、租户与主体签名委托头注入、网络速率限流。                                             | 无状态路由网关                                                                  | 外部流量入口；与 Redis 交互；向后端服务路由并注入委托头         |
| **`iam-auth-service`**          | iam\_auth\`          | 凭据管理、Argon2id 密码散列、OAuth 2.1 令牌签发、HTTPS JWKS 密钥轮转、Refresh Token 家族式轮换与盗用检测、WebAuthn/Passkey。        | `Credential`, `AuthSession`, `RefreshToken`, `WebAuthn`                  | 监听凭据重置事件；发布会话创建/吊销事件至 Outbox            |
| **`iam-identity-service`**      | iam\_identity\`      | 租户生命周期、用户主数据管理（含部门/岗位归属及强退会话）、角色定义、动态菜单配置与发布、职责分离 (SoD) 校验、权限审批流真实业务执行。                             | `Tenant`, `User`, `Role`, `Menu`, `PermissionApproval`                   | 租户与用户事实源；发布用户停用、角色变更事件                  |
| **`iam-organization-service`**  | iam\_organization\`  | 组织机构与部门（Department）层级树治理、独立岗位（Position）主数据维护、部门成员关联检索、团队（Team）与团队角色（TeamRole）协作。                    | `Organization`, `Position`, `Team`, `TeamRole`, `Closure`                | 组织人事事实源；闭包表维护；向授权服务提供团队关系               |
| **`iam-authorization-service`** | iam\_authorization\` | 统一授权决策引擎（RBAC + TeamRole + ShareACL）、7 类行级数据范围编译、7 类列级动态掩码脱敏与写保护、ABAC 条件 DSL 内存求值器、决策解释器 (Explain)。 | `Resource`, `Operation`, `Policy`, `DataScope`, `FieldPolicy`, `Explain` | 授权核心 PDP；消费共享与权限事件物化投影；提供决策 API         |
| **`iam-sharing-service`**       | iam\_sharing\`       | 细粒度资源实例共享、文件夹级联继承共享、资源集合共享、单调纪元围栏（Projection Epoch）、跨库 Seata 协同。                                    | `ShareAcl`, `ShareInheritance`, `ShareCollection`                        | 共享事实源；发布共享授予/撤销事件并推进 Epoch              |
| **`iam-file-service`**          | iam\_file\`          | 企业级大文件秒传、分片直传、断点续传、CAS 物理合并、动态签名水印、压缩包炸弹与 DLP 扫描、Glacier 冷归档、S204 容灾。                               | `LogicalFile`, `PhysicalObject`, `UploadSession`, `ScanResult`           | 直传 S3 兼容对象存储（RustFS）；触发异步扫描；提供水印预览与流式下载 |
| **`iam-audit-service`**         | iam\_audit\`         | 全链路安全与操作审计日志归集、OLAP 多维高速检索（引擎可切换，见 §14.2）、冷归档导出编排。                                                  | `AuditLog`, `AuditArchiveRow`, `AuditArchiveExportSummary`               | 异步消费全域审计事件；提供多维查询与报表分析                  |
| **`iam-job-service`**           | iam\_job\`           | 分布式作业调度、孤儿会话回收、共享过期对账收敛、存储配额定期巡检与一致性校准。                                                             | `ScheduledJob`, `JobExecutionLog`                                        | 独立调度服务；定时调度各微服务维护任务                     |

***

### 1.4 DDD 六边形架构分层铁律与纯 XML 持久化规约

#### 依赖倒置与分层隔离铁律

每个微服务严格按 DDD 六边形架构划分为四个顶层包：

```text
cc.ivera.iam.<service>
├── domain          # 纯 Java 领域层：聚合根、实体、值对象、领域服务（如 ConditionDslEvaluator）
├── application     # 应用服务层：*UseCase、入站命令/查询、出站端口接口 (port.out.*)
├── infrastructure  # 基础设施层：MyBatis-Plus Mapper、持久化行对象 (*Row)、仓储适配器 (Jdbc*Repository)、MQ/Redis 适配器
└── interfaces      # 接口契约层：REST Controller、请求/响应 DTO、输入参数校验
```

- **领域层（`domain`）红线**：
  - 必须保持 100% 纯 Java POJO 实现。
  - **严禁**导入 `org.springframework.*`、`com.baomidou.mybatisplus.*`、`java.sql.*` 或 `javax.sql.*`。
  - 保持无外部依赖、高度可独立单测与逻辑自闭合。
- **应用层（`application`）红线**：
  - 仅依赖领域模型和自身定义的出站端口（`port.out.*`）。
  - **严禁**直接耦合基础设施层实现类（如 `Jdbc*Repository`）、MyBatis Mapper 或 Spring MVC 注解。
- **接口层（`interfaces`）红线**：
  - 严格调用应用层 UseCase。
  - **严禁**越过应用层直接操作 Mapper 或 Repository 仓储实现。

#### 持久层铁律（100% MyBatis-Plus + 纯 XML 集中管理）

根据 SPEC 47 §5 与架构红线要求：

1. **绝对禁止内联与注解 SQL**：
   - 生产代码中**严禁**使用 Spring `JdbcTemplate`、`NamedParameterJdbcTemplate`、原生 `Connection` 以及 MyBatis `@Select` / `@Insert` / `@Update` / `@Delete` 注解。
2. **纯 XML 集中管理**：
   - 所有 SQL 集中存放在各模块 `src/main/resources/mapper/**/*.xml` 中，与 `infrastructure.persistence.mapper.*Mapper` 接口方法一一同名映射。
3. **参数化防注入绑定**：
   - XML SQL 中一律使用 `#{...}` 进行参数绑定，**严禁**使用 `${...}` 字符串拼接。
4. **Flyway 版本化迁移**：
   - 表结构及数据约束变更必须通过对应微服务的 `src/main/resources/db/migration/V<N>__*.sql` 脚本交付，严禁直接篡改历史迁移文件。

***

### 1.5 PEP PDP PIP 分布式授权架构体系

平台构建标准 XACML 分布式授权模型：

```mermaid
graph LR
    User["Client 客户端"] --> Gateway["Gateway PEP<br/>粗粒度认证与路由阻断"]
    Gateway --> BizSvc["业务微服务 PEP<br/>细粒度切面与数据权限拦截"]
    BizSvc --> PDP["iam-authorization-service (PDP)<br/>统一授权决策引擎"]
    PDP --> PIP1["iam-identity (PIP)"]
    PDP --> PIP2["iam-organization (PIP)"]
    PDP --> PIP3["iam-sharing (PIP)"]
```

- **Gateway PEP**：拦截无有效 Token、Token 已过期、租户处于非活动状态或被会话版本围栏命中的恶意流量。
- **Business PEP**：在业务微服务入口根据 `@PreAuthorize` 替代方案——动态方法注解 `@RequirePermission(resource="...", operation="...")`，向 PDP 发起鉴权并提取 Obligations。
- **PDP (Authorization Service)**：综合 RBAC 全局角色、TeamRole 团队角色、ShareACL 共享规则与 ABAC Condition DSL，执行单次判定，毫秒级响应决策。

***

### 1.6 全局统一 API 响应契约与错误处理模型

平台所有对外暴露及内部通信的 HTTP REST API 一律遵循统一响应封包与错误码规范：

#### 统一成功响应结构

```json
{
  "success": true,
  "code": "OK",
  "message": "Operation executed successfully",
  "data": { ... },
  "traceId": "trace-819283719283",
  "timestamp": "2026-10-24T22:30:00.123Z"
}
```

#### 统一异常响应结构

```json
{
  "success": false,
  "code": "IAM_AUTH_CREDENTIAL_INVALID",
  "message": "Invalid username or password",
  "errorDetails": [
    { "field": "password", "message": "Password hash verification failed" }
  ],
  "traceId": "trace-819283719283",
  "timestamp": "2026-10-24T22:30:00.123Z"
}
```

#### 核心 HTTP 状态码映射标准

- `200 OK`：读写操作成功执行；
- `400 Bad Request`：入参 Schema 校验失败（如正则不符、缺少必要字段）；
- `401 Unauthorized`：未登录、Token 无效、Token 过期或被会话版本围栏强退；
- `403 Forbidden`：权限不足（无正向 Grant、ABAC 条件未满足、SoD 冲突）；
- `404 Not Found`：目标资源实体不存在；
- `409 Conflict`：业务唯一键冲突（如用户名已存在、并发编辑乐观锁冲突、岗位在用不可删）；
- `422 Unprocessable Entity`：业务逻辑校验违背（如组织层级成环、父节点非法）；
- `423 Locked`：文件扫描发现病毒或恶意威胁已被安全锁定；
- `503 Service Unavailable`：投影纪元落后（Fail-Closed 拒绝脏读放行）或关键安全依赖宕机。

> [🔝 回到目录索引](#目录索引)

***

## 第二部分 身份认证 凭据与会话治理领域 (Identity, Authentication and Session)

### 2.1 租户生命周期 状态机与原子引导 (Tenant Bootstrap)

租户是 IAM Platform 的顶级安全边界与多租户硬隔离容器。

#### 租户状态机

```mermaid
stateDiagram-v2
    [*] --> INITIALIZING: 触发引导初始化 (/admin/v1/tenants/bootstrap)
    INITIALIZING --> ACTIVE: 租户、超级管理员、默认角色全部原子落库
    ACTIVE --> SUSPENDED: 欠费或管理员挂起 (网关毫秒级阻断)
    SUSPENDED --> ACTIVE: 解除挂起
    ACTIVE --> TERMINATED: 租户注销 (资源级联锁定与冷归档)
    TERMINATED --> [*]
```

#### 引导初始化流程 (`/admin/v1/tenants/bootstrap`)

1. **幂等控制**：强制请求携带 `Idempotency-Key`。
2. **本地原子事务**：
   - 插入 `iam_tenant`（状态为 `ACTIVE`）；
   - 创建根用户记录并初始化超级管理员凭据；
   - 写入系统初始内置角色与初始系统权限绑定；
   - 写入 Outbox 记录，生成 `TenantBootstrappedEvent` 广播至 RabbitMQ，下游自动分配初始存储配额与审计空间。
3. **租户多租户隔离不变量**：
   - 跨租户数据访问必须经过网关与 MyBatis 租户拦截器，严禁使用非当前租户的 `tenant_id` 执行数据库操作；
   - 租户编码 `tenant_code` 必须符合小写正则 `^[a-z][a-z0-9-]{2,63}$`。

***

### 2.2 用户主数据模型与账号生命周期

#### 物理设计与字段规格（表 `iam_user`）

- `id` (BIGINT)：64 位雪花算法唯一标识。
- `tenant_id` (BIGINT)：租户 ID。
- `username` (VARCHAR)：租户内唯一系统登录名（3-64 位小写字母/数字/下划线）。
- `display_name` (VARCHAR)：用户展示名（真实姓名）。
- `email` (VARCHAR)：工作邮箱（格式校验）。
- `phone` (VARCHAR)：手机号（E.164 或 11 位国内格式）。
- `department_id` (BIGINT)：归属部门 ID（外键关联 iam\_organization.id\`）。
- `position_id` (BIGINT)：担任岗位 ID（外键关联 `iam_position.id`）。
- `status` (VARCHAR)：`ACTIVE`（启用）、`DISABLED`（停用）、`LOCKED`（锁定）。
- `version` (INT)：乐观锁版本号。

#### 账号状态机与会话生命周期联动

- 当管理员调用 `/admin/v1/users/{userId}/disable` 停用账号时，系统在单事务中执行：
  1. 更新 `iam_user.status = 'DISABLED'` 并自增 `version`；
  2. 触发会话吊销端口，更新 Redis 中该用户的 `session_version = session_version + 1`；
  3. 即刻使该用户在所有终端设备持有的 Access Token 失效，网关拦截并返回 `401 IAM_AUTH_USER_DISABLED`。
- 账号启用端点 `/admin/v1/users/{userId}/enable` 更新状态为 `ACTIVE`，允许发起全新登录认证。

***

### 2.3 现代化凭据核验体系 (Argon2id WebAuthn Passkey)

#### Argon2id 密码哈希基线 (RFC 9106)

系统采用 RFC 9106 推荐的 Argon2id 算法存储密码散列值：

- **内存消耗（Memory Cost）**：`65536 KiB`（64 MB）。
- **迭代次数（Iterations / Time Cost）**：`3`。
- **并行线程（Parallelism）**：`1`。
- **盐值（Salt）**：16 字节高熵 CSPRNG 随机数。
- **哈希输出长度**：32 字节（256 位）。
- 格式规范：`$argon2id$v=19$m=65536,t=3,p=1$<salt>$<hash>`。

#### WebAuthn / Passkey 凭据与克隆检测

- 支持基于 FIDO2 / WebAuthn 标准的硬件安全密钥（YubiKey 等）与生物识别（Touch ID / Windows Hello）登录。
- **防克隆重放机制**：数据库单调记录 `sign_count`。认证核验时，客户端上报的计数值必须严格大于数据库存储值；若小于或等于原值，判定为硬件凭据被物理克隆，系统立即将该凭证置为 `REVOKED`，拒绝登录并向管理员告警。

***

### 2.4 双令牌体系与安全轮换协议 (ES256 Token Refresh Cookie)

```mermaid
sequenceDiagram
    autonumber
    actor Client as 浏览器/前端
    participant GW as iam-gateway
    participant Auth as iam-auth-service
    participant Redis as Redis Session Cache

    Client->>Auth: POST /api/v1/auth/login (账号/凭据)
    Auth->>Auth: 校验 Argon2id 密码散列
    Auth->>Redis: 创建会话映射 (sessionId, userId, sessionVersion=1)
    Auth-->>Client: Access Token (ES256 JWT, 有效期15分钟)<br/>Set-Cookie: IAM_REFRESH=rt1... (HttpOnly, Secure, SameSite=Strict, 有效期7天)

    Client->>GW: 携带 Access Token 请求业务 API
    GW->>GW: 本地验签 ES256 (基于 HTTPS JWKS 缓存)
    GW->>Redis: 校验 session_version 是否匹配
    Redis-->>GW: 版本一致，会话合法
    GW->>GW: 注入委托头 X-Iam-User-Id / X-Iam-Tenant-Id
    GW-->>Client: 业务响应 (200 OK)

    Client->>Auth: POST /api/v1/auth/refresh (携 Refresh Cookie 轮换)
    Auth->>Auth: 校验旧 Refresh Token 签名与状态
    Auth->>Auth: 作废旧 Refresh Token，生成新 Token (Token Rotation)
    Auth-->>Client: 新 Access Token + 新 Refresh Cookie
```

1. **Access Token (ES256)**：
   - 寿命：15 分钟短周期；
   - 算法：`ES256`（ECDSA P-256 + SHA-256）；
   - Payload 包含：`sub` (userId), `tenant_id`, `session_id`, `session_version`, `exp`, `iat`。
   - 公钥通过网关及微服务从 `iam-auth-service` 的 `/.well-known/jwks.json` 定期拉取并本地缓存（90 天密钥轮转，7 天宽限期）。
2. **Refresh Token 家族式轮换与盗用检测**：
   - 格式：256 位安全随机串；存储于 HttpOnly、Secure、SameSite=Strict Cookie 中，严禁暴露给前端 JavaScript 读取；
   - 采用严格单次消费（Single-Use）轮换机制；
   - 若系统检测到一个已被消费过的 Refresh Token 被再次提交，判定发生令牌盗用（Token Theft），系统即刻撤销该会话家族（Session Family）下的所有有效令牌与活跃 Session。

***

### 2.5 Redis 单调递增会话围栏 (Session Version Fence) 与全端强退

为实现无状态 JWT 的秒级吊销，引入 Redis 单调递增会话围栏：

- **Redis 键设计**：`iam:session:ver:{tenantId}:{userId}` -> `current_version` (INT)。
- **网关阻断逻辑**：> **会话有效性判定规则**：`Token.session_version < Redis.current_version` ==> `REJECT (401 IAM_AUTH_SESSION_REVOKED)`
- **全端强退接口（`/admin/v1/users/{userId}/kick`）**：
  管理员触发强退时，调用 Redis `INCR` 递增该键，使得该用户在 PC、手机、平板上的所有持有旧版 JWT 的会话在下一次请求网关时全部瞬时失效。

***

### 2.6 职责分离 (SoD) 静态与动态互斥矩阵

- **静态职责分离（Static SoD）**：在角色配置与授权绑定时，禁止同一用户同时持有互斥角色（如“会计”与“出纳”、“开发工程师”与“生产运维工程师”）。
- **动态职责分离（Dynamic SoD）**：在审批流与单笔交易场景中，单据的申请人禁止担任该单据的审批人，单据初审人禁止担任终审人，系统自动校验并阻断越权。

***

### 2.7 员工入职与离职端到端闭环流水线

#### 员工入职全流程 (Onboarding)

1. HR/管理员在控制台调用 `/admin/v1/users` 创建用户，录入真实姓名、部门（Department）、岗位（Position）及初始角色；
2. 系统生成初始凭据，写入 `iam_user`，并通过事务 Outbox 投递 `UserCreatedEvent`；
3. 员工首次登录，强制修改初始密码，密码哈希通过 Argon2id 加密持久化；
4. 颁发双令牌，建立活跃登录会话。

#### 员工离职全流程 (Offboarding)

1. 管理员在控制台调用 `/admin/v1/users/{userId}/disable`；
2. 用户主数据状态置为 `DISABLED`；
3. Redis `session_version` 立即自增，网关秒级阻断所有旧令牌；
4. 员工所持有的所有团队角色和资源共享进入级联清理或冻结队列；
5. 生成 `UserDisabledEvent` 广播全网，审计中心记录完整离职溯源日志。

***

### 2.8 全局在线会话看板与精细化会话强退治理

在多租户分布式架构中，除用户维度整体踢出（`POST /admin/v1/users/{userId}/sessions/kick`）外，系统提供了全局在线登录会话看板与单会话强退能力：

1. **在线会话全息看板 (`GET /admin/v1/sessions`)**：
   - 支持按租户隔离分页检索全量登录会话（支持 `userId` 与 `status` 过滤）；
   - 展示会话生命周期属性：会话 ID（`sessionId`）、用户 ID（`userId`）、客户端环境（`deviceType`）、最近访问时间（`lastAccessAt`）、绝对过期时间（`absoluteExpireAt`）及状态（`ACTIVE`、`REVOKED`、`EXPIRED`）。
2. **精准会话强退 (`POST /admin/v1/sessions/{sessionId}/revoke`)**：
   - 管理员可针对异常 IP、可疑设备或单一失窃会话进行即时强制下线；
   - 强退流水线：
     1. 原子更新 `iam_login_session` 状态为 `REVOKED`，记录 `revoked_at` 与 `revoke_reason`，并递增 `session_version`；
     2. 同步撤销关联于该会话的所有轮换 Refresh Token；
     3. 触发 Redis 会话投影更新与网关会话围栏（Session Version Fence）阻断，使该会话的旧 Access Token 立即失效返回 `401 Unauthorized`。

***

### 2.9 通用数据字典扩展管理 (Data Dictionary Master Data)

为满足企业多租户业务系统对主数据枚举、状态标签与业务分类的可配置化需求，身份服务提供通用数据字典扩展模块（Data Dictionary Module）：

1. **字典分类模型 (`iam_dict_type`)**：
   - 维护业务字典类型（如性别 `sys_user_sex`、文件安全等级 `file_security_level`、审批策略模式等）；
   - 支持租户隔离、唯一编码约束（`uk_dict_type`）、逻辑删除（`delete_marker`）与启用/停用状态控制；
   - 管理端点：`GET /admin/v1/dicts/types`、`POST /admin/v1/dicts/types`、`PUT /admin/v1/dicts/types/{id}`、`DELETE /admin/v1/dicts/types/{id}`。
2. **字典键值项模型 (`iam_dict_data`)**：
   - 维护各字典分类下的具体键值对（`dict_label`、`dict_value`、`sort_order`、`is_default`）；
   - 支持表现层样式属性绑定（`css_tag`，如 `success`、`processing`、`warning`、`error`），前端统一通过 AntD Tag 渲染；
   - 提供按字典类型快速检索活跃选项端点（`GET /admin/v1/dicts/data/type/{dictType}`），为全系统下拉选择框与表格列标签提供统一元数据驱动。

> [🔝 回到目录索引](#目录索引)

***

## 第三部分 组织机构 部门与岗位主数据领域 (Organization, Department and Position Master Data)

### 3.1 组织机构与部门 (Department) 树形层级治理模型

组织机构与部门构成企业行政管理的主骨架：

```mermaid
graph TD
    Root["集团公司 (Root Org)"]
    DeptA["华北研发中心 (Department)"]
    DeptB["华东运营中心 (Department)"]
    DeptA1["基础架构部 (Sub-Dept)"]
    DeptA2["业务研发部 (Sub-Dept)"]

    Root --> DeptA
    Root --> DeptB
    DeptA --> DeptA1
    DeptA --> DeptA2
```

#### 数据库物理设计（`iam_organization`）

- `iam_organization`：存储部门节点属性（`id`, `tenant_id`, `parent_id`, `org_code`, `org_name`, `materialized_path`, `depth`, `status`, `delete_marker`, `version`），以**物化路径**（`materialized_path`，形如 `/1/5/12/`）+ `depth`（`CHECK (depth <= 32)`）替代闭包表，配套索引 `idx_organization_path (tenant_id, materialized_path(512))` 与 `idx_organization_parent (tenant_id, parent_id, status)`。
- 支持部门的创建、修改、启用、停用及树形查询。
- **停用级联约束**：当父部门停用时，下级所有子部门及归属人员的行政有效性受到约束。

***

### 3.2 物化路径 (Materialized Path) 高性能树遍历与防环算法

每个节点在写入时冗余存储从根到自身的路径（`/根ID/…/自身ID/`），以单表前缀匹配替代闭包表的多行维护，天然避免 N 层闭包膨胀：

- `materialized_path` (VARCHAR(2048))：根到自身的 ID 路径，创建时由父节点路径拼接（根节点为 `/自身ID/`）；
- `depth` (SMALLINT UNSIGNED)：层级深度，`CHECK (depth <= 32)` 限制最大嵌套。

#### 极速展开子树与向上寻根

- 查询指定部门的所有子孙部门（包含自身）：按路径前缀匹配
  ```sql
  SELECT id FROM iam_organization
   WHERE tenant_id = #{tenantId} AND materialized_path LIKE CONCAT(#{currentDeptPath}, '%')
  ```
- 查询指定部门的祖先路径：路径本身即祖先链，按 `/` 切分即可还原层级，无需反向查询。

#### 防环校验与防孤儿算法

- 当修改部门的 `parent_id` 时，系统必须执行闭包检索：> **层级防环约束**：`target_parent_id ∈ Descendants(current_org_id)` ==> 阻断移动并抛出 `422 IAM_ORG_HIERARCHY_CYCLE`
- 严禁将部门移动至自身或其子孙节点下，杜绝形成逻辑孤岛环路。

***

### 3.3 独立岗位 (Position) 业务主数据模型与防删保护

岗位（Position）是独立于权限角色的业务职位实体（表 `iam_position`）：

- **设计铁律**：严禁将“岗位”偷换为“角色”或“团队”。岗位是人员行政名册的业务职位属性，角色是权限系统的集合。
- **物理结构**：`id`, `tenant_id`, `code` (如 `TECH_LEAD`), `name` (如“技术组长”), `sort_order`, `status` (`ACTIVE`/`DISABLED`), `created_at`, `updated_at`。
- **防删保护**：当尝试物理删除岗位时，系统必须统计在用人员数：> **在用防删保护约束**：`Count(users where position_id = targetId) > 0` ==> 阻断删除并返回 `409 IAM_POSITION_IN_USE`

***

### 3.4 团队 (Team) 与团队角色 (Team Role) 矩阵式协作授权

团队用于打破传统科层制部门界限，支持敏捷项目、虚拟工作组协同：

- 团队成员可来自不同部门；
- 团队内定义专用的**团队角色（Team Role）**（如“项目负责人”、“外部观察员”）；
- **权限时效性与边界收敛**：团队角色赋予的权限严格受限于所属团队范围；一旦用户从团队中移除，其附随的全部团队角色与共享权限立即自动回收。

***

### 3.5 部门-岗位-人员三维模型与直属成员查询闭环

```text
       ┌────────────────────────┐
       │ Department 部门主数据  │
       └───────────┬────────────┘
                   │ 1:N 归属
                   ▼
       ┌────────────────────────┐         1:N 任职 ┌────────────────────────┐
       │   User 人员主数据      │ ◄────────────────┤  Position 岗位主数据   │
       └────────────────────────┘                  └────────────────────────┘
```

- 提供标准端点 `/admin/v1/organizations/{id}/members`，一键实时拉取属于该部门的所有成员信息（用户 ID、真实姓名、用户名、分配的岗位名称、邮箱、手机号及在职状态），形成企业人事治理闭环。

> [🔝 回到目录索引](#目录索引)

***

## 第四部分 动态菜单与功能权限发布领域 (Dynamic Menu and Server-Driven UI)

### 4.1 目录 (DIRECTORY) 菜单 (MENU) 与按钮 (BUTTON) 三级元数据模型

物理表 `iam_menu` 支撑企业管理系统的动态菜单与权限配置体系：

```mermaid
graph LR
    DIR["DIRECTORY 目录<br/>(前端路由容器，用于导航分组折叠)"] --> MENU["MENU 菜单<br/>(对应实际路由页面与前端视图组件)"]
    MENU --> BTN["BUTTON 按钮/操作<br/>(页面内具体操作项，绑定权限标识)"]
```

- **DIRECTORY（目录）**：一级/二级分组导航，拥有路径前缀与菜单图标，不绑定视图组件。
- **MENU（菜单）**：承载实际业务操作视图，绑定前端组件路径（如 `identity/UsersPage`）与路由（如 `/identity/users`）。
- **BUTTON（按钮）**：挂载在菜单下的操作级权限节点，绑定原子权限标识（如 `user:create`, `user:kick`）。

***

### 4.2 路由组件与权限标识 (Permission String) 绑定机制

- `code`：唯一菜单识别码（如 `identity-users`）。
- `title`：国际化或多语言显示标题（如“用户管理”）。
- `path`：前端路由访问路径（如 `/identity/users`）。
- `component`：前端懒加载视图组件路径（如 `identity/UsersPage`）。
- `icon`：Ant Design 标准图标名称。
- `permission`：后端资源操作映射的权限字符（如 `identity:user:list`）。
- `sort_order`：菜单树同层级排序权重值。

***

### 4.3 草稿与发布两阶段状态机 (DRAFT to PUBLISHED)

```mermaid
stateDiagram-v2
    [*] --> DRAFT: 创建新菜单项 (createMenu)
    DRAFT --> DRAFT: 编辑配置/拖拽排序 (updateMenu/reorder)
    DRAFT --> PUBLISHED: 单节点发布 (publishMenu)
    DRAFT --> PUBLISHED: 一键全量发布 (publishAllMenus)
    PUBLISHED --> DRAFT: 再次编辑配置，自动进入待发布状态
    PUBLISHED --> [*]: 彻底删除 (deleteMenu)
```

- **隔离性保障**：管理员对菜单的调整在未发布前始终保持为 `DRAFT` 状态；只有点击“发布”后，状态推进为 `PUBLISHED`，生产端用户拉取导航配置时方可实时生效。

***

### 4.4 服务端驱动前端表现层 (useServerMetadata 与平滑降级)

- 前端初始化与路由导航严格调用 `/admin/v1/navigation/schema` 获取已发布的活动菜单树。
- **页面操作鉴权**：页面通过 `usePageSchema(pageKey)` 动态获取服务端授权的可操作按钮集。若服务端离线或降级，前端执行**安全平滑降级**保障用户界面基本可用，而后端网关与微服务执行严密鉴权保证安全边界。
- **`hasOperation` 入参契约**：服务端 `PageOperation(controlId, operationId, title, actionType)` 中 `controlId` 是按钮 DOM 标识（`btn-*`），`operationId` 才是权限码（`resource:action`）；前端 `hasOperation(...)` **只能传 `operationId`**，传 `controlId` 不会报错但恒为 `false`，会静默隐藏全部写操作（DEF-146）。该契约由后端 `GetPageSchemaUseCaseTest`（校验 `operationId`/`controlId` 形态且互不相等）与前端 `tests/workflow-and-metadata.test.ts`（禁止 `hasOperation('btn-...')` 字面量）双向守护。

> [🔝 回到目录索引](#目录索引)

***

## 第五部分 权限审批流与业务执行闭环领域 (Approval and Real Action Execution)

### 5.1 权限申请类型与数据模型

权限审批流（物理表 `iam_permission_approval`）提供企业合规的权限申请机制，支持三种标准申请：

| 申请类型 (`request_type`) | 业务目标          | 目标标识 (`target_id`)           | 审批执行目标表                | 审批通过真实动作                  |
| :-------------------- | :------------ | :--------------------------- | :--------------------- | :------------------------ |
| `ROLE_ASSIGN`         | 申请租户全局角色      | 角色 ID (`iam_role.id`)        | `iam_user_role`        | 原子插入用户角色映射并刷新权限缓存         |
| `TEAM_ROLE_ASSIGN`    | 申请加入团队并担任团队角色 | 团队角色 ID (`iam_team_role.id`) | `iam_team_member_role` | 寻址团队 ID，原子插入团队成员及团队角色     |
| `RESOURCE_SHARE`      | 申请访问特定资源实例共享  | 分享规则 ID (`iam_share_acl.id`) | `iam_share_acl`        | 激活共享规则并自增单调递增投影纪元 (Epoch) |

#### 核心物理模型设计（`iam_permission_approval`）

- `id` (BIGINT)：雪花 ID；
- `tenant_id` (BIGINT)：租户 ID；
- `applicant_user_id` (BIGINT)：申请人 ID；
- `request_type` (VARCHAR)：申请类型；
- `target_id` (BIGINT)：申请目标实体 ID；
- `target_name` (VARCHAR)：目标名称快照；
- `justification` (VARCHAR)：申请合规事由；
- `duration_hours` (INT)：申请权限时效（小时）；
- `status` (VARCHAR)：审批状态；
- `approver_user_id` (BIGINT)：审批人 ID；
- `decision_comment` (VARCHAR)：审批批语；
- `decided_at` (DATETIME)：裁决时间戳；
- `version` (INT)：乐观锁版本号。

***

### 5.2 审批生命周期状态机

```mermaid
stateDiagram-v2
    [*] --> PENDING: 员工发起申请 (submitRequest)
    PENDING --> APPROVED: 审批人同意 (approveRequest)
    PENDING --> REJECTED: 审批人驳回 (rejectRequest)
    PENDING --> EXPIRED: 超出有效期未处理 (Job 定时扫描)
    APPROVED --> [*]: 真实赋权落库生效
    REJECTED --> [*]: 流程终结
```

#### 动态职责分离（Dynamic SoD）防范自我审批

- 校验规则：> **动态职责分离约束**：`applicant_user_id == approver_user_id` ==> 阻断审批并抛出 `403 IAM_SOD_SELF_APPROVAL_DENIED`
- 申请人严禁审批自己的提权申请，保障企业权限合规边界。

***

### 5.3 审批批准后真实业务动作执行闭环

**铁律：审批通过必须实际执行底层业务赋权，严禁仅修改审批单状态。**

当审批人调用 `/api/v1/approvals/{id}/approve` 批准申请时，`PermissionApprovalUseCase` 必须通过出站端口原子触发底层赋权：

```mermaid
sequenceDiagram
    autonumber
    actor Approver as 审批人
    participant Controller as PermissionApprovalController
    participant UseCase as PermissionApprovalUseCase
    participant Mapper as IdentityPersistenceMapper
    participant TargetTable as 业务授权物理表

    Approver->>Controller: POST /api/v1/approvals/{id}/approve
    Controller->>UseCase: approveRequest(tenantId, id, approverUserId, comment)

    alt 申请类型 = ROLE_ASSIGN
        UseCase->>TargetTable: insertUserRoleApproval -> 写入 iam_user_role
    else 申请类型 = TEAM_ROLE_ASSIGN
        UseCase->>Mapper: findTeamIdByTeamRole(targetId) -> 寻址归属团队
        UseCase->>TargetTable: insertTeamMemberRoleApproval -> 写入 iam_team_member_role
    else 申请类型 = RESOURCE_SHARE
        UseCase->>TargetTable: insertShareAclApproval -> 写入 iam_share_acl (ACTIVE)
    end

    UseCase->>Mapper: 更新审批单状态为 APPROVED，记录审批人与审批时间
    UseCase-->>Controller: 返回执行成功响应
    Controller-->>Approver: 200 OK
```

- **原子性与失败回滚**：审批状态变更与实际权限事实落库在同一个本地数据库事务中执行，若赋权失败，审批单状态无条件回滚，绝不产生“已批准却未赋权”的脏状态。

> [🔝 回到目录索引](#目录索引)

***

## 第六部分 多维统一授权与决策引擎领域 (Unified Authorization and Decision Engine)

### 6.1 应用-服务-资源-操作 (Application-Service-Resource-Operation) 模型

权限实体建立严谨的四层元数据分级关系：

- **Application（应用）**：顶层企业业务系统注册（如 ERP、CRM、文件中心）。
- **Service（微服务）**：承载具体业务能力的微服务单元。
- **Resource（资源类型）**：受权限保护的业务实体（如 `Order` 订单、`File` 文档）。
- **Operation（操作原子）**：资源上的具体动词（如 `read`、`create`、`approve`、`download`）。

```mermaid
graph TD
    App["Application 应用 (e.g. IAM, ERP)"]
    Svc["Service 微服务 (e.g. identity-service, order-service)"]
    Res["Resource 业务资源 (e.g. User, Order, File)"]
    Op["Operation 原子动词 (e.g. read, update, delete, approve)"]

    App --> Svc
    Svc --> Res
    Res --> Op
```

***

### 6.2 RBAC 与 TeamRole 与 ShareACL 多轨合并决策流水线与算法伪代码

#### 决策流水线 5 步走

1. **基础资源与操作有效性校验**：确认目标资源及操作在系统中处于已启用状态；
2. **共享 ACL 投影单调纪元围栏**：校验本地投影纪元，一旦落后触发 Fail-Closed；
3. **多轨正向授权事实收集**：收集主体命中的全局角色（RBAC）、所属团队角色（TeamRole）及直接分享（ShareACL）；若无任何匹配的正向授予，返回 `DENY`；
4. **ABAC Condition DSL 动态条件求值**：逐一评估绑定的条件策略，任一不满足即返回 `DENY`；
5. **义务组装（Obligations）**：计算行级数据范围（DataScope）与列级字段脱敏（FieldPolicy），随响应返回。

#### 授权判定算法伪代码

```java
public AuthorizationResult evaluate(AuthorizationRequest request, AuthorizationFacts facts) {
    // 1. 基础资源与操作有效性校验
    if (!facts.resourceOperationEnabled()) {
        return AuthorizationResult.deny("IAM_AUTHZ_RESOURCE_DISABLED");
    }

    // 2. 检查共享 ACL 投影单调纪元围栏 (Fail-Closed)
    if (!facts.shareProjectionFresh()) {
        return AuthorizationResult.deny("IAM_SHARE_PROJECTION_STALE");
    }

    // 3. 收集所有正向 Grants (RBAC 全局角色 + Team 团队角色 + Share 跨主体分享)
    List<ResolvedGrant> activeGrants = facts.grants().stream()
        .filter(g -> g.effect() == GrantEffect.ALLOW && g.isActiveAt(request.accessTime()))
        .toList();

    if (activeGrants.isEmpty() && facts.shareGrants().isEmpty()) {
        return AuthorizationResult.deny("IAM_AUTHZ_DENIED");
    }

    // 4. 评估 ABAC Condition DSL 动态条件
    for (AbacPolicy policy : facts.abacPolicies()) {
        boolean match = conditionDslEvaluator.evaluate(policy.expression(), request.context());
        if (!match) {
            return AuthorizationResult.deny("IAM_AUTHZ_CONDITION_DENIED");
        }
    }

    // 5. 组装 Obligations (行级数据范围 + 列级字段脱敏策略)
    Map<String, Object> obligations = new HashMap<>();
    obligations.put("dataScopes", compileDataScopes(facts.roleDataScopes()));
    obligations.put("fieldGrants", compileFieldPolicies(facts.roleFieldPolicies(), facts.maskStrategies()));

    return AuthorizationResult.allow(obligations);
}
```

***

### 6.3 统一授权决策流水线与 API 映射机制

网关或内部业务服务发起鉴权调用 `/internal/v1/authorization/check`：

- **请求入参**：
  ```json
  {
    "tenantId": "1",
    "userId": "10029384",
    "resourceKey": "order",
    "operationKey": "read",
    "context": {
      "ip": "10.0.1.20",
      "departmentId": "2001",
      "deviceTrust": "HIGH"
    }
  }
  ```
- **响应内容**：
  ```json
  {
    "decision": "ALLOW",
    "decisionId": "9182371982739182",
    "reasonCode": "IAM_AUTHZ_ALLOWED",
    "permissionVersion": 12,
    "obligations": {
      "dataScopes": [
        { "scopeType": "DEPT_AND_CHILDREN", "deptId": "2001" }
      ],
      "fieldGrants": {
        "customerName": { "readable": true, "maskStrategy": "CHINESE_NAME" },
        "costPrice": { "readable": false, "hidden": true }
      }
    }
  }
  ```

***

### 6.4 ABAC 策略与受限安全 Condition DSL 规约 (DEC-014)

#### 受限语法规格（DEC-014）

为防范动态条件表达式求值被利用进行远程代码执行（RCE）或消耗过多服务器资源，引擎实现了专用的**受限语法求值器（`ConditionDslEvaluator`）**：

- **最大表达式长度**：≤ 1024 字符。
- **最大 AST 语法树深度**：≤ 8 层。
- **最大 Token 词法数**：≤ 64 个。
- **支持的操作符**：`==`, `!=`, `>`, `>=`, `<`, `<=`, `in`, `contains`, `startsWith`, `endsWith`, `&&`, `||`, `!`, `matches`（受限安全正则）。
- **Fail-Closed 原则**：若表达式解析出错、环境上下文缺失属性或超出复杂度上限，求值器一律抛出异常并直接触发 `DENY`，绝不回退放行。

#### BNF 语法规格

```ebnf
Expression   ::= LogicalOr
LogicalOr    ::= LogicalAnd ( "||" LogicalAnd )*
LogicalAnd   ::= Equality ( "&&" Equality )*
Equality     ::= Relational ( ( "==" | "!=" ) Relational )*
Relational   ::= Primary ( ( ">" | ">=" | "<" | "<=" | "in" | "contains" | "startsWith" | "endsWith" | "matches" ) Primary )*
Primary      ::= Identifier | Literal | "(" Expression ")" | "!" Primary
```

***

### 6.5 决策解释器 (Explain Engine 与数据脱敏推理追溯)

针对合规审计与权限排错，提供 `/internal/v1/authorization/decisions/{decisionId}/explain` 端点：

- 清晰还原决策判定链（评估时刻、版本、命中的 Role/TeamRole/Share 依据、ABAC 评估逻辑）；
- **数据脱敏保护**：Explain 结果自动隐藏客户敏感数据、密码散列或商业机密谓词，保障推理透明度与数据隐私安全。

> [🔝 回到目录索引](#目录索引)

***

## 第七部分 行级数据范围与列级字段安全领域 (Data Scope and Field Policy)

### 7.1 7 类行级数据范围模型与 AST 谓词生成模板

| 范围类型 (`scope_type`) | 语义解释与生成 SQL 谓词模板                                                                                                                                         |
| :------------------ | :------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `ALL`               | 租户内全量数据放行（无额外行级过滤）                                                                                                                                       |
| `SELF`              | 仅本人创建/所属的数据：`WHERE creator_id = #{currentUserId}`                                                                                                        |
| `DEPT`              | 仅本部门的数据：`WHERE dept_id = #{currentDeptId}`                                                                                                               |
| `DEPT_AND_CHILDREN` | 本部门及全部子孙部门：`WHERE dept_id IN (SELECT id FROM iam_organization WHERE tenant_id = #{tenantId} AND materialized_path LIKE CONCAT(#{currentDeptPath}, '%'))` |
| `TEAM`              | 仅所属团队的数据：`WHERE team_id = #{currentTeamId}`                                                                                                              |
| `SPECIFIED_TEAM`    | 指定选中的团队清单：`WHERE team_id IN (#{teamId1}, #{teamId2}, ...)`                                                                                               |
| `CUSTOM_SQL`        | 预先在平台配置并审核通过的参数化安全 SQL 模板                                                                                                                                |

***

### 7.2 数据范围 SQL 谓词编译与 MyBatis 拦截器防注入

- **MyBatis 拦截器集成**：通过 `iam-data-permission-spring-boot-starter` 自动拦截业务 SQL。
- **AST 语法树注入**：利用 JSqlParser 在查询语句的 `WHERE` 条件中自动以 `AND (...)` 形式追加数据范围谓词。
- **全生命周期防注入**：拼接谓词内的变量一律使用参数化占位符，严禁字符串拼装。

***

### 7.3 列级字段读写隐藏策略 (READ WRITE HIDE)

- **READ**：允许在接口响应中读取（若配置脱敏规则则返回掩码后文本）。
- **WRITE**：允许客户端在 `POST`/`PUT` 请求中提交该字段；若未授权写，`FieldWritePlan` 直接丢弃或抛出 `403 IAM_FIELD_WRITE_DENIED`。
- **HIDE**：完全不可见，网关与序列化器直接将其从 JSON 输出中剔除或置 `null`。

***

### 7.4 字段动态脱敏引擎 (TypedMasker 7 类掩码算法)

脱敏引擎支持 7 类预置安全掩码策略：

1. **CHINESE\_NAME**：李\*、张\*丰。
2. **PHONE**：`138****1234`（前 3 后 4）。
3. **ID\_CARD**：`110101********1234`（前 6 后 4）。
4. **BANK\_CARD**：`622202******1234`（前 6 后 4）。
5. **EMAIL**：`z***n@example.com`。
6. **PASSWORD**：恒定输出 `"******"`。
7. **CUSTOM\_MASK**：自定义前后保留位数的通用掩码。

> **Fail-Closed 降级**：当脱敏规则缺失、配置损坏或源字符串长度不足以安全切分时，一律回退为全局全掩码 `"***"`，绝不泄露原始明文。

> [🔝 回到目录索引](#目录索引)

***

## 第八部分 细粒度资源跨主体共享领域 (Resource Sharing and ACL)

### 8.1 共享范围与继承机制 (Instance Folder Collection)

- **INSTANCE（单实例共享）**：精确指定某一个资源对象（如某份指定文件、某张指定订单）授权给特定人员或团队。
- **FOLDER\_INHERITED（文件夹级联继承）**：将目录容器授权给主体，该目录下所有新建或移动进入的子文件与子目录自动继承相同的访问策略。
- **COLLECTION（资源集合打包共享）**：将多个离散资源归组为一个业务包进行批量分享。

#### 目标主体展开

共享支持向 `USER`、`TEAM`、`ROLE`、`TEAM_ROLE` 四类主体授予；授权引擎在决策时自动扁平化展开。

***

### 8.2 共享权限边界校验与传递性重分享 (Reshare) 防越权

- **权利下限原则**：授予者的操作集合与字段权限集合构成共享的硬上限。授予者严禁把自身不具备的操作权限授予第三方（`403 IAM_SHARE_OPERATION_ESCALATION`）。
- **转分享控制（Reshare）**：只有原分享明确赋予了 `can_reshare = true` 属性时，被授权主体才可二次向下转分享，且转分享的权限范围必须为原权限的严格子集。

***

### 8.3 跨服务投影纪元单调围栏 (Projection Epoch Fence)

跨服务共享 ACL 采用异步事件投影到授权服务本地缓存。为防止由于网络延迟导致的“早熟消费”或“已撤销权限死灰复燃”，采用单调纪元围栏机制：

```mermaid
sequenceDiagram
    autonumber
    participant Share as iam-sharing-service
    participant MQ as RabbitMQ
    participant Authz as iam-authorization-service

    Share->>Share: 撤销分享 (Revoke) -> Epoch 从 3 增至 4
    Share->>MQ: 发送 ShareRevokedEvent (Epoch=4)
    Note over Authz: 此时收到业务决策请求，要求 Epoch=4
    alt 本地 applied_epoch < expected_epoch (例如 applied_epoch=3)
        Authz-->>Authz: 判定投影滞后，触发 Fail-Closed!
        Authz-->>Client: 503 IAM_SHARE_PROJECTION_STALE (拒绝脏读放行)
    else 接收到 MQ 事件并成功落库
        Authz->>Authz: applied_epoch 更新为 4
        Authz-->>Client: 允许正常评估决策 (基于最新撤销事实)
    end
```

***

### 8.4 Seata 分布式事务与跨库撤销最终一致性

- 在跨租户资源归属解绑等关键强一致性场景，通过集成 Seata AT/TCC 模式协同多个微服务的分布式事务；
- 异步补偿兜底：结合事务 Outbox 与定时 Reconciliation Job，实现分布式最终一致性闭环。

> [🔝 回到目录索引](#目录索引)

***

## 第九部分 企业文件传输与数据安全防泄漏领域 (Corporate File and DLP)

### 9.1 前端 Web Worker 哈希秒传与 S3 兼容对象存储分片直传及 CAS 合并

```mermaid
sequenceDiagram
    autonumber
    actor User as 用户界面
    participant Worker as Web Worker
    participant FileSvc as iam-file-service
    participant S3 as RustFS / S3 Storage

    User->>Worker: 传入 File 对象
    Worker->>Worker: 分块流式计算 SHA-256 (不阻塞 UI 渲染)
    Worker-->>User: 返回文件哈希与各分片特征值

    User->>FileSvc: POST /api/v1/files/upload/init (文件大小, SHA-256)
    alt 文件哈希已存在且物理完好 (Instant Upload)
        FileSvc-->>User: 秒传成功，立即返回 FileId (200 OK)
    else 全新文件需要上传
        FileSvc-->>User: 创建分片上传会话，返回分片 Presigned PUT URL 列表
        User->>S3: 直接并发 PUT 各分片字节流到 S3 (绕过应用服务带宽瓶颈)
        User->>FileSvc: POST /api/v1/files/upload/complete (通知合并)
        FileSvc->>S3: CAS 原子确认分片完整性并合并
        FileSvc-->>User: 返回文件创建成功实体
    end
```

***

### 9.2 动态防篡改可见与隐式数字指纹签名水印

文件预览与下载由 `iam-file-service` 提供动态防泄漏保护：

- **显式可见水印**：在 PDF/Office 预览界面渲染半透明平铺水印（包含当前访问用户账号、工号、真实姓名、当前时间戳及租户 Code）。
- **隐式数字指纹**：通过盲水印与防篡改微签名技术嵌入到文档底层，即便遭遇手机拍照或截图，通过溯源工具依然可提取出泄密者身份与请求 TraceId。

***

### 9.3 内容安全检查状态机 (DLP ZIP Bomb 病毒扫描 SPI)

```mermaid
stateDiagram-v2
    [*] --> SCAN_PENDING: 文件物理合并完成
    SCAN_PENDING --> SCANNING: 送入异步检测引擎
    SCANNING --> SAFE: 病毒扫描/敏感DLP/炸弹解包校验均正常
    SCANNING --> INFECTED: 命中病毒或恶意特征 (立即隔离)
    SCANNING --> BOMB_DETECTED: 压缩比超阈值 (100:1) 识别为压缩包炸弹
    SCANNING --> SCAN_FAILED: 检测引擎超时或故障
    SAFE --> [*]: 允许正常下载与预览
    INFECTED --> [*]: 423 IAM_FILE_INFECTED (锁定)
    BOMB_DETECTED --> [*]: 423 IAM_FILE_SCAN_FAILED (拦截)
    SCAN_FAILED --> [*]: Fail-Closed 默认阻断访问
```

***

### 9.4 存储生命周期 Glacier 冷归档与 S204 容灾恢复演练

- **存储分层**：支持标准存储（Standard）-> 低频访问（IA）-> 归档存储（Glacier）自动生命周期流转。
- **物理安全擦除（D-18）**：删除文件经软删除静默期后，通过 S3 兼容存储（RustFS）适配器触发底层扇区覆写与物理 Object 彻底擦除。
- **S204 容灾演练**：提供跨区域多活、多 Bucket 异步双写与冷备灾难恢复演练机制。

> [🔝 回到目录索引](#目录索引)

***

## 第十部分 物理数据库设计与 Flyway Schema 规格 (Physical Database Schema)

### 10.1 数据库总体策略与基线规范

- **数据库引擎**：MySQL 8.4 LTS+，InnoDB，`utf8mb4_0900_ai_ci`。
- **时间标准**：全库统一使用 UTC 时间戳，精度统一采用 `DATETIME(3)`。
- **主键策略**：业务表统一采用 `BIGINT` 64 位整型（Snowflake / MyBatis-Plus ASSIGN\_ID），严禁跨服务依赖自增序列。
- **逻辑删除索引规范**：为防止软删除记录与新建记录在业务唯一索引上冲突，统一采用版本号或状态复合索引，严禁设计无法重用的唯一键。

***

### 10.2 iam\_auth 数据库核心表 DDL 与索引

> 物理结构以 `iam-auth-service/src/main/resources/db/migration/V1`\~`V9` 为唯一权威；本节为与实现一致的合并视图（含后续迁移追加的列、索引与约束）。

#### `iam_password_credential`（密码凭据表）

```sql
CREATE TABLE `iam_password_credential` (
    `id` BIGINT UNSIGNED NOT NULL COMMENT '凭据ID',
    `tenant_id` BIGINT UNSIGNED NOT NULL COMMENT '租户ID',
    `user_id` BIGINT UNSIGNED NOT NULL COMMENT '关联用户ID',
    `password_phc` VARCHAR(255) NOT NULL COMMENT 'Argon2id PHC 串；明文与裸摘要均不落库',
    `password_version` BIGINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '密码版本，用于令牌失效判定',
    `status` VARCHAR(32) NOT NULL COMMENT 'ACTIVE / RESET_REQUIRED / DISABLED',
    `changed_at` DATETIME(3) NOT NULL COMMENT '最近一次密码变更时间',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_password_user` (`tenant_id`, `user_id`),
    CONSTRAINT `ck_password_status` CHECK (`status` IN ('ACTIVE','RESET_REQUIRED','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='认证密码凭据表';
```

> 单用户单凭据模型：一个 `(tenant_id, user_id)` 只允许一条密码记录；多标识（用户名/邮箱/手机号）登录由 `iam_identity.iam_user_identity` 承载，本表不重复存储登录标识（`V1__auth_baseline.sql`）。

#### `iam_user_security_state`（用户安全状态表）

```sql
CREATE TABLE `iam_user_security_state` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `user_id` BIGINT UNSIGNED NOT NULL,
    `token_version` BIGINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '令牌世代，递增即全量失效',
    `password_version` BIGINT UNSIGNED NOT NULL DEFAULT 1,
    `login_failure_count` INT UNSIGNED NOT NULL DEFAULT 0 COMMENT '滑动窗口内失败次数',
    `failure_window_start_at` DATETIME(3) NULL,
    `lock_until` DATETIME(3) NULL COMMENT '锁定截止时间',
    `last_password_change_at` DATETIME(3) NULL,
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_security_user` (`tenant_id`, `user_id`),
    KEY `idx_security_lock` (`lock_until`, `tenant_id`, `user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户安全状态表（锁定与令牌世代）';
```

#### `iam_login_session`（登录会话表）

```sql
CREATE TABLE `iam_login_session` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `session_id` BIGINT UNSIGNED NOT NULL COMMENT '对外会话标识（64 位，响应中字符串化）',
    `user_id` BIGINT UNSIGNED NOT NULL,
    `status` VARCHAR(32) NOT NULL COMMENT 'ACTIVE / REVOKED / EXPIRED',
    `device_id_hash` BINARY(32) NULL COMMENT '设备ID 摘要，不落明文',
    `device_type` VARCHAR(32) NULL,
    `user_agent_hash` BINARY(32) NULL COMMENT 'User-Agent 摘要，不落明文',
    `login_ip_prefix` VARBINARY(16) NULL COMMENT '登录 IP 前缀（脱敏），不落完整 IP',
    `last_access_at` DATETIME(3) NOT NULL,
    `idle_expire_at` DATETIME(3) NOT NULL COMMENT '空闲过期时间',
    `absolute_expire_at` DATETIME(3) NOT NULL COMMENT '绝对过期时间',
    `last_strong_auth_at` DATETIME(3) NOT NULL COMMENT '最近一次强认证时间',
    `revoked_at` DATETIME(3) NULL,
    `revoke_reason` VARCHAR(128) NULL,
    `session_version` BIGINT UNSIGNED NOT NULL DEFAULT 1,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_login_session_id` (`session_id`),
    KEY `idx_session_user` (`tenant_id`, `user_id`, `status`, `absolute_expire_at`),
    KEY `idx_session_cleanup` (`status`, `idle_expire_at`, `id`),
    KEY `idx_session_tenant_status_id` (`tenant_id`, `status`, `id`),
    KEY `idx_session_status_updated` (`status`, `updated_at`),
    KEY `idx_session_status_abs_expire` (`status`, `absolute_expire_at`),
    CONSTRAINT `ck_session_status` CHECK (`status` IN ('ACTIVE','REVOKED','EXPIRED')),
    CONSTRAINT `ck_session_expiry` CHECK (`absolute_expire_at` > `created_at` AND `idle_expire_at` <= `absolute_expire_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='登录会话主表';
```

> 会话采用"空闲 + 绝对"双过期：`idle_expire_at` 由每次访问续期，`absolute_expire_at` 不可续期；设备与 UA 仅存摘要，IP 仅存前缀（脱敏红线）。后补索引见 `V8`、`V9`。

#### `iam_login_delivery`（登录投递确认与对账表）

```sql
CREATE TABLE `iam_login_delivery` (
    `session_id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `user_id` BIGINT UNSIGNED NOT NULL,
    `request_id` VARCHAR(128) NOT NULL COMMENT '仅用于关联，绝不作去重键',
    `delivery_status` VARCHAR(32) NOT NULL COMMENT 'PENDING / CONFIRMED / RECONCILED',
    `confirm_before` DATETIME(3) NOT NULL COMMENT '必须确认的截止时间',
    `confirmed_at` DATETIME(3) NULL,
    `reconciled_at` DATETIME(3) NULL,
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`session_id`),
    KEY `idx_login_delivery_reconcile` (`delivery_status`, `confirm_before`, `session_id`),
    KEY `idx_login_delivery_user` (`tenant_id`, `user_id`, `created_at`, `session_id`),
    KEY `idx_login_delivery_status_updated` (`delivery_status`, `updated_at`),
    CONSTRAINT `ck_login_delivery_status` CHECK (`delivery_status` IN ('PENDING','CONFIRMED','RECONCILED')),
    CONSTRAINT `ck_login_delivery_terminal_time` CHECK (
        (`delivery_status` = 'PENDING' AND `confirmed_at` IS NULL AND `reconciled_at` IS NULL)
        OR (`delivery_status` = 'CONFIRMED' AND `confirmed_at` IS NOT NULL AND `reconciled_at` IS NULL)
        OR (`delivery_status` = 'RECONCILED' AND `confirmed_at` IS NULL AND `reconciled_at` IS NOT NULL)
    ),
    CONSTRAINT `ck_login_delivery_deadline` CHECK (`confirm_before` > `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='登录投递确认与孤儿会话对账表';
```

#### `iam_refresh_token`（轮换刷新令牌表）

```sql
CREATE TABLE `iam_refresh_token` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `user_id` BIGINT UNSIGNED NOT NULL,
    `session_id` BIGINT UNSIGNED NOT NULL COMMENT '关联 iam_login_session.session_id',
    `token_family_id` BIGINT UNSIGNED NOT NULL COMMENT '轮换家族ID，重用即整族失效',
    `token_hash` BINARY(32) NOT NULL COMMENT 'HMAC-SHA-256 摘要；原始令牌绝不落库',
    `parent_token_id` BIGINT UNSIGNED NULL COMMENT '轮换前驱令牌',
    `replaced_by_token_id` BIGINT UNSIGNED NULL COMMENT '轮换后继令牌',
    `status` VARCHAR(32) NOT NULL COMMENT 'ACTIVE / ROTATED / REVOKED / REUSED / EXPIRED',
    `issued_at` DATETIME(3) NOT NULL,
    `expire_at` DATETIME(3) NOT NULL,
    `rotated_at` DATETIME(3) NULL,
    `revoked_at` DATETIME(3) NULL,
    `revoke_reason` VARCHAR(128) NULL,
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_refresh_hash` (`token_hash`),
    KEY `idx_refresh_session` (`tenant_id`, `session_id`, `status`, `expire_at`),
    KEY `idx_refresh_family` (`tenant_id`, `token_family_id`, `status`),
    KEY `idx_refresh_cleanup` (`status`, `expire_at`, `id`),
    KEY `idx_refresh_tenant_user_status` (`tenant_id`, `user_id`, `status`),
    KEY `idx_refresh_tenant_status` (`tenant_id`, `status`),
    CONSTRAINT `ck_refresh_status` CHECK (`status` IN ('ACTIVE','ROTATED','REVOKED','REUSED','EXPIRED')),
    CONSTRAINT `ck_refresh_expiry` CHECK (`expire_at` > `issued_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='刷新令牌轮换表';
```

> 后补的 `idx_refresh_tenant_user_status`、`idx_refresh_tenant_status` 服务于用户/租户级批量吊销热点路径（`V8`）。

#### `iam_webauthn_credential`（FIDO2 Passkey 凭据表）

```sql
CREATE TABLE `iam_webauthn_credential` (
    `id` BIGINT NOT NULL,
    `tenant_id` BIGINT NOT NULL,
    `user_id` BIGINT NOT NULL,
    `credential_id` VARCHAR(255) NOT NULL,
    `public_key_cose` TEXT NOT NULL COMMENT 'COSE 编码公钥',
    `sign_count` BIGINT NOT NULL DEFAULT 0 COMMENT '防克隆计数器',
    `aaguid` VARCHAR(64) NULL,
    `transports` VARCHAR(255) NULL COMMENT '认证器传输方式',
    `device_name` VARCHAR(128) NOT NULL COMMENT '用户可读设备名',
    `status` VARCHAR(32) NOT NULL COMMENT 'ACTIVE / REVOKED',
    `created_at` TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    `last_used_at` TIMESTAMP(6) NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_iam_webauthn_cred` (`tenant_id`, `credential_id`),
    KEY `idx_iam_webauthn_cred_user` (`tenant_id`, `user_id`, `status`),
    CONSTRAINT `ck_iam_webauthn_cred_status` CHECK (`status` IN ('ACTIVE','REVOKED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='WebAuthn 硬件凭据表';
```

> 唯一键为 `(tenant_id, credential_id)`：不同租户注册同一认证器的场景互不冲突（`V5__webauthn_passkey_v2.sql`）。

#### `iam_webauthn_challenge`（WebAuthn 仪式挑战表）

```sql
CREATE TABLE `iam_webauthn_challenge` (
    `challenge_id` VARCHAR(64) NOT NULL,
    `tenant_id` BIGINT NOT NULL,
    `user_id` BIGINT NULL COMMENT '注册后可空（登录前置阶段仅知用户名）',
    `username` VARCHAR(128) NULL,
    `ceremony_type` VARCHAR(32) NOT NULL COMMENT 'REGISTRATION / AUTHENTICATION',
    `challenge_b64` VARCHAR(255) NOT NULL,
    `rp_id` VARCHAR(255) NOT NULL,
    `status` VARCHAR(32) NOT NULL COMMENT 'PENDING / CONSUMED / EXPIRED',
    `expires_at` TIMESTAMP(6) NOT NULL,
    `created_at` TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (`challenge_id`),
    KEY `idx_iam_webauthn_chl_tenant` (`tenant_id`, `status`, `expires_at`),
    KEY `idx_iam_webauthn_chl_expires` (`expires_at`),
    CONSTRAINT `ck_iam_webauthn_ceremony` CHECK (`ceremony_type` IN ('REGISTRATION','AUTHENTICATION')),
    CONSTRAINT `ck_iam_webauthn_chl_status` CHECK (`status` IN ('PENDING','CONSUMED','EXPIRED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='WebAuthn 仪式挑战表（一次性、限时）';
```

#### `iam_idempotency_record`（幂等重放记录表）

```sql
CREATE TABLE `iam_idempotency_record` (
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `idempotency_key` VARCHAR(128) NOT NULL,
    `request_hash` CHAR(64) NOT NULL COMMENT '请求体摘要，用于同键不同体判定',
    `status` VARCHAR(16) NOT NULL COMMENT 'IN_FLIGHT / COMMITTED（应用层枚举）',
    `response_status` INT NULL,
    `response_content_type` VARCHAR(255) NULL,
    `response_body` LONGBLOB NULL COMMENT '重放响应体',
    `expires_at` DATETIME(3) NOT NULL,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`tenant_id`, `idempotency_key`),
    KEY `idx_idempotency_expires` (`expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='幂等重放记录表';
```

#### `sys_outbox_event`（事务性本地 Outbox 表）

```sql
CREATE TABLE `sys_outbox_event` (
    `id` BIGINT UNSIGNED NOT NULL,
    `event_id` BIGINT UNSIGNED NOT NULL COMMENT '对外事件号（64 位）',
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `aggregate_type` VARCHAR(64) NOT NULL,
    `aggregate_id` BIGINT UNSIGNED NOT NULL,
    `aggregate_version` BIGINT UNSIGNED NOT NULL,
    `event_type` VARCHAR(128) NOT NULL,
    `schema_version` INT UNSIGNED NOT NULL,
    `exchange_name` VARCHAR(128) NOT NULL,
    `routing_key` VARCHAR(128) NOT NULL,
    `payload` JSON NOT NULL,
    `event_status` VARCHAR(32) NOT NULL COMMENT 'PENDING / CLAIMED / PUBLISHED / DEAD / DISCARDED',
    `retry_count` INT UNSIGNED NOT NULL DEFAULT 0,
    `next_retry_at` DATETIME(3) NULL,
    `claim_owner` VARCHAR(128) NULL COMMENT '中继实例标识（抢占式投递）',
    `claim_until` DATETIME(3) NULL,
    `last_error_code` VARCHAR(128) NULL,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `published_at` DATETIME(3) NULL,
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_outbox_event` (`event_id`),
    KEY `idx_outbox_relay` (`event_status`, `next_retry_at`, `id`),
    KEY `idx_outbox_claim` (`event_status`, `claim_until`, `id`),
    KEY `idx_outbox_aggregate` (`tenant_id`, `aggregate_type`, `aggregate_id`, `aggregate_version`),
    KEY `idx_outbox_status_published` (`event_status`, `published_at`),
    CONSTRAINT `ck_outbox_status` CHECK (`event_status` IN ('PENDING','CLAIMED','PUBLISHED','DEAD','DISCARDED')),
    CONSTRAINT `ck_outbox_claim_pair` CHECK (
        (`event_status` = 'CLAIMED' AND `claim_owner` IS NOT NULL AND `claim_until` IS NOT NULL)
        OR (`event_status` <> 'CLAIMED' AND `claim_owner` IS NULL AND `claim_until` IS NULL)
    ),
    CONSTRAINT `ck_outbox_published_at` CHECK (
        (`event_status` = 'PUBLISHED' AND `published_at` IS NOT NULL)
        OR (`event_status` <> 'PUBLISHED' AND `published_at` IS NULL)
    ),
    CONSTRAINT `ck_outbox_retry_count` CHECK (`retry_count` <= 20)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='事务性 Outbox 事件表';
```

> 抢占式投递模型：中继以 `(event_status, next_retry_at, id)` 拉取、以 `claim_owner/claim_until` 声明租约；投递失败按有界指数退避重试，累计达到 `iam.outbox.relay.max-attempts`（默认 **5**，对齐 DEC-012）后转入 `DEAD`；`ck_outbox_retry_count` 的 20 为列级物理上限（`V2__session_projection_outbox.sql`）。`idx_outbox_status_published` 支撑 `PUBLISHED` 记录的有界保留清理（`V7`）。`DISCARDED` 为人工放弃终态（`V12`/`V9`/`V13` 放开 `ck_outbox_status`），不由 relay 扫描、不参与保留清理（见 §14.2.5）。

#### 跨库只读视图（`V6__identity_read_views.sql`）

登录链路只读消费身份主数据，不在 `iam_auth` 复制存储：

```sql
CREATE OR REPLACE VIEW iam_tenant AS SELECT * FROM iam_identity.iam_tenant;
CREATE OR REPLACE VIEW iam_user AS SELECT * FROM iam_identity.iam_user;
CREATE OR REPLACE VIEW iam_user_identity AS SELECT * FROM iam_identity.iam_user_identity;
```

> 视图仅授予 `SELECT`，写入权仍归 `iam_identity`，保证身份主数据的单一写入口。

***

### 10.3 iam\_identity 数据库核心表 DDL 与索引

> 物理结构以 `iam-identity-service/src/main/resources/db/migration/V1`\~`V11` 为唯一权威；本节为与实现一致的合并视图。

#### `iam_tenant`（租户表）

```sql
CREATE TABLE `iam_tenant` (
    `id` BIGINT UNSIGNED NOT NULL COMMENT '租户ID',
    `tenant_code` VARCHAR(64) NOT NULL COMMENT '租户编码',
    `tenant_name` VARCHAR(128) NOT NULL COMMENT '租户名称',
    `status` VARCHAR(32) NOT NULL COMMENT 'INITIALIZING, ACTIVE, SUSPENDED, DISABLED',
    `delete_marker` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '逻辑删除标记',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_tenant_code` (`tenant_code`, `delete_marker`),
    KEY `idx_tenant_status` (`status`, `id`),
    CONSTRAINT `ck_tenant_status` CHECK (`status` IN ('INITIALIZING','ACTIVE','SUSPENDED','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='租户表';
```

> `status` 无默认值，租户创建态由应用层显式写入 `INITIALIZING`；逻辑删除以 `delete_marker` 并入唯一键与查询前缀（`V1__identity_baseline.sql`）。

#### `iam_user`（用户主数据表）

```sql
CREATE TABLE `iam_user` (
    `id` BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `tenant_id` BIGINT UNSIGNED NOT NULL COMMENT '租户ID',
    `username` VARCHAR(128) NULL COMMENT '系统用户名（可空，邀请态未填写）',
    `display_name` VARCHAR(128) NOT NULL COMMENT '展示名',
    `email` VARCHAR(320) NULL COMMENT '邮箱',
    `phone` VARCHAR(32) NULL COMMENT '手机号',
    `department_id` BIGINT UNSIGNED NULL COMMENT '归属部门ID（V4）',
    `position_id` BIGINT UNSIGNED NULL COMMENT '分配岗位ID（V4）',
    `status` VARCHAR(32) NOT NULL COMMENT 'INVITED, ACTIVE, DISABLED',
    `delete_marker` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '逻辑删除标记',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_username` (`tenant_id`, `username`, `delete_marker`),
    KEY `idx_user_tenant_status` (`tenant_id`, `status`, `id`),
    KEY `idx_user_department` (`tenant_id`, `department_id`, `status`),
    KEY `idx_user_position` (`tenant_id`, `position_id`, `status`),
    KEY `idx_user_tenant_del_id` (`tenant_id`, `delete_marker`, `id`),
    CONSTRAINT `ck_user_status` CHECK (`status` IN ('INVITED','ACTIVE','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='租户用户表';
```

> `department_id` / `position_id` 由 `V4__user_department_position_support.sql` 后置追加（`department_id` 位于 `phone` 之后、`position_id` 位于 `department_id` 之后），并配套 `idx_user_department`、`idx_user_position`；`idx_user_tenant_del_id` 由 `V11` 补充支撑用户列表分页。

#### `iam_user_identity`（用户登录标识表）

```sql
CREATE TABLE `iam_user_identity` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `user_id` BIGINT UNSIGNED NOT NULL,
    `identity_type` VARCHAR(32) NOT NULL COMMENT 'USERNAME, EMAIL, PHONE',
    `identity_key` VARBINARY(64) NOT NULL COMMENT 'HMAC of canonical identity; key is not stored in DB',
    `credential_ref` BIGINT UNSIGNED NULL COMMENT '凭据引用ID',
    `status` VARCHAR(32) NOT NULL COMMENT 'ACTIVE, DISABLED',
    `delete_marker` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '逻辑删除标记',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_identity` (`tenant_id`, `identity_type`, `identity_key`, `delete_marker`),
    KEY `idx_identity_user` (`tenant_id`, `user_id`, `status`),
    CONSTRAINT `ck_identity_type` CHECK (`identity_type` IN ('USERNAME','EMAIL','PHONE')),
    CONSTRAINT `ck_identity_status` CHECK (`status` IN ('ACTIVE','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户登录标识表';
```

> 标识明文不落库：`identity_key` 仅存规范化标识的 HMAC 摘要（`VARBINARY(64)`），唯一性以 `(tenant_id, identity_type, identity_key, delete_marker)` 保证；`credential_ref` 指向凭据记录而非内联存储（`V1__identity_baseline.sql`）。登录链路只读视图见 §10.2。

#### `iam_role` 与 `iam_user_role`（全局角色与用户角色映射表）

```sql
CREATE TABLE `iam_role` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `role_code` VARCHAR(64) NOT NULL,
    `role_name` VARCHAR(128) NOT NULL,
    `description` VARCHAR(500) NULL,
    `priority` INT NOT NULL DEFAULT 0 COMMENT '角色优先级',
    `status` VARCHAR(32) NOT NULL COMMENT 'ACTIVE, DISABLED',
    `delete_marker` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '逻辑删除标记',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_role_code` (`tenant_id`, `role_code`, `delete_marker`),
    KEY `idx_role_tenant_status` (`tenant_id`, `status`, `id`),
    CONSTRAINT `ck_role_status` CHECK (`status` IN ('ACTIVE','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='系统角色表';

CREATE TABLE `iam_user_role` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `user_id` BIGINT UNSIGNED NOT NULL,
    `role_id` BIGINT UNSIGNED NOT NULL,
    `status` VARCHAR(32) NOT NULL COMMENT 'ACTIVE, REVOKED, EXPIRED',
    `active_slot` TINYINT UNSIGNED NULL COMMENT '1 for active; NULL after revoke',
    `start_time` DATETIME(3) NOT NULL,
    `expire_time` DATETIME(3) NULL,
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_role_active` (`tenant_id`, `user_id`, `role_id`, `active_slot`),
    KEY `idx_user_role_subject` (`tenant_id`, `user_id`, `status`, `expire_time`),
    KEY `idx_user_role_role` (`tenant_id`, `role_id`, `status`),
    CONSTRAINT `ck_user_role_status` CHECK (`status` IN ('ACTIVE','REVOKED','EXPIRED')),
    CONSTRAINT `ck_user_role_slot` CHECK (`active_slot` IS NULL OR `active_slot` = 1),
    CONSTRAINT `ck_user_role_time` CHECK (`expire_time` IS NULL OR `expire_time` > `start_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='用户角色关系表';
```

> 授予时效模型：`active_slot` 为 `1` 表示当前生效、撤销后置 `NULL`，借 MySQL 唯一键对 `NULL` 不参与比较的特性实现"同用户同角色仅一条生效授予 + 多条历史撤销记录"；`ck_user_role_time` 保证有效期区间自洽（`V1__identity_baseline.sql`）。

#### `iam_role_menu`（角色菜单授权表）

```sql
CREATE TABLE `iam_role_menu` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `role_id` BIGINT UNSIGNED NOT NULL,
    `menu_id` BIGINT UNSIGNED NOT NULL,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_tenant_role_menu` (`tenant_id`, `role_id`, `menu_id`),
    KEY `idx_role_menu_lookup` (`tenant_id`, `role_id`),
    KEY `idx_role_menu_tenant_menu` (`tenant_id`, `menu_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色菜单授权表';
```

> 导航与按钮可见性由库内授权驱动，`idx_role_menu_lookup` 服务按角色取菜单树，`idx_role_menu_tenant_menu`（`V11`）服务按菜单反查角色的清理；`V7`/`V9` 内置租户 `10001`、`20001` 的菜单树与 `TENANT_ADMIN`、`REGULAR_USER` 的菜单授权种子数据（种子内容不入本 DDL）。

#### `iam_menu`（动态菜单主数据表）

```sql
CREATE TABLE `iam_menu` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `parent_id` BIGINT UNSIGNED NULL,
    `menu_key` VARCHAR(64) NOT NULL COMMENT '菜单唯一编码',
    `title` VARCHAR(128) NOT NULL,
    `path` VARCHAR(256) NULL,
    `icon` VARCHAR(64) NULL,
    `sort_order` INT NOT NULL DEFAULT 0,
    `status` VARCHAR(32) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE, DISABLED',
    `publish_status` VARCHAR(32) NOT NULL DEFAULT 'PUBLISHED' COMMENT 'DRAFT, PUBLISHED',
    `permission_code` VARCHAR(64) NULL COMMENT '关联功能权限码',
    `component` VARCHAR(128) NULL,
    `visible` TINYINT UNSIGNED NOT NULL DEFAULT 1 COMMENT '是否在导航中可见',
    `delete_marker` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '逻辑删除标记',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_menu_key` (`tenant_id`, `menu_key`, `delete_marker`),
    KEY `idx_menu_tenant_parent` (`tenant_id`, `parent_id`, `sort_order`),
    KEY `idx_menu_nav_active` (`tenant_id`, `delete_marker`, `status`, `publish_status`, `sort_order`, `id`),
    CONSTRAINT `ck_menu_status` CHECK (`status` IN ('ACTIVE','DISABLED')),
    CONSTRAINT `ck_menu_publish_status` CHECK (`publish_status` IN ('DRAFT','PUBLISHED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='动态菜单与功能权限表';
```

> 菜单唯一编码为 `menu_key`（非 `code`），并按 `(tenant_id, menu_key, delete_marker)` 唯一；`idx_menu_nav_active`（`V11`）覆盖导航渲染的"租户 + 未删除 + 启用 + 已发布 + 排序"过滤（`V5__menu_management_master_data.sql`）。

#### `iam_sod_policy`（职责分离 SoD 策略表）

```sql
CREATE TABLE `iam_sod_policy` (
    `id` BIGINT NOT NULL,
    `tenant_id` BIGINT NOT NULL,
    `policy_code` VARCHAR(64) NOT NULL,
    `policy_name` VARCHAR(128) NOT NULL,
    `description` VARCHAR(512) NULL,
    `conflicting_role_ids_json` VARCHAR(2000) NOT NULL COMMENT '冲突角色ID集合（JSON 数组）',
    `max_allowed_roles` INT NOT NULL DEFAULT 1 COMMENT '允许并持的最大角色数',
    `enforcement_mode` VARCHAR(32) NOT NULL DEFAULT 'STATIC' COMMENT 'STATIC, DYNAMIC',
    `severity` VARCHAR(32) NOT NULL DEFAULT 'HIGH' COMMENT 'CRITICAL, HIGH, MEDIUM',
    `status` VARCHAR(32) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE, DISABLED',
    `version` BIGINT NOT NULL DEFAULT 1 COMMENT '乐观锁版本',
    `created_at` TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    `updated_at` TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (`id`),
    CONSTRAINT `uk_iam_sod_policy_code` UNIQUE (`tenant_id`, `policy_code`),
    KEY `idx_iam_sod_tenant_status` (`tenant_id`, `status`, `id`),
    KEY `idx_sod_tenant_created` (`tenant_id`, `created_at`, `id`),
    CONSTRAINT `ck_iam_sod_mode` CHECK (`enforcement_mode` IN ('STATIC','DYNAMIC')),
    CONSTRAINT `ck_iam_sod_severity` CHECK (`severity` IN ('CRITICAL','HIGH','MEDIUM')),
    CONSTRAINT `ck_iam_sod_status` CHECK (`status` IN ('ACTIVE','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='职责分离(SoD)策略表';
```

> 该表由 `V3__sod_and_approval_workflow_v2.sql` 建立，迁移脚本未显式声明表选项（沿用库默认 `InnoDB` / `utf8mb4_0900_ai_ci`），且 `created_at` / `updated_at` 采用 `TIMESTAMP(6)`；`idx_sod_tenant_created` 由 `V11` 追加。冲突角色集合以 JSON 字符串存储，判定由应用层解析并 Fail-Closed。

#### `iam_permission_approval_request`（权限申请与审批表）

```sql
CREATE TABLE `iam_permission_approval_request` (
    `id` BIGINT NOT NULL,
    `tenant_id` BIGINT NOT NULL,
    `applicant_user_id` BIGINT NOT NULL,
    `request_type` VARCHAR(32) NOT NULL COMMENT 'ROLE_ASSIGN, TEAM_ROLE_ASSIGN, RESOURCE_SHARE',
    `target_id` BIGINT NOT NULL COMMENT '目标实体ID',
    `target_name` VARCHAR(128) NOT NULL,
    `justification` VARCHAR(1000) NOT NULL COMMENT '申请原因',
    `duration_hours` INT NOT NULL DEFAULT 168 COMMENT '时效(小时)',
    `status` VARCHAR(32) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING, IN_PROGRESS, RETURNED_FOR_REVISION, APPROVED, REJECTED, CANCELLED, GRANT_BLOCKED_SOD',
    `process_instance_id` VARCHAR(64) NULL COMMENT 'Flowable 流程实例ID（V8）',
    `workflow_key` VARCHAR(128) NULL COMMENT '流程定义 Key（V8）',
    `workflow_version` INT NULL COMMENT '流程定义版本（V8）',
    `approver_user_id` BIGINT NULL,
    `decision_comment` VARCHAR(512) NULL,
    `decided_at` TIMESTAMP(6) NULL,
    `version` BIGINT NOT NULL DEFAULT 1 COMMENT '乐观锁版本',
    `created_at` TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_approval_process_instance` (`tenant_id`, `process_instance_id`),
    KEY `idx_iam_approval_tenant_status` (`tenant_id`, `status`, `created_at`),
    KEY `idx_approval_tenant_created` (`tenant_id`, `created_at`, `id`),
    CONSTRAINT `ck_iam_approval_type` CHECK (`request_type` IN ('ROLE_ASSIGN','TEAM_ROLE_ASSIGN','RESOURCE_SHARE')),
    CONSTRAINT `ck_iam_approval_status` CHECK (`status` IN ('PENDING','IN_PROGRESS','RETURNED_FOR_REVISION','APPROVED','REJECTED','CANCELLED','GRANT_BLOCKED_SOD'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='权限申请审批表';
```

> `V3` 建表时仅含基础审批列，`V8__approval_workflow_integration.sql` 追加 `process_instance_id` / `workflow_key` / `workflow_version` 并重建 `ck_iam_approval_status`（新增 `IN_PROGRESS`、`RETURNED_FOR_REVISION`、`GRANT_BLOCKED_SOD`，移除 `EXPIRED`），同时以 `uk_approval_process_instance` 保证同一流程实例不重复挂载；`idx_approval_tenant_created` 由 `V11` 追加。表选项与时间列类型沿用 `V3` 建表定义（未显式声明引擎，采用库默认；时间列为 `TIMESTAMP(6)`）。

#### `iam_dict_type` 与 `iam_dict_data`（通用数据字典类型与键值项表）

```sql
CREATE TABLE `iam_dict_type` (
    `id` BIGINT UNSIGNED NOT NULL COMMENT '字典类型ID',
    `tenant_id` BIGINT UNSIGNED NOT NULL COMMENT '租户ID',
    `dict_type` VARCHAR(64) NOT NULL COMMENT '字典类型唯一编码',
    `dict_name` VARCHAR(128) NOT NULL COMMENT '字典类型名称',
    `status` VARCHAR(32) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE, DISABLED',
    `description` VARCHAR(255) NULL COMMENT '描述说明',
    `delete_marker` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '逻辑删除标记',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_dict_type` (`tenant_id`, `dict_type`, `delete_marker`),
    KEY `idx_dict_type_tenant` (`tenant_id`, `status`),
    CONSTRAINT `ck_dict_type_status` CHECK (`status` IN ('ACTIVE','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='通用数据字典类型主表';

CREATE TABLE `iam_dict_data` (
    `id` BIGINT UNSIGNED NOT NULL COMMENT '字典数据ID',
    `tenant_id` BIGINT UNSIGNED NOT NULL COMMENT '租户ID',
    `dict_type` VARCHAR(64) NOT NULL COMMENT '归属字典类型编码',
    `dict_label` VARCHAR(128) NOT NULL COMMENT '字典展示标签',
    `dict_value` VARCHAR(128) NOT NULL COMMENT '字典键值',
    `sort_order` INT NOT NULL DEFAULT 0 COMMENT '排序权重',
    `status` VARCHAR(32) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE, DISABLED',
    `css_tag` VARCHAR(64) NULL COMMENT '前端 Tag 渲染样式属性',
    `is_default` TINYINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '是否为默认选项',
    `description` VARCHAR(255) NULL COMMENT '描述说明',
    `delete_marker` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '逻辑删除标记',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_dict_data_value` (`tenant_id`, `dict_type`, `dict_value`, `delete_marker`),
    KEY `idx_dict_data_type` (`tenant_id`, `dict_type`, `sort_order`),
    CONSTRAINT `ck_dict_data_status` CHECK (`status` IN ('ACTIVE','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='通用数据字典键值数据表';
```

> 字典类型与键值项均以 `delete_marker` 参与业务唯一键，支持逻辑删除后重建同编码；`is_default` 为 `TINYINT UNSIGNED` 布尔位（`V6__dict_management_master_data.sql`）。

#### `iam_ui_page_schema` 与 `iam_ui_field_schema`（页面与字段元数据表）

```sql
CREATE TABLE `iam_ui_page_schema` (
    `page_key` VARCHAR(64) NOT NULL COMMENT '页面唯一编码（主键）',
    `title` VARCHAR(128) NOT NULL,
    `resource_type` VARCHAR(64) NOT NULL,
    `operations_json` JSON NOT NULL COMMENT '操作按钮元数据',
    `columns_json` JSON NOT NULL COMMENT '表格列元数据',
    `status` VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 1,
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`page_key`),
    KEY `idx_ui_page_schema_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='页面元数据表';

CREATE TABLE `iam_ui_field_schema` (
    `resource_type` VARCHAR(64) NOT NULL COMMENT '资源类型（主键）',
    `fields_json` JSON NOT NULL COMMENT '字段元数据',
    `status` VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 1,
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`resource_type`),
    KEY `idx_ui_field_schema_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='字段元数据表';
```

> 两表以业务编码（`page_key` / `resource_type`）为主键而非自增 ID，运行时按库内记录覆盖前端静态默认的页面与字段定义（DEF-010，`V10__ui_schema_metadata.sql`）；元数据为全局配置，不含 `tenant_id`。

#### `iam_idempotency_record`（幂等重放记录表）

```sql
CREATE TABLE `iam_idempotency_record` (
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `idempotency_key` VARCHAR(128) NOT NULL,
    `request_hash` CHAR(64) NOT NULL COMMENT '请求体摘要',
    `status` VARCHAR(16) NOT NULL COMMENT 'IN_FLIGHT / COMMITTED（应用层枚举，无 CHECK）',
    `response_status` INT NULL,
    `response_content_type` VARCHAR(255) NULL,
    `response_body` LONGBLOB NULL,
    `expires_at` DATETIME(3) NOT NULL,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`tenant_id`, `idempotency_key`),
    KEY `idx_idempotency_expires` (`expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='幂等重放记录表';
```

> `iam_identity` 库内由 `V2__idempotency_record.sql` 独立建表，结构与 §10.2 `iam_auth` 同名表一致；`status` 取值由应用层约束（无 CHECK），`idx_idempotency_expires` 支撑过期清理。

***

### 10.4 iam\_organization 数据库核心表 DDL 与索引

> 物理结构以 `iam-organization-service/src/main/resources/db/migration/V1`\~`V5` 为唯一权威；本节为与实现一致的合并视图（含后续迁移追加的列、索引与约束）。

#### `iam_organization`（部门/组织表）

```sql
CREATE TABLE `iam_organization` (
    `id` BIGINT UNSIGNED NOT NULL COMMENT '组织ID',
    `tenant_id` BIGINT UNSIGNED NOT NULL COMMENT '租户ID',
    `org_code` VARCHAR(64) NOT NULL COMMENT '组织编码',
    `org_name` VARCHAR(128) NOT NULL COMMENT '组织名称',
    `parent_id` BIGINT UNSIGNED NULL COMMENT '父组织ID，根节点为 NULL',
    `leader_user_id` BIGINT UNSIGNED NULL COMMENT '部门负责人用户ID（V4 追加）',
    `materialized_path` VARCHAR(2048) NOT NULL COMMENT '物化路径，承载祖先链',
    `depth` SMALLINT UNSIGNED NOT NULL COMMENT '层级深度',
    `status` VARCHAR(32) NOT NULL COMMENT 'ACTIVE, DISABLED',
    `delete_marker` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '逻辑删除标记',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_organization_code` (`tenant_id`, `org_code`, `delete_marker`),
    KEY `idx_organization_parent` (`tenant_id`, `parent_id`, `status`),
    KEY `idx_organization_path` (`tenant_id`, `materialized_path`(512)),
    KEY `idx_organization_leader` (`tenant_id`, `leader_user_id`, `status`),
    KEY `idx_org_tenant_del_depth` (`tenant_id`, `delete_marker`, `depth`, `org_code`),
    KEY `idx_org_tenant_parent_del` (`tenant_id`, `parent_id`, `delete_marker`),
    CONSTRAINT `ck_organization_depth` CHECK (`depth` <= 32),
    CONSTRAINT `ck_organization_status` CHECK (`status` IN ('ACTIVE','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='组织机构与部门表';
```

> 组织树以 `materialized_path` 承载祖先链（前缀索引 `materialized_path(512)`），`depth` 上限 32 由 `ck_organization_depth` 兜底；`status` 无默认值，创建态由应用层显式写入。`leader_user_id` 与 `idx_organization_leader` 由 `V4__organization_leader_support.sql` 追加（层级审批路由），`idx_org_tenant_del_depth`、`idx_org_tenant_parent_del` 由 `V5__organization_hot_query_indexes.sql`（DEF-115）补齐热点查询（`V1__organization_team_baseline.sql`）。

#### `iam_position`（岗位主数据表）

```sql
CREATE TABLE `iam_position` (
    `id` BIGINT UNSIGNED NOT NULL COMMENT '岗位ID',
    `tenant_id` BIGINT UNSIGNED NOT NULL COMMENT '租户ID',
    `position_code` VARCHAR(64) NOT NULL COMMENT '岗位编码',
    `position_name` VARCHAR(128) NOT NULL COMMENT '岗位名称',
    `organization_id` BIGINT UNSIGNED NULL COMMENT '归属组织ID',
    `sort_order` INT NOT NULL DEFAULT 0 COMMENT '排序权重',
    `description` VARCHAR(500) NULL COMMENT '描述说明',
    `status` VARCHAR(32) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE, DISABLED',
    `delete_marker` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '逻辑删除标记',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_position_code` (`tenant_id`, `position_code`, `delete_marker`),
    KEY `idx_position_tenant_status` (`tenant_id`, `status`, `sort_order`),
    KEY `idx_position_org` (`tenant_id`, `organization_id`, `status`),
    KEY `idx_position_tenant_del_status` (`tenant_id`, `delete_marker`, `status`, `sort_order`),
    CONSTRAINT `ck_position_status` CHECK (`status` IN ('ACTIVE','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='岗位主数据表';
```

> 岗位编码列名为 `position_code` / `position_name`（非 `code` / `name`），并按 `(tenant_id, position_code, delete_marker)` 唯一以支持逻辑删除后重建同编码；`idx_position_tenant_del_status` 由 `V5`（DEF-115）追加，服务"租户 + 未删除 + 启用 + 排序"的列表查询（`V3__position_master_data.sql`）。

#### `iam_team`（团队主表）

```sql
CREATE TABLE `iam_team` (
    `id` BIGINT UNSIGNED NOT NULL COMMENT '团队ID',
    `tenant_id` BIGINT UNSIGNED NOT NULL COMMENT '租户ID',
    `organization_id` BIGINT UNSIGNED NOT NULL COMMENT '归属组织ID',
    `parent_team_id` BIGINT UNSIGNED NULL COMMENT '父团队ID',
    `team_code` VARCHAR(64) NOT NULL COMMENT '团队编码',
    `team_name` VARCHAR(128) NOT NULL COMMENT '团队名称',
    `materialized_path` VARCHAR(2048) NOT NULL COMMENT '物化路径，承载团队祖先链',
    `depth` SMALLINT UNSIGNED NOT NULL COMMENT '层级深度',
    `status` VARCHAR(32) NOT NULL COMMENT 'ACTIVE, DISABLED',
    `delete_marker` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '逻辑删除标记',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_team_code` (`tenant_id`, `team_code`, `delete_marker`),
    KEY `idx_team_parent` (`tenant_id`, `parent_team_id`, `status`),
    KEY `idx_team_organization` (`tenant_id`, `organization_id`, `status`),
    KEY `idx_team_path` (`tenant_id`, `materialized_path`(512)),
    CONSTRAINT `ck_team_depth` CHECK (`depth` <= 32),
    CONSTRAINT `ck_team_status` CHECK (`status` IN ('ACTIVE','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='团队主表';
```

> 团队为组织下的第二层治理树：以 `organization_id` 挂靠部门，以 `parent_team_id` + `materialized_path` 维护团队内层级，`depth` 上限 32 由 `ck_team_depth` 兜底（`V1__organization_team_baseline.sql`）。

#### `iam_team_role`（团队角色定义表）

```sql
CREATE TABLE `iam_team_role` (
    `id` BIGINT UNSIGNED NOT NULL COMMENT '团队角色ID',
    `tenant_id` BIGINT UNSIGNED NOT NULL COMMENT '租户ID',
    `team_id` BIGINT UNSIGNED NOT NULL COMMENT '归属团队ID',
    `role_code` VARCHAR(64) NOT NULL COMMENT '团队角色编码',
    `role_name` VARCHAR(128) NOT NULL COMMENT '团队角色名称',
    `description` VARCHAR(500) NULL COMMENT '描述说明',
    `status` VARCHAR(32) NOT NULL COMMENT 'ACTIVE, DISABLED',
    `delete_marker` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '逻辑删除标记',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_team_role_code` (`tenant_id`, `team_id`, `role_code`, `delete_marker`),
    KEY `idx_team_role_team` (`tenant_id`, `team_id`, `status`),
    CONSTRAINT `ck_team_role_status` CHECK (`status` IN ('ACTIVE','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='团队角色定义表';
```

> 团队角色按"租户 + 团队 + 角色编码"隔离，`delete_marker` 并入唯一键支持软删后重建同编码（`V1__organization_team_baseline.sql`）。

#### `iam_team_member`（团队成员表）

```sql
CREATE TABLE `iam_team_member` (
    `id` BIGINT UNSIGNED NOT NULL COMMENT '成员关系ID',
    `tenant_id` BIGINT UNSIGNED NOT NULL COMMENT '租户ID',
    `team_id` BIGINT UNSIGNED NOT NULL COMMENT '团队ID',
    `user_id` BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `membership_status` VARCHAR(32) NOT NULL COMMENT 'ACTIVE, LEFT',
    `active_slot` TINYINT UNSIGNED NULL COMMENT '1 表示在团；退出后置 NULL',
    `joined_at` DATETIME(3) NOT NULL COMMENT '加入时间',
    `left_at` DATETIME(3) NULL COMMENT '退出时间',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_team_member_active` (`tenant_id`, `team_id`, `user_id`, `active_slot`),
    KEY `idx_team_member_user` (`tenant_id`, `user_id`, `membership_status`, `team_id`),
    KEY `idx_team_member_active_list` (`tenant_id`, `team_id`, `membership_status`, `active_slot`, `joined_at`, `id`),
    CONSTRAINT `ck_team_member_status` CHECK (`membership_status` IN ('ACTIVE','LEFT')),
    CONSTRAINT `ck_team_member_slot` CHECK (`active_slot` IS NULL OR `active_slot` = 1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='团队成员表';
```

> 与用户角色授予同构的 `active_slot` 时效模型：在团为 `1`、退出后置 `NULL`，借助唯一键对 `NULL` 不比较实现"同用户同团队仅一条在团记录 + 多条历史退出记录"；`idx_team_member_active_list` 由 `V5__organization_hot_query_indexes.sql`（DEF-115）追加，覆盖"团队在册成员列表"热点查询（`V1__organization_team_baseline.sql`）。

#### `iam_team_member_role`（团队成员角色授予表）

```sql
CREATE TABLE `iam_team_member_role` (
    `id` BIGINT UNSIGNED NOT NULL COMMENT '授予关系ID',
    `tenant_id` BIGINT UNSIGNED NOT NULL COMMENT '租户ID',
    `team_id` BIGINT UNSIGNED NOT NULL COMMENT '团队ID',
    `user_id` BIGINT UNSIGNED NOT NULL COMMENT '用户ID',
    `team_role_id` BIGINT UNSIGNED NOT NULL COMMENT '团队角色ID',
    `status` VARCHAR(32) NOT NULL COMMENT 'ACTIVE, REVOKED, EXPIRED',
    `active_slot` TINYINT UNSIGNED NULL COMMENT '1 表示生效；撤销后置 NULL',
    `start_time` DATETIME(3) NOT NULL COMMENT '生效时间',
    `expire_time` DATETIME(3) NULL COMMENT '失效时间，NULL 表示长期有效',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_team_member_role_active` (`tenant_id`, `team_id`, `user_id`, `team_role_id`, `active_slot`),
    KEY `idx_team_member_role_user` (`tenant_id`, `user_id`, `status`, `expire_time`),
    CONSTRAINT `ck_team_member_role_status` CHECK (`status` IN ('ACTIVE','REVOKED','EXPIRED')),
    CONSTRAINT `ck_team_member_role_slot` CHECK (`active_slot` IS NULL OR `active_slot` = 1),
    CONSTRAINT `ck_team_member_role_time` CHECK (`expire_time` IS NULL OR `expire_time` > `start_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='团队成员角色关系表';
```

> 授予维度直接落到 `(tenant_id, team_id, user_id, team_role_id)`，不再经 `team_member_id` 中转；`ck_team_member_role_time` 保证有效期区间自洽（`V1__organization_team_baseline.sql`）。

> `iam_organization` 库内另有 `iam_idempotency_record`，由 `V2__idempotency_record.sql` 独立建表，结构、主键 `(tenant_id, idempotency_key)` 与索引 `idx_idempotency_expires` 与 §10.2 同名表完全一致（`status` 取值由应用层约束、无 CHECK），此处不再重复整段 DDL。

***

### 10.5 iam\_authorization 数据库核心表 DDL 与索引

> 物理结构以 `iam-authorization-service/src/main/resources/db/migration/V1`\~`V11` 为唯一权威；本节为与实现一致的合并视图。

##### RBAC 主数据

#### `iam_application`（应用元数据表）

```sql
CREATE TABLE `iam_application` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `app_code` VARCHAR(64) NOT NULL,
    `app_name` VARCHAR(128) NOT NULL,
    `status` VARCHAR(32) NOT NULL COMMENT 'ACTIVE, DISABLED',
    `delete_marker` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '逻辑删除标记，参与唯一键复用',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_application_code` (`tenant_id`, `app_code`, `delete_marker`),
    CONSTRAINT `ck_application_status` CHECK (`status` IN ('ACTIVE','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='应用元数据表';
```

#### `iam_service`（微服务元数据表）

```sql
CREATE TABLE `iam_service` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `application_id` BIGINT UNSIGNED NOT NULL COMMENT '所属应用ID',
    `service_code` VARCHAR(64) NOT NULL,
    `service_name` VARCHAR(128) NOT NULL,
    `status` VARCHAR(32) NOT NULL COMMENT 'ACTIVE, DISABLED',
    `delete_marker` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_service_code` (`tenant_id`, `application_id`, `service_code`, `delete_marker`),
    KEY `idx_service_application` (`tenant_id`, `application_id`, `status`),
    CONSTRAINT `ck_service_status` CHECK (`status` IN ('ACTIVE','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='微服务元数据表';
```

#### `iam_resource`（业务资源表）

```sql
CREATE TABLE `iam_resource` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `application_id` BIGINT UNSIGNED NOT NULL,
    `service_id` BIGINT UNSIGNED NOT NULL,
    `resource_code` VARCHAR(128) NOT NULL,
    `resource_name` VARCHAR(128) NOT NULL,
    `resource_type` VARCHAR(32) NOT NULL COMMENT 'BUSINESS, MENU, PAGE, BUTTON, DATASET',
    `status` VARCHAR(32) NOT NULL COMMENT 'ACTIVE, DISABLED',
    `sharing_enabled` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否允许跨主体共享',
    `delete_marker` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_resource_code` (`tenant_id`, `service_id`, `resource_code`, `delete_marker`),
    KEY `idx_resource_tenant_status` (`tenant_id`, `status`, `id`),
    CONSTRAINT `ck_resource_type` CHECK (`resource_type` IN ('BUSINESS','MENU','PAGE','BUTTON','DATASET')),
    CONSTRAINT `ck_resource_status` CHECK (`status` IN ('ACTIVE','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='业务资源表';
```

#### `iam_operation`（资源操作原子表）

```sql
CREATE TABLE `iam_operation` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `operation_code` VARCHAR(128) NOT NULL,
    `operation_name` VARCHAR(128) NOT NULL,
    `risk_level` VARCHAR(16) NOT NULL COMMENT 'LOW, MEDIUM, HIGH, CRITICAL',
    `status` VARCHAR(32) NOT NULL COMMENT 'ACTIVE, DISABLED',
    `delete_marker` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_operation_code` (`tenant_id`, `operation_code`, `delete_marker`),
    KEY `idx_operation_tenant_status` (`tenant_id`, `status`, `id`),
    CONSTRAINT `ck_operation_risk` CHECK (`risk_level` IN ('LOW','MEDIUM','HIGH','CRITICAL')),
    CONSTRAINT `ck_operation_status` CHECK (`status` IN ('ACTIVE','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='资源操作原子表';
```

#### `iam_permission`（资源-操作权限点表）

```sql
CREATE TABLE `iam_permission` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `resource_id` BIGINT UNSIGNED NOT NULL,
    `operation_id` BIGINT UNSIGNED NOT NULL,
    `status` VARCHAR(32) NOT NULL COMMENT 'ACTIVE, DISABLED',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_permission_resource_operation` (`tenant_id`, `resource_id`, `operation_id`),
    KEY `idx_permission_tenant_status` (`tenant_id`, `status`, `id`),
    CONSTRAINT `ck_permission_status` CHECK (`status` IN ('ACTIVE','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='资源-操作权限点表';
```

> `iam_permission` 是 `(resource_id, operation_id)` 的物化权限点，`iam_role_permission` / `iam_team_role_permission` 均以 `permission_id` 为授予粒度，不再各自持有资源与操作二元组。

#### `iam_resource_operation`（资源-操作启用关系表）

```sql
CREATE TABLE `iam_resource_operation` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `resource_id` BIGINT UNSIGNED NOT NULL,
    `operation_id` BIGINT UNSIGNED NOT NULL,
    `enabled` TINYINT(1) NOT NULL DEFAULT 1 COMMENT '该资源是否对外开放此操作',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_resource_operation` (`tenant_id`, `resource_id`, `operation_id`),
    KEY `idx_resource_operation_enabled` (`tenant_id`, `resource_id`, `enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='资源-操作启用关系表';
```

#### `iam_role_permission`（角色权限授予表）

```sql
CREATE TABLE `iam_role_permission` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `role_id` BIGINT UNSIGNED NOT NULL COMMENT 'Identity 侧角色ID，跨库无外键',
    `permission_id` BIGINT UNSIGNED NOT NULL,
    `effect` VARCHAR(16) NOT NULL COMMENT 'ALLOW, DENY',
    `priority` INT NOT NULL DEFAULT 0 COMMENT '同冲突时的优先级',
    `condition_policy_id` BIGINT UNSIGNED NULL COMMENT '绑定的 ABAC 策略ID',
    `status` VARCHAR(32) NOT NULL COMMENT 'ACTIVE, REVOKED, EXPIRED',
    `active_slot` TINYINT UNSIGNED NULL COMMENT '生效期为 1；撤销后置 NULL 以复用唯一键',
    `start_time` DATETIME(3) NOT NULL,
    `expire_time` DATETIME(3) NULL COMMENT 'NULL 表示长期有效',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_role_permission_active` (`tenant_id`, `role_id`, `permission_id`, `active_slot`),
    KEY `idx_role_permission_role` (`tenant_id`, `role_id`, `status`, `expire_time`),
    KEY `idx_role_permission_permission` (`tenant_id`, `permission_id`, `status`),
    CONSTRAINT `ck_role_permission_effect` CHECK (`effect` IN ('ALLOW','DENY')),
    CONSTRAINT `ck_role_permission_status` CHECK (`status` IN ('ACTIVE','REVOKED','EXPIRED')),
    CONSTRAINT `ck_role_permission_slot` CHECK (`active_slot` IS NULL OR `active_slot` = 1),
    CONSTRAINT `ck_role_permission_time` CHECK (`expire_time` IS NULL OR `expire_time` > `start_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色权限授予表';
```

#### `iam_team_role_permission`（团队角色权限授予表）

```sql
CREATE TABLE `iam_team_role_permission` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `team_id` BIGINT UNSIGNED NOT NULL COMMENT 'Organization 侧团队ID，跨库无外键',
    `team_role_id` BIGINT UNSIGNED NOT NULL,
    `permission_id` BIGINT UNSIGNED NOT NULL,
    `effect` VARCHAR(16) NOT NULL COMMENT 'ALLOW, DENY',
    `priority` INT NOT NULL DEFAULT 0,
    `condition_policy_id` BIGINT UNSIGNED NULL,
    `status` VARCHAR(32) NOT NULL COMMENT 'ACTIVE, REVOKED, EXPIRED',
    `active_slot` TINYINT UNSIGNED NULL COMMENT '生效期为 1；撤销后置 NULL',
    `start_time` DATETIME(3) NOT NULL,
    `expire_time` DATETIME(3) NULL,
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_team_role_permission_active` (`tenant_id`, `team_role_id`, `permission_id`, `active_slot`),
    KEY `idx_team_role_permission_lookup` (`tenant_id`, `team_id`, `team_role_id`, `status`, `expire_time`),
    CONSTRAINT `ck_team_role_permission_effect` CHECK (`effect` IN ('ALLOW','DENY')),
    CONSTRAINT `ck_team_role_permission_status` CHECK (`status` IN ('ACTIVE','REVOKED','EXPIRED')),
    CONSTRAINT `ck_team_role_permission_slot` CHECK (`active_slot` IS NULL OR `active_slot` = 1)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='团队角色权限授予表';
```

> 与 `iam_role_permission` 同构，区别在于授予主体为 `(team_id, team_role_id)` 而非 `role_id`；该表无 `expire_time > start_time` 型 CHECK，仅由 `active_slot` 与状态枚举约束生效窗口。

#### `iam_permission_version`（权限版本围栏表）

```sql
CREATE TABLE `iam_permission_version` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `scope_type` VARCHAR(16) NOT NULL COMMENT 'TENANT, SUBJECT',
    `subject_id` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT 'TENANT 维度固定为 0',
    `version_value` BIGINT UNSIGNED NOT NULL COMMENT '单调递增版本号',
    `updated_reason` VARCHAR(64) NOT NULL,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_permission_version_scope` (`tenant_id`, `scope_type`, `subject_id`),
    CONSTRAINT `ck_permission_version_scope` CHECK (
        (`scope_type` = 'TENANT' AND `subject_id` = 0) OR
        (`scope_type` = 'SUBJECT' AND `subject_id` > 0)
    )
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='权限版本围栏表';
```

##### 行级数据范围

#### `iam_resource_data_schema`（资源数据模式登记表）

```sql
CREATE TABLE `iam_resource_data_schema` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `resource_id` BIGINT UNSIGNED NOT NULL,
    `service_id` BIGINT UNSIGNED NOT NULL,
    `datasource_key` VARCHAR(64) NOT NULL COMMENT '目标库标识',
    `schema_name` VARCHAR(64) NOT NULL,
    `table_name` VARCHAR(64) NOT NULL,
    `primary_key_column` VARCHAR(64) NOT NULL,
    `owner_user_column` VARCHAR(64) NULL COMMENT 'SELF 范围的归属人列，缺失则无法编译',
    `owner_team_column` VARCHAR(64) NULL COMMENT 'TEAM 范围的归属团队列',
    `tenant_column` VARCHAR(64) NOT NULL,
    `status` VARCHAR(32) NOT NULL COMMENT 'ACTIVE, DISABLED',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_resource_data_schema` (`tenant_id`, `resource_id`),
    CONSTRAINT `ck_data_schema_status` CHECK (`status` IN ('ACTIVE','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='资源数据模式登记表';
```

#### `iam_data_scope`（数据范围定义表）

```sql
CREATE TABLE `iam_data_scope` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `scope_code` VARCHAR(64) NOT NULL,
    `scope_name` VARCHAR(128) NOT NULL,
    `scope_type` VARCHAR(32) NOT NULL COMMENT 'ALL, SELF, TEAM, TEAM_AND_CHILDREN, SPECIFIED_TEAM, SHARED, CUSTOM_POLICY',
    `custom_policy_id` BIGINT UNSIGNED NULL COMMENT 'CUSTOM_POLICY 类型引用的策略ID',
    `status` VARCHAR(32) NOT NULL COMMENT 'ACTIVE, DISABLED',
    `delete_marker` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_data_scope_code` (`tenant_id`, `scope_code`, `delete_marker`),
    CONSTRAINT `ck_data_scope_type` CHECK (`scope_type` IN ('ALL','SELF','TEAM','TEAM_AND_CHILDREN','SPECIFIED_TEAM','SHARED','CUSTOM_POLICY')),
    CONSTRAINT `ck_data_scope_status` CHECK (`status` IN ('ACTIVE','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='行级数据范围定义表';
```

> 数据范围为租户级可复用主数据，`iam_data_scope` 本身不含 AST 或 SQL 文本；具体谓词在决策期编译并落 `iam_data_predicate_artifact`。

#### `iam_role_data_scope`（角色权限-数据范围绑定表）

```sql
CREATE TABLE `iam_role_data_scope` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `role_permission_id` BIGINT UNSIGNED NOT NULL,
    `data_scope_id` BIGINT UNSIGNED NOT NULL,
    `merge_mode` VARCHAR(16) NOT NULL COMMENT 'UNION, INTERSECT',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_role_data_scope` (`tenant_id`, `role_permission_id`, `data_scope_id`),
    CONSTRAINT `ck_role_scope_merge` CHECK (`merge_mode` IN ('UNION','INTERSECT'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色权限-数据范围绑定表';
```

#### `iam_role_data_scope_team`（角色数据范围显式团队表）

```sql
CREATE TABLE `iam_role_data_scope_team` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `role_data_scope_id` BIGINT UNSIGNED NOT NULL,
    `team_id` BIGINT UNSIGNED NOT NULL,
    `include_children` TINYINT(1) NOT NULL DEFAULT 0 COMMENT '是否连带子团队',
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_role_scope_team` (`tenant_id`, `role_data_scope_id`, `team_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色数据范围显式团队表';
```

#### `iam_team_role_data_scope`（团队角色权限-数据范围绑定表）

```sql
CREATE TABLE `iam_team_role_data_scope` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `team_role_permission_id` BIGINT UNSIGNED NOT NULL,
    `data_scope_id` BIGINT UNSIGNED NOT NULL,
    `merge_mode` VARCHAR(16) NOT NULL COMMENT 'UNION, INTERSECT',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_team_role_data_scope` (`tenant_id`, `team_role_permission_id`, `data_scope_id`),
    CONSTRAINT `ck_team_role_scope_merge` CHECK (`merge_mode` IN ('UNION','INTERSECT'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='团队角色权限-数据范围绑定表';
```

#### `iam_team_role_data_scope_team`（团队角色数据范围显式团队表）

```sql
CREATE TABLE `iam_team_role_data_scope_team` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `team_role_data_scope_id` BIGINT UNSIGNED NOT NULL,
    `team_id` BIGINT UNSIGNED NOT NULL,
    `include_children` TINYINT(1) NOT NULL DEFAULT 0,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_team_role_scope_team` (`tenant_id`, `team_role_data_scope_id`, `team_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='团队角色数据范围显式团队表';
```

##### 字段策略与脱敏

#### `iam_resource_field`（资源字段元数据表）

```sql
CREATE TABLE `iam_resource_field` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `resource_id` BIGINT UNSIGNED NOT NULL,
    `field_code` VARCHAR(64) NOT NULL,
    `property_path` VARCHAR(512) NOT NULL COMMENT 'JSON 属性路径',
    `column_name` VARCHAR(64) NULL COMMENT '物理列名，非表字段时为 NULL',
    `data_type` VARCHAR(32) NOT NULL,
    `sensitive_level` VARCHAR(32) NOT NULL,
    `system_managed` TINYINT(1) NOT NULL COMMENT '是否系统自动发现',
    `discovery_status` VARCHAR(32) NOT NULL,
    `default_mask_strategy_id` BIGINT UNSIGNED NULL,
    `status` VARCHAR(32) NOT NULL COMMENT 'ACTIVE, DISABLED',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_resource_field` (`tenant_id`, `resource_id`, `field_code`),
    UNIQUE KEY `uk_resource_property_path` (`tenant_id`, `resource_id`, `property_path`),
    CONSTRAINT `ck_field_status` CHECK (`status` IN ('ACTIVE','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='资源字段元数据表';
```

#### `iam_mask_strategy`（脱敏策略表）

```sql
CREATE TABLE `iam_mask_strategy` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `strategy_code` VARCHAR(64) NOT NULL,
    `strategy_type` VARCHAR(32) NOT NULL COMMENT 'PHONE, EMAIL, ID_CARD, BANK_CARD, NAME, ADDRESS, GENERIC_PARTIAL',
    `config_json` JSON NOT NULL,
    `status` VARCHAR(32) NOT NULL COMMENT 'ACTIVE, DISABLED',
    `delete_marker` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_mask_strategy_code` (`tenant_id`, `strategy_code`, `delete_marker`),
    CONSTRAINT `ck_mask_strategy_type` CHECK (`strategy_type` IN ('PHONE','EMAIL','ID_CARD','BANK_CARD','NAME','ADDRESS','GENERIC_PARTIAL')),
    CONSTRAINT `ck_mask_strategy_status` CHECK (`status` IN ('ACTIVE','DISABLED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='字段脱敏策略表';
```

#### `iam_field_policy`（字段读写隐藏策略表）

```sql
CREATE TABLE `iam_field_policy` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `resource_id` BIGINT UNSIGNED NOT NULL,
    `operation_id` BIGINT UNSIGNED NOT NULL,
    `field_id` BIGINT UNSIGNED NOT NULL,
    `readable` TINYINT(1) NOT NULL,
    `writable` TINYINT(1) NOT NULL,
    `hidden` TINYINT(1) NOT NULL,
    `mask_strategy_id` BIGINT UNSIGNED NULL,
    `priority` INT NOT NULL DEFAULT 0,
    `status` VARCHAR(32) NOT NULL COMMENT 'ACTIVE, DISABLED',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    KEY `idx_field_policy_lookup` (`tenant_id`, `resource_id`, `operation_id`, `field_id`, `status`),
    CONSTRAINT `ck_field_policy_status` CHECK (`status` IN ('ACTIVE','DISABLED')),
    CONSTRAINT `ck_field_policy_hidden` CHECK (`hidden` = 0 OR (`readable` = 0 AND `writable` = 0))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='字段读写隐藏策略表';
```

> `ck_field_policy_hidden` 是 Fail-Closed 的物理兜底：字段一旦不可见，必须同时不可读、不可写。

#### `iam_role_field_policy`（角色权限-字段策略绑定表）

```sql
CREATE TABLE `iam_role_field_policy` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `role_permission_id` BIGINT UNSIGNED NOT NULL,
    `field_policy_id` BIGINT UNSIGNED NOT NULL,
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_role_field_policy` (`tenant_id`, `role_permission_id`, `field_policy_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='角色权限-字段策略绑定表';
```

#### `iam_team_role_field_policy`（团队角色权限-字段策略绑定表）

```sql
CREATE TABLE `iam_team_role_field_policy` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `team_role_permission_id` BIGINT UNSIGNED NOT NULL,
    `field_policy_id` BIGINT UNSIGNED NOT NULL,
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_team_role_field_policy` (`tenant_id`, `team_role_permission_id`, `field_policy_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='团队角色权限-字段策略绑定表';
```

##### ABAC 策略

#### `iam_abac_policy`（ABAC 条件策略表）

```sql
CREATE TABLE `iam_abac_policy` (
    `id` BIGINT PRIMARY KEY,
    `tenant_id` BIGINT NOT NULL,
    `policy_code` VARCHAR(64) NOT NULL,
    `policy_name` VARCHAR(128) NOT NULL,
    `resource_type` VARCHAR(64) NOT NULL COMMENT '资源类型（非 resource_id）',
    `operation` VARCHAR(64) NOT NULL COMMENT '操作码（非 operation_id）',
    `effect` VARCHAR(16) NOT NULL COMMENT 'ALLOW, DENY',
    `priority` INT NOT NULL DEFAULT 100,
    `condition_expr` VARCHAR(2000) NOT NULL COMMENT '受限 Condition DSL 表达式',
    `description` VARCHAR(512) NULL,
    `status` VARCHAR(32) NOT NULL DEFAULT 'ACTIVE' COMMENT 'ACTIVE, DISABLED',
    `version` BIGINT NOT NULL DEFAULT 1,
    `created_at` TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    `updated_at` TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT `ck_iam_abac_effect` CHECK (`effect` IN ('ALLOW','DENY')),
    CONSTRAINT `ck_iam_abac_status` CHECK (`status` IN ('ACTIVE','DISABLED')),
    CONSTRAINT `uk_iam_abac_policy_code` UNIQUE (`tenant_id`, `policy_code`)
);

CREATE INDEX `idx_iam_abac_tenant_res_op`
    ON `iam_abac_policy` (`tenant_id`, `resource_type`, `operation`, `status`, `priority`);
```

> 该表由 `V10__abac_policy_and_share_scope_v2.sql` 引入，是本节唯一不满足 §10.1 基线（`BIGINT UNSIGNED` 主键、`DATETIME(3)` 时间、`utf8mb4_0900_ai_ci` 显式声明）的表：`id` 与 `version` 为有符号 `BIGINT`、时间列为 `TIMESTAMP(6)`、未显式指定 ENGINE 与 COLLATE。语义上仍以 `(tenant_id, resource_type, operation, status, priority)` 作为策略匹配入口。

##### 共享 ACL 投影

#### `iam_share_acl_projection`（共享访问控制本地物化投影表）

```sql
CREATE TABLE `iam_share_acl_projection` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `share_id` BIGINT UNSIGNED NOT NULL COMMENT '来源共享单ID（Sharing 归属）',
    `resource_id` BIGINT UNSIGNED NOT NULL,
    `resource_instance_key` VARCHAR(128) NOT NULL COMMENT '资源实例键',
    `target_type` VARCHAR(16) NOT NULL COMMENT 'USER, TEAM, ROLE, TEAM_ROLE（V9 扩容）',
    `target_id` BIGINT UNSIGNED NOT NULL COMMENT '被共享主体ID',
    `operation_id` BIGINT UNSIGNED NOT NULL,
    `start_time` DATETIME(3) NOT NULL,
    `expire_time` DATETIME(3) NOT NULL,
    `status` VARCHAR(16) NOT NULL COMMENT 'ACTIVE, REVOKED',
    `projection_epoch` BIGINT UNSIGNED NOT NULL COMMENT '投递纪元，用于滞后判定',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    `scope_type` VARCHAR(32) NOT NULL DEFAULT 'INSTANCE' COMMENT 'INSTANCE, FOLDER_INHERITED, COLLECTION（V10 追加）',
    `folder_path` VARCHAR(512) NULL COMMENT '文件夹继承路径（V10 追加）',
    `collection_resource_ids_json` VARCHAR(2000) NULL COMMENT '资源集合成员ID列表（JSON 数组，V10 追加）',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_share_acl_projection` (`tenant_id`, `share_id`, `operation_id`, `target_type`, `target_id`),
    KEY `idx_share_acl_decision` (`tenant_id`, `resource_id`, `resource_instance_key`, `target_type`, `target_id`, `status`),
    CONSTRAINT `ck_share_acl_target` CHECK (`target_type` IN ('USER','TEAM','ROLE','TEAM_ROLE')),
    CONSTRAINT `ck_share_acl_status` CHECK (`status` IN ('ACTIVE','REVOKED')),
    CONSTRAINT `ck_iam_share_proj_scope` CHECK (`scope_type` IN ('INSTANCE','FOLDER_INHERITED','COLLECTION'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='共享访问控制本地物化投影表';
```

> `ck_share_acl_target` 由 `V9__share_acl_projection_target_types.sql` 先 DROP 再重建，主体类型由 `USER`/`TEAM` 扩展为 `USER`/`TEAM`/`ROLE`/`TEAM_ROLE`（SPEC 47 D-19）。

#### `iam_share_field_grant_projection`（共享字段级授权投影表）

```sql
CREATE TABLE `iam_share_field_grant_projection` (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `share_id` BIGINT UNSIGNED NOT NULL,
    `operation_id` BIGINT UNSIGNED NOT NULL,
    `field_id` BIGINT UNSIGNED NOT NULL,
    `readable` TINYINT NOT NULL,
    `writable` TINYINT NOT NULL,
    `hidden` TINYINT NOT NULL,
    `mask_strategy_id` BIGINT UNSIGNED NULL,
    `projection_epoch` BIGINT UNSIGNED NOT NULL,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_share_field_grant` (`tenant_id`, `share_id`, `operation_id`, `field_id`),
    KEY `idx_share_field_grant` (`tenant_id`, `share_id`, `operation_id`),
    CONSTRAINT `ck_field_grant_hidden` CHECK (
        (`hidden` = 1 AND `readable` = 0 AND `writable` = 0) OR `hidden` = 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='共享字段级授权投影表';
```

> 布尔列沿用实现中的 `TINYINT`（非 `TINYINT(1)`），与 `iam_field_policy` 略有差异。

#### `iam_share_security_epoch`（共享投影纪元围栏表）

```sql
CREATE TABLE `iam_share_security_epoch` (
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `resource_id` BIGINT UNSIGNED NOT NULL,
    `expected_epoch` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT 'Sharing 侧已发布纪元',
    `applied_epoch` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '本地已应用纪元',
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`tenant_id`, `resource_id`),
    CONSTRAINT `ck_share_epoch_order` CHECK (`applied_epoch` <= `expected_epoch`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='共享投影纪元围栏表';
```

> 决策期若 `expected_epoch > applied_epoch`，按 Fail-Closed 直接 `DENY`（SPEC 8.3）；该表无独立 `id` 列，主键为 `(tenant_id, resource_id)`。

##### 决策产物（Typed Artifact）

#### `iam_data_predicate_artifact`（数据谓词引用产物表）

```sql
CREATE TABLE `iam_data_predicate_artifact` (
    `ref` VARCHAR(256) NOT NULL COMMENT '类型化引用句柄',
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `subject_id` BIGINT UNSIGNED NOT NULL,
    `resource_id` BIGINT UNSIGNED NOT NULL,
    `operation_id` BIGINT UNSIGNED NOT NULL,
    `permission_version` BIGINT UNSIGNED NOT NULL,
    `decision_id` BIGINT UNSIGNED NOT NULL,
    `payload_json` JSON NOT NULL COMMENT '编译后的数据谓词载荷',
    `expires_at` DATETIME(3) NOT NULL,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`ref`),
    KEY `idx_artifact_lookup` (`tenant_id`, `subject_id`, `resource_id`, `operation_id`),
    KEY `idx_artifact_expires` (`expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='数据谓词引用产物表';
```

#### `iam_field_read_plan_artifact`（字段读取计划产物表）

```sql
CREATE TABLE `iam_field_read_plan_artifact` (
    `ref` VARCHAR(256) NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `subject_id` BIGINT UNSIGNED NOT NULL,
    `resource_id` BIGINT UNSIGNED NOT NULL,
    `operation_id` BIGINT UNSIGNED NOT NULL,
    `permission_version` BIGINT UNSIGNED NOT NULL,
    `decision_id` BIGINT UNSIGNED NOT NULL,
    `payload_json` JSON NOT NULL COMMENT '字段读取计划载荷',
    `expires_at` DATETIME(3) NOT NULL,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`ref`),
    KEY `idx_read_plan_lookup` (`tenant_id`, `subject_id`, `resource_id`, `operation_id`),
    KEY `idx_read_plan_expires` (`expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='字段读取计划产物表';
```

#### `iam_field_write_plan_artifact`（字段写入计划产物表）

```sql
CREATE TABLE `iam_field_write_plan_artifact` (
    `ref` VARCHAR(256) NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `subject_id` BIGINT UNSIGNED NOT NULL,
    `resource_id` BIGINT UNSIGNED NOT NULL,
    `operation_id` BIGINT UNSIGNED NOT NULL,
    `permission_version` BIGINT UNSIGNED NOT NULL,
    `decision_id` BIGINT UNSIGNED NOT NULL,
    `payload_json` JSON NOT NULL COMMENT '字段写入计划载荷',
    `expires_at` DATETIME(3) NOT NULL,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`ref`),
    KEY `idx_write_plan_lookup` (`tenant_id`, `subject_id`, `resource_id`, `operation_id`),
    KEY `idx_write_plan_expires` (`expires_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='字段写入计划产物表';
```

> 三张 artifact 表结构一致，仅 `ref` 命名空间与索引名不同；`payload_json` 承载 SPEC 38 §8 的类型化载荷，`expires_at` 到期后由清理作业回收。

##### 平台通用表

#### `sys_outbox_event`（事务性 Outbox 表）

> 与 §10.2 同名表同构（`V1__authorization_rbac_baseline.sql` 建表），此处不再重复整段 DDL。本库差异化部分：`V11__outbox_claim_and_retention_indexes.sql` 补齐 `idx_outbox_claim (event_status, claim_until, id)` 与 `idx_outbox_status_published (event_status, published_at)` 两条索引；建表语句最初仅含 `ck_outbox_status`，后经 `V12__outbox_consistency_constraints.sql` 补齐 `ck_outbox_claim_pair`、`ck_outbox_published_at`、`ck_outbox_retry_count` 三条 CHECK（DEF-136），现与 §10.2 约束集合完全一致；三库一致性由 `OutboxSchemaParityTest` 守护。

#### `iam_idempotency_record`（幂等重放记录表）

> 由 `V8__idempotency_record.sql` 建表，列、主键 `(tenant_id, idempotency_key)`、索引 `idx_idempotency_expires` 与 §10.2 同名表完全一致（`status` 取值 `IN_FLIGHT`/`COMMITTED` 由应用层约束、无 CHECK），此处不再重复整段 DDL。

***

### 10.6 iam\_sharing 数据库核心表 DDL 与索引

> 物理结构以 `iam-sharing-service/src/main/resources/db/migration/V1`\~`V6` 为唯一权威；本节为与实现一致的合并视图（含后续迁移追加的列、索引与约束）。

#### `iam_resource_share`（资源跨主体共享控制表）

```sql
CREATE TABLE `iam_resource_share` (
    `id` BIGINT UNSIGNED NOT NULL COMMENT '共享ID',
    `tenant_id` BIGINT UNSIGNED NOT NULL COMMENT '租户ID',
    `resource_id` BIGINT UNSIGNED NOT NULL COMMENT '资源ID',
    `resource_instance_key` VARCHAR(128) NOT NULL COMMENT '资源实例键，参与共享唯一性判定',
    `target_type` VARCHAR(16) NOT NULL COMMENT 'USER, TEAM, ROLE, TEAM_ROLE',
    `target_id` BIGINT UNSIGNED NOT NULL COMMENT '被共享主体ID',
    `creator_user_id` BIGINT UNSIGNED NOT NULL COMMENT '共享发起人用户ID',
    `parent_share_id` BIGINT UNSIGNED NULL COMMENT '父共享ID，根共享为 NULL',
    `root_share_id` BIGINT UNSIGNED NOT NULL COMMENT '根共享ID，用于整链撤销',
    `share_depth` SMALLINT UNSIGNED NOT NULL COMMENT '再共享深度',
    `status` VARCHAR(32) NOT NULL COMMENT 'WAITING, ACTIVE, REVOKED, EXPIRED',
    `start_time` DATETIME(3) NOT NULL COMMENT '生效时间',
    `expire_time` DATETIME(3) NOT NULL COMMENT '失效时间',
    `can_reshare` TINYINT(1) NOT NULL COMMENT '是否允许再共享',
    `active_slot` TINYINT UNSIGNED NULL COMMENT '1 表示生效；撤销后置 NULL',
    `revoke_reason` VARCHAR(500) NULL COMMENT '撤销原因',
    `revoked_by` BIGINT UNSIGNED NULL COMMENT '撤销操作人用户ID',
    `revoked_at` DATETIME(3) NULL COMMENT '撤销时间',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    `scope_type` VARCHAR(32) NOT NULL DEFAULT 'INSTANCE' COMMENT 'INSTANCE, FOLDER_INHERITED, COLLECTION（V5 追加）',
    `folder_path` VARCHAR(512) NULL COMMENT '文件夹继承路径（V5 追加）',
    `collection_resource_ids_json` VARCHAR(2000) NULL COMMENT '资源集合成员ID列表（JSON 数组，V5 追加）',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_share_active` (`tenant_id`, `resource_id`, `resource_instance_key`, `target_type`, `target_id`, `active_slot`),
    KEY `idx_share_target` (`tenant_id`, `target_type`, `target_id`, `status`, `expire_time`),
    KEY `idx_share_parent` (`tenant_id`, `parent_share_id`, `status`),
    KEY `idx_share_expiry` (`status`, `expire_time`, `id`),
    CONSTRAINT `ck_share_target` CHECK (`target_type` IN ('USER','TEAM','ROLE','TEAM_ROLE')),
    CONSTRAINT `ck_share_status` CHECK (`status` IN ('WAITING','ACTIVE','REVOKED','EXPIRED')),
    CONSTRAINT `ck_share_slot` CHECK (`active_slot` IS NULL OR `active_slot` = 1),
    CONSTRAINT `ck_share_time` CHECK (`expire_time` > `start_time`),
    CONSTRAINT `ck_share_depth` CHECK (`share_depth` <= 8),
    CONSTRAINT `ck_iam_share_scope_type` CHECK (`scope_type` IN ('INSTANCE','FOLDER_INHERITED','COLLECTION'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='资源共享访问控制主表';
```

> 共享采用"共享头 + 明细"模型：`iam_resource_share` 只承载主体、时效与生命周期，操作/字段级授权分别落在 `iam_resource_share_operation`、`iam_resource_share_field`，故本表不含 `operation_id` 与 `grantor_user_id`（发起人为 `creator_user_id`，再共享开关为 `can_reshare`），投影纪元亦拆至 `iam_share_projection_epoch`。`(…, active_slot)` 唯一键配合 `active_slot` 为 `1`/`NULL` 实现"同资源同实例同主体仅一条生效共享 + 多条历史撤销记录"；`share_depth <= 8`、`expire_time > start_time` 由 CHECK 兜底。`ck_share_target` 由 `V4__share_target_types_v1_2.sql`（SPEC 47 D-19 / V1.2）重建为 `USER`/`TEAM`/`ROLE`/`TEAM_ROLE` 四类，`scope_type`、`folder_path`、`collection_resource_ids_json` 与 `ck_iam_share_scope_type` 由 `V5__share_folder_and_collection_scope_v2.sql`（V2.0 文件夹继承与资源集合）追加（`V1__sharing_security_baseline.sql`）。

#### `iam_resource_share_operation`（共享操作级授权表）

```sql
CREATE TABLE `iam_resource_share_operation` (
    `id` BIGINT UNSIGNED NOT NULL COMMENT '共享操作授权ID',
    `tenant_id` BIGINT UNSIGNED NOT NULL COMMENT '租户ID',
    `share_id` BIGINT UNSIGNED NOT NULL COMMENT '共享ID',
    `operation_id` BIGINT UNSIGNED NOT NULL COMMENT '资源操作ID',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_share_operation` (`tenant_id`, `share_id`, `operation_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='共享操作级授权表';
```

> 一条共享可授权多个操作，`uk_share_operation` 保证同一共享下同一操作不重复授予（`V1__sharing_security_baseline.sql`）。

#### `iam_resource_share_field`（共享字段级脱敏授权表）

```sql
CREATE TABLE `iam_resource_share_field` (
    `id` BIGINT UNSIGNED NOT NULL COMMENT '共享字段授权ID',
    `tenant_id` BIGINT UNSIGNED NOT NULL COMMENT '租户ID',
    `share_id` BIGINT UNSIGNED NOT NULL COMMENT '共享ID',
    `operation_id` BIGINT UNSIGNED NOT NULL COMMENT '资源操作ID',
    `field_id` BIGINT UNSIGNED NOT NULL COMMENT '字段ID',
    `readable` TINYINT(1) NOT NULL COMMENT '是否可读',
    `writable` TINYINT(1) NOT NULL COMMENT '是否可写',
    `hidden` TINYINT(1) NOT NULL COMMENT '是否隐藏',
    `mask_strategy_id` BIGINT UNSIGNED NULL COMMENT '脱敏策略ID',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_share_field` (`tenant_id`, `share_id`, `operation_id`, `field_id`),
    CONSTRAINT `ck_share_field_hidden` CHECK (`hidden` = 0 OR (`readable` = 0 AND `writable` = 0))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='共享字段级脱敏授权表';
```

> 字段授权按"共享 + 操作 + 字段"三元组唯一；`ck_share_field_hidden` 强制隐藏字段不得同时可读或可写，策略缺失时应用层仍回退为全掩码 `***`（`V1__sharing_security_baseline.sql`）。

#### `iam_resource_share_basis`（共享授权依据表）

```sql
CREATE TABLE `iam_resource_share_basis` (
    `id` BIGINT UNSIGNED NOT NULL COMMENT '授权依据ID',
    `tenant_id` BIGINT UNSIGNED NOT NULL COMMENT '租户ID',
    `share_id` BIGINT UNSIGNED NOT NULL COMMENT '共享ID',
    `basis_source_type` VARCHAR(32) NOT NULL COMMENT '依据来源类型',
    `basis_source_id` BIGINT UNSIGNED NOT NULL COMMENT '依据来源实体ID',
    `basis_permission_version` BIGINT UNSIGNED NOT NULL COMMENT '依据权限版本（用于失效重校验）',
    `parent_share_id` BIGINT UNSIGNED NULL COMMENT '再共享时的父共享ID',
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    KEY `idx_share_basis` (`tenant_id`, `share_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='共享授权依据表';
```

> 记录"该共享由哪条权限/角色授予或哪条父共享派生"，`basis_permission_version` 用于上游权限版本变更后的重校验，避免共享成为越权残留（`V1__sharing_security_baseline.sql`）。

#### `iam_resource_share_history`（共享变更审计表）

```sql
CREATE TABLE `iam_resource_share_history` (
    `id` BIGINT UNSIGNED NOT NULL COMMENT '审计记录ID',
    `tenant_id` BIGINT UNSIGNED NOT NULL COMMENT '租户ID',
    `share_id` BIGINT UNSIGNED NOT NULL COMMENT '共享ID',
    `action_type` VARCHAR(32) NOT NULL COMMENT 'CREATE, UPDATE, REVOKE, EXPIRE 等',
    `operator_type` VARCHAR(16) NOT NULL COMMENT '操作者类型（USER, SYSTEM 等）',
    `operator_id` VARCHAR(128) NOT NULL COMMENT '操作者标识（字符串化）',
    `before_json` JSON NULL COMMENT '变更前快照',
    `after_json` JSON NULL COMMENT '变更后快照',
    `trace_id` VARCHAR(128) NOT NULL COMMENT '链路追踪ID',
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    KEY `idx_share_history` (`tenant_id`, `share_id`, `id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='共享变更审计表';
```

> 追加写模型，`idx_share_history` 服务按共享倒序翻页审计溯源；操作者以字符串存储以兼容 `SYSTEM` 等非数值主体（`V1__sharing_security_baseline.sql`）。

#### `iam_resource_sharing_policy`（资源共享策略表）

```sql
CREATE TABLE `iam_resource_sharing_policy` (
    `id` BIGINT UNSIGNED NOT NULL COMMENT '策略ID',
    `tenant_id` BIGINT UNSIGNED NOT NULL COMMENT '租户ID',
    `resource_id` BIGINT UNSIGNED NOT NULL COMMENT '资源ID',
    `enabled` TINYINT(1) NOT NULL COMMENT '是否允许共享',
    `allowed_target_types` JSON NOT NULL COMMENT '允许的共享主体类型集合（JSON 数组）',
    `max_share_duration_seconds` BIGINT UNSIGNED NOT NULL COMMENT '共享最长时效（秒）',
    `max_reshare_depth` SMALLINT UNSIGNED NOT NULL COMMENT '最大再共享深度',
    `default_can_reshare` TINYINT(1) NOT NULL COMMENT '默认是否允许再共享',
    `owner_transfer_policy` VARCHAR(32) NOT NULL COMMENT 'REVOKE_ALL, REVALIDATE, KEEP_IF_NEW_OWNER_ALLOWS',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_sharing_policy` (`tenant_id`, `resource_id`),
    CONSTRAINT `ck_sharing_depth` CHECK (`max_reshare_depth` <= 8),
    CONSTRAINT `ck_owner_transfer_policy` CHECK (`owner_transfer_policy` IN ('REVOKE_ALL','REVALIDATE','KEEP_IF_NEW_OWNER_ALLOWS'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='资源共享策略表';
```

> 每资源一条策略（`uk_sharing_policy`），约束"允许的主体类型、最长时效、最大再共享深度、负责人变更处置"；策略缺失或畸形时应用层 Fail-Closed，按禁止共享处理；`max_reshare_depth <= 8` 与共享头的 `ck_share_depth` 同界（`V1__sharing_security_baseline.sql`）。

#### `iam_share_projection_epoch`（共享投影纪元表）

```sql
CREATE TABLE `iam_share_projection_epoch` (
    `id` BIGINT UNSIGNED NOT NULL COMMENT '纪元记录ID',
    `tenant_id` BIGINT UNSIGNED NOT NULL COMMENT '租户ID',
    `resource_id` BIGINT UNSIGNED NOT NULL COMMENT '资源ID',
    `epoch` BIGINT UNSIGNED NOT NULL COMMENT '当前资源共享投影纪元',
    `version` BIGINT UNSIGNED NOT NULL DEFAULT 0 COMMENT '乐观锁版本',
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_share_epoch` (`tenant_id`, `resource_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='共享投影纪元表';
```

> 每资源单调递增的共享 ACL 投影版本（`uk_share_epoch` 保证单条），供授权侧比对 `expected_epoch > applied_epoch` 时判定投影滞后并 Fail-Closed 返回 `DENY`（`V1__sharing_security_baseline.sql`）。

> `iam_sharing` 库内另有 `sys_outbox_event`（由 `V2__sharing_outbox.sql` 建表、`V6__outbox_retention_index.sql` 追加 `idx_outbox_status_published`）与 `iam_idempotency_record`（由 `V3__idempotency_record.sql` 建表），两者列、主键、索引与约束均与 §10.2 同名表完全一致，此处不再重复整段 DDL。

***

### 10.7 iam\_file 数据库核心表 DDL 与索引

#### iam\_file\_object` 与 iam_file`（物理对象与逻辑文件表）

```sql
CREATE TABLE iam_file_object` (
    `id` BIGINT NOT NULL,
    `tenant_id` BIGINT NOT NULL,
    `file_sha256` VARCHAR(64) NOT NULL,
    `file_size` BIGINT NOT NULL,
    `storage_bucket` VARCHAR(64) NOT NULL,
    `storage_object_key` VARCHAR(256) NOT NULL,
    `storage_tier` VARCHAR(32) NOT NULL DEFAULT 'STANDARD',
    `ref_count` INT NOT NULL DEFAULT 1,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_tenant_sha256` (`tenant_id`, `file_sha256`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='文件物理对象存储表';

CREATE TABLE iam_file` (
    `id` BIGINT NOT NULL,
    `tenant_id` BIGINT NOT NULL,
    `physical_object_id` BIGINT NOT NULL,
    `file_name` VARCHAR(256) NOT NULL,
    `file_size` BIGINT NOT NULL,
    `mime_type` VARCHAR(128) NOT NULL,
    `scan_status` VARCHAR(32) NOT NULL DEFAULT 'SCAN_PENDING',
    `status` VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    `creator_id` BIGINT NOT NULL,
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `updated_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3) ON UPDATE CURRENT_TIMESTAMP(3),
    PRIMARY KEY (`id`),
    KEY `idx_tenant_creator` (`tenant_id`, `creator_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='文件逻辑名册表';
```

***

### 10.8 iam\_audit 与 iam\_job 数据库核心表 DDL 与索引

#### `iam_audit_log`（操作审计日志表）

> 物理表结构以下列 Flyway 迁移为唯一权威（`V1` 基线 + `V2` 幂等源事件 + `V3` 查询索引 + `V4` TraceId + `V5` trace 检索索引）。下文为与实现一致的合并视图。

```sql
CREATE TABLE iam_audit_log (
    `id` BIGINT UNSIGNED NOT NULL,
    `tenant_id` BIGINT UNSIGNED NOT NULL,
    `actor_id` BIGINT UNSIGNED NOT NULL,
    `action` VARCHAR(128) NOT NULL,
    `resource_type` VARCHAR(128) NOT NULL,
    `resource_id` BIGINT UNSIGNED NOT NULL,
    `detail` JSON NULL,
    `trace_id` VARCHAR(64) NULL COMMENT '入站链路 TraceId（V4）；MQ 归集无上下文时为 NULL',
    `created_at` DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    `source_service` VARCHAR(64) NULL COMMENT 'MQ 归集来源服务（V2）',
    `source_event_id` BIGINT UNSIGNED NULL COMMENT 'MQ 归集源事件号（V2）',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_audit_source_event` (`source_service`, `source_event_id`),
    KEY `idx_audit_tenant_time` (`tenant_id`, `created_at`, `id`),
    KEY `idx_audit_actor` (`tenant_id`, `actor_id`, `created_at`, `id`),
    KEY `idx_audit_action` (`tenant_id`, `action`, `created_at`, `id`),
    KEY `idx_audit_created_tenant` (`created_at`, `tenant_id`),
    KEY `idx_audit_tenant_resource` (`tenant_id`, `resource_type`),
    KEY `idx_audit_tenant_trace` (`tenant_id`, `trace_id`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='安全操作审计表';
```

> 来源 IP、User-Agent、决策结论与执行耗时目前**不在**审计表中落库（实现无对应列），相关合规诉求若需落地须另立迁移与采集链路，见 §14.1。

#### `iam_mq_dead_letter`（MQ 死信台账表）

> 物理表结构以 `iam-audit-service` 的 `V6__mq_dead_letter.sql` 为唯一权威；台账由 `iam-audit-service` 统一持有，消费方包括 `iam.audit.auth-login.dlq` 与 `iam.authz.share-acl.dlq`。

```sql
CREATE TABLE iam_mq_dead_letter (
    `id`                BIGINT UNSIGNED NOT NULL,
    `tenant_id`         BIGINT UNSIGNED NULL COMMENT '从 iam-tenant-id 头解析；缺失时为 NULL',
    `queue_name`        VARCHAR(128) NOT NULL COMMENT '死信队列名（<业务队列>.dlq）',
    `message_id`        VARCHAR(128) NOT NULL,
    `original_queue`    VARCHAR(128) NULL COMMENT 'x-death.queue',
    `original_exchange` VARCHAR(128) NULL COMMENT 'x-death.exchange，重投必须原路返回',
    `routing_key`       VARCHAR(255) NULL COMMENT 'x-death.routing-keys[0]',
    `event_type`        VARCHAR(128) NULL,
    `payload`           MEDIUMTEXT NOT NULL,
    `headers_json`      TEXT NULL COMMENT '剔除 x-death/x-first-death/x-exception 后的可重投消息头',
    `error_code`        VARCHAR(128) NULL COMMENT 'x-first-death-reason',
    `error_message`     VARCHAR(1024) NULL COMMENT 'x-exception-message',
    `message_status`    VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    `replay_count`      INT NOT NULL DEFAULT 0,
    `resolution_note`   VARCHAR(512) NULL,
    `first_seen_at`     DATETIME(3) NOT NULL,
    `last_seen_at`      DATETIME(3) NOT NULL,
    `resolved_at`       DATETIME(3) NULL,
    `resolved_by`       BIGINT UNSIGNED NULL,
    `version`           INT NOT NULL DEFAULT 0,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_mq_dead_letter_message` (`queue_name`, `message_id`),
    KEY `idx_mq_dead_letter_status_seen` (`message_status`, `first_seen_at`),
    KEY `idx_mq_dead_letter_tenant_seen` (`tenant_id`, `first_seen_at`),
    CONSTRAINT `ck_mq_dead_letter_status` CHECK (`message_status` IN ('PENDING', 'REPLAYED', 'DISCARDED')),
    CONSTRAINT `ck_mq_dead_letter_replay_count` CHECK (`replay_count` >= 0 AND `replay_count` <= 20)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci COMMENT='MQ 死信消息归档与人工处置台账';
```

- `(queue_name, message_id)` 唯一键保证同一 broker 消息重复死信只落一条；台账写入成功后才 ack 死信投递。
- 重投必须使用 `original_exchange` + `routing_key`：消费者（如 `AuthLoginAuditEventListener`）会校验 `receivedRoutingKey` 与 `iam-event-type` 一致，经默认交换机按队列名回放会改变可见路由键并再次死信。两者缺失时拒绝重投（`IAM_DEAD_LETTER_NOT_REPLAYABLE`），Fail-Closed。
- 仅 `PENDING` 可被处置，状态跃迁由 `version` 做 compare-and-set，避免双人并发重投；`resolved_at`/`resolved_by`/`resolution_note`/`replay_count` 构成人工介入留痕。

#### `iam_job_definition` 与 `iam_job_execution_log`（分布式作业与执行日志表）

> 物理表结构以 `iam-job-service` 的 `V1__job_execution_baseline.sql` 与 `V2__job_execution_log_created_index.sql` 为权威。

```sql
CREATE TABLE iam_job_definition (
    `id` BIGINT NOT NULL,
    `job_code` VARCHAR(64) NOT NULL,
    `job_name` VARCHAR(128) NOT NULL,
    `description` VARCHAR(255) NOT NULL,
    `cron_expression` VARCHAR(64) NOT NULL,
    `status` VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    `created_at` DATETIME(3) NOT NULL,
    `updated_at` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_iam_job_def_code` (`job_code`),
    CONSTRAINT `chk_iam_job_def_status` CHECK (`status` IN ('ACTIVE', 'PAUSED'))
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='分布式调度作业定义表';

CREATE TABLE iam_job_execution_log (
    `id` BIGINT NOT NULL,
    `job_code` VARCHAR(64) NOT NULL,
    `execution_id` VARCHAR(64) NOT NULL,
    `status` VARCHAR(32) NOT NULL,
    `start_time` DATETIME(3) NOT NULL,
    `end_time` DATETIME(3) NULL,
    `items_processed` INT NOT NULL DEFAULT 0,
    `items_converged` INT NOT NULL DEFAULT 0,
    `error_message` TEXT NULL,
    `created_at` DATETIME(3) NOT NULL,
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_iam_job_exec_id` (`execution_id`),
    CONSTRAINT `chk_iam_job_exec_status` CHECK (`status` IN ('RUNNING', 'SUCCESS', 'FAILED')),
    KEY `idx_iam_job_exec_code_created` (`job_code`, `created_at`),
    KEY `idx_iam_job_exec_created` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='调度作业执行记录表';
```

> [🔝 回到目录索引](#目录索引)

***

## 第十一部分 查询模型 仓储契约与 MyBatis-Plus XML 持久化架构 (Query Model and Repository)

### 11.1 CQRS Lite 读写分离架构与模型映射

为避免领域聚合根过度膨胀或查询性能劣化，系统采用 **CQRS Lite（轻量级命令查询职责分离）** 架构模式：

```mermaid
graph TD
    Client["Client / API Gateway"]

    subgraph CommandPath ["写路径 (Command Pipeline)"]
        Cmd["Command DTO"] --> UseCase["Application UseCase"]
        UseCase --> Agg["Domain Aggregate / Entity"]
        Agg --> RepoPort["Repository Port (接口)"]
        RepoPort --> RepoImpl["Jdbc*Repository (适配器)"]
        RepoImpl --> MapperW["MyBatis-Plus Mapper"]
    end

    subgraph QueryPath ["读路径 (Query Pipeline)"]
        Qry["Query DTO"] --> QUseCase["Query UseCase / Service"]
        QUseCase --> QueryMapper["Dedicated QueryMapper"]
        QueryMapper --> ViewDTO["Flat Query View DTO"]
    end

    Client --> Cmd
    Client --> Qry
    MapperW --> DB[("MySQL 8.4+")]
    QueryMapper --> DB
```

- **Domain Model (写模型)**：聚合根与实体严谨维护领域不变量，状态变更由领域方法触发（如 `user.disable()`）。
- **Query View Model (读模型)**：为前端列表、分页和统计专门设计扁平只读 DTO，避免跨表多次 N+1 查询。

***

### 11.2 仓储适配器模式 (Domain Port to Jdbc Repository)

应用层定义端口接口，基础设施层提供适配器实现：

- 端口位于 `cc.ivera.iam.<service>.application.port.out.*Repository`；
- 适配器位于 `cc.ivera.iam.<service>.infrastructure.persistence.repository.Jdbc*Repository`；
- 适配器内部注入对应的 MyBatis-Plus Mapper（如 `UserPersistenceMapper`），完成领域对象与持久化行对象（`*Row`）之间的双向转换。

***

### 11.3 100% MyBatis-Plus XML Mapper 规约与参数化防注入

根据架构红线铁律（SPEC 47 §5）：

1. **纯 XML 集中管理**：所有 SQL 一律维护在 `src/main/resources/mapper/**/*.xml`，杜绝任何内联注解 SQL；
2. **绝对防注入**：必须使用 `#{...}` 进行参数绑定，严禁使用 `${...}` 动态拼接字段；
3. **动态标签白名单**：允许使用 `<if>`, `<choose>`, `<when>`, `<otherwise>`, `<foreach>`, `<where>`, `<set>` 等标准 MyBatis XML 标签构建结构化动态 SQL。

#### 标准 XML Mapper 样例 (`UserPersistenceMapper.xml`)

```xml
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE mapper PUBLIC "-//mybatis.org//DTD Mapper 3.0//EN" 
    "http://mybatis.org/dtd/mybatis-3-mapper.dtd">
<mapper namespace="cc.ivera.iam.identity.infrastructure.persistence.mapper.UserPersistenceMapper">

    <select id="findById" resultType="cc.ivera.iam.identity.infrastructure.persistence.entity.UserRow">
        SELECT id, tenant_id, username, display_name, email, phone, department_id, position_id, status, version, created_at, updated_at
        FROM iam_user
        WHERE tenant_id = #{tenantId} AND id = #{userId}
    </select>

    <insert id="insertUser">
        INSERT INTO iam_user (id, tenant_id, username, display_name, email, phone, department_id, position_id, status, version)
        VALUES (#{id}, #{tenantId}, #{username}, #{displayName}, #{email}, #{phone}, #{departmentId}, #{positionId}, #{status}, 0)
    </insert>

    <update id="updateUser">
        UPDATE iam_user
        <set>
            <if test="displayName != null">display_name = #{displayName},</if>
            <if test="email != null">email = #{email},</if>
            <if test="phone != null">phone = #{phone},</if>
            <if test="departmentId != null">department_id = #{departmentId},</if>
            <if test="positionId != null">position_id = #{positionId},</if>
            version = version + 1
        </set>
        WHERE tenant_id = #{tenantId} AND id = #{id} AND version = #{version}
    </update>

</mapper>
```

***

### 11.4 租户多租户隔离拦截器与物理逻辑双层防串包

- **双层拦截防御**：
  1. **网关层校验**：检查 JWT Payload 中的 `tenant_id` 与请求头 `X-Iam-Tenant-Id` 是否匹配；
  2. **MyBatis 插件层拦截**：通过 `TenantLineHandler` 自动将当前请求上下文的 `tenant_id` 注入到所有业务查询与写入中，确保跨租户物理隔离。

***

### 11.5 深度分页防护与游标查询机制

为防止海量数据下 `OFFSET 1000000 LIMIT 20` 导致的数据库慢查询与内存耗尽：

- 严格限制最大每页条目数（`pageSize <= 100`）；
- 超过 10,000 条深度分页时，引导使用基于单调递增 ID 的游标分页（`WHERE id > #{lastSeenId} ORDER BY id ASC LIMIT #{pageSize}`）。

> [🔝 回到目录索引](#目录索引)

***

## 第十二部分 应用服务 领域聚合与分布式一致性 (Domain Aggregate and Consistency)

### 12.1 核心领域聚合根与值对象清单

| 微服务                 | 聚合根 (Aggregate Root) | 内部实体与值对象                            | 业务边界不变量               |
| :------------------ | :------------------- | :---------------------------------- | :-------------------- |
| `iam-auth`          | `AuthCredential`     | `PasswordHash`, `WebAuthn`          | 凭据唯一性；Argon2id 安全基线   |
| `iam-auth`          | `AuthSession`        | `SessionToken`, `FamilyId`          | 家族轮换单次消费；盗用即作废        |
| `iam-identity`      | `Tenant`             | `TenantCode`, `TenantStatus`        | 租户全局唯一编码；状态流转受限       |
| `iam-identity`      | `User`               | `Username`, `Email`, `DeptRef`      | 租户内用户名唯一；停用联动会话强退     |
| `iam-identity`      | `Menu`               | `MenuCode`, `MenuType`, `Route`     | 树形无环；发布/草稿状态机         |
| `iam-identity`      | `PermissionApproval` | `ApprovalDecision`, `Justification` | 动态 SoD 申请人审批人互斥；批准即赋权 |
| `iam-organization`  | `Organization`       | `OrgCode`, `ClosureDistance`        | 部门树防环；闭包表距离一致性        |
| `iam-organization`  | `Position`           | `PositionCode`                      | 独立岗位主数据；在用引用防删保护      |
| `iam-organization`  | `Team`               | `TeamMember`, `TeamRole`            | 矩阵式协作；成员移除权限即刻收敛      |
| `iam-authorization` | `Resource`           | `Operation`, `PermissionEffect`     | 四级元数据映射；权限即数据         |
| `iam-sharing`       | `ShareAcl`           | `ShareScope`, `Epoch`               | 权利下限原则；单调递增投影纪元       |
| `iam-file`          | `LogicalFile`        | `PhysicalObject`, `ScanResult`      | CAS 秒传与合并；病毒/DLP 拦截   |

***

### 12.2 入站命令 (Command) 与查询 (Query) 规范与入参校验

- 入站 Command 必须是不可变对象（Java Record 或带全参构造函数），并在进入应用层前完成 JSR-380 / Bean Validation 格式校验。
- 业务前置条件（Preconditions）在聚合根内部完成断言，违背时抛出领域特定异常（如 `CycleDetectedException`）。

***

### 12.3 Transactional Outbox 事务边界与投递机制

1. **同库本地事务落库**：业务写操作与 `iam_outbox` 待发送记录在**同一个本地数据库事务**中提交。
2. **状态与重试**：Outbox 轮询线程以每秒 500 条的吞吐拉取 `status = 'PENDING'` 记录发送至 RabbitMQ；成功后推进为 `PUBLISHED`，失败则依据指数退避算法重试最大 5 次，超出后置为 `DEAD` 并携带 `last_error_code` 保留现场（人工重投端点见 §14.2.5，MQ 消费死信人工介入见 §14.2.4，`DEC-012`）。

***

### 12.4 Redis Lua 原子租约幂等机制与状态机

为保障金融级分布式调用与网络重试场景下的绝对幂等，`iam-idempotent-spring-boot-starter` 基于 Redis Lua 脚本实现租约状态机：

```mermaid
sequenceDiagram
    autonumber
    participant Client as 客户端
    participant IdemFilter as IdempotentRequestFilter
    participant Redis as Redis (Lua 脚本)
    participant Biz as 业务 UseCase

    Client->>IdemFilter: 请求携带 Header: Idempotency-Key
    IdemFilter->>Redis: EVALSHA 执行加锁 Lua 脚本
    alt Key 首次进入
        Redis-->>IdemFilter: 成功获取锁，状态标记为 EXECUTING (租约 30s)
        IdemFilter->>Biz: 执行业务用例
        Biz-->>IdemFilter: 业务执行成功，返回结果
        IdemFilter->>Redis: 更新状态为 SUCCESS，缓存响应体与哈希值 (保留 24h)
        IdemFilter-->>Client: 200 OK 业务结果
    else Key 重复且状态为 SUCCESS 且请求体哈希一致
        Redis-->>IdemFilter: 命中幂等缓存
        IdemFilter-->>Client: 立即重放历史响应体 (幂等成功)
    else Key 重复但请求体哈希不一致
        IdemFilter-->>Client: 409 IAM_IDEMPOTENCY_KEY_CONFLICT
    else Key 重复且状态仍为 EXECUTING
        IdemFilter-->>Client: 409 请求正在并发处理中，请稍后重试
    end
```

***

### 12.5 跨服务领域事件全目录 (Domain Events Schema and Payloads)

| 事件名称                          | Exchange / Routing Key    | 产生源微服务                      | 消费方微服务                                  | 业务触发与语义                      |
| :---------------------------- | :------------------------ | :-------------------------- | :-------------------------------------- | :--------------------------- |
| `TenantBootstrappedEvent`     | `iam.tenant.bootstrapped` | `iam-identity-service`      | `iam-file-service`, `iam-audit-service` | 租户引导完成，分配存储与审计空间             |
| `UserDisabledEvent`           | `iam.user.disabled`       | `iam-identity-service`      | `iam-auth-service`, `iam-gateway`       | 用户停用，全端踢退会话                  |
| `RolePermissionsUpdatedEvent` | `iam.role.updated`        | `iam-authorization-service` | `iam-authorization-service` (本地缓存), 网关  | 角色权限集变更，推进 permissionVersion |
| `ShareGrantedEvent`           | `iam.share.granted`       | `iam-sharing-service`       | `iam-authorization-service`             | 跨主体共享创建，物化投影并推进 Epoch        |
| `ShareRevokedEvent`           | `iam.share.revoked`       | `iam-sharing-service`       | `iam-authorization-service`             | 共享撤销，物理标记撤销并推进 Epoch         |
| `FileScanCompletedEvent`      | `iam.file.scanned`        | `iam-file-service`          | `iam-audit-service`                     | 文件病毒/DLP扫描完成，更新可见性           |

#### 典型事件载荷示例（`ShareRevokedEvent`）

```json
{
  "eventId": "100293847291029384",
  "eventType": "ShareRevokedEvent",
  "occurredAt": "2026-10-24T22:30:00.123Z",
  "tenantId": "1",
  "traceId": "trace-918237198273",
  "payload": {
    "shareId": "5001239847192",
    "resourceId": "8810293",
    "targetType": "USER",
    "targetId": "1002",
    "operationIds": ["301", "302"],
    "epoch": 4
  }
}
```

> [🔝 回到目录索引](#目录索引)

***

## 第十三部分 安全威胁模型与 STRIDE 防御矩阵 (Threat Modeling and STRIDE)

### 13.1 STRIDE 威胁矩阵与防御落地清单

| STRIDE 威胁类别                       | 潜在攻击场景                   | 系统内建防御技术措施                                                           |
| :-------------------------------- | :----------------------- | :------------------------------------------------------------------- |
| **S (Spoofing 仿冒)**               | 伪造 Token 或中间人伪造网关身份      | ES256 非对称 JWT 签名、HTTPS JWKS 轮转、网关内部签名委托头 HMAC 校验                     |
| **T (Tampering 篡改)**              | 修改请求体 ID 或越权修改角色绑定       | 全量输入 Schema 严格校验、幂等键携带请求体 SHA-256 哈希校验防篡改                            |
| **R (Repudiation 抵赖)**            | 管理员越权操作或执行敏感赋权后抵赖        | 事务性操作审计日志、全链路 MDC TraceId 贯通、导出审计日志数字指纹封存                            |
| **I (Info Disclosure 泄露)**        | API 返回过多敏感列、未授权查看他人薪资    | 列级 `FieldPolicy` 强制 `HIDE`/`MASK`、`TypedMasker` 动态掩码、Fail-Closed 全掩码 |
| **D (Denial of Service 拒绝服务)**    | 恶意构造高复杂度 ABAC DSL、高频暴力破解 | Condition DSL 深度 ≤ 8、Token ≤ 64 硬拦截；Argon2id 登录失败限流与验证码              |
| **E (Elevation of Privilege 提权)** | 共享越权（授予自身没有的权限）、SoD 冲突   | 共享边界严格下限校验；静态 SoD 互斥阻断；动态 SoD 自我审批禁止                                 |

***

### 13.2 20 大安全滥用案例 (Abuse Cases) 与系统级防范策略

1. **已作废 Refresh Token 窃取重放（Token Theft Abuse）**：
   - *攻击*：黑客窃取已被使用的 Refresh Token 尝试轮换获取新 Access Token。
   - *防御*：服务端维护 Token 家族（Family ID）。一旦已标记消费的 Token 再次被请求，系统判定攻击发生，即刻吊销该家族全部会话，触发全端强退。
2. **分布式网络乱序导致的撤权死灰复燃（Stale Projection Abuse）**：
   - *攻击*：管理员已撤销某共享，但由于网络分区，授权服务收到滞后的历史事件。
   - *防御*：单调递增 `Projection Epoch`。授权引擎校验当前投影纪元，一旦落后于预期纪元，直接触发 `503 IAM_SHARE_PROJECTION_STALE` 拒绝脏读。
3. **恶意超大压缩包炸弹瘫痪服务（ZIP Bomb Abuse）**：
   - *攻击*：上传几 KB 的高压缩比压缩包，解压后达数百 GB 耗尽服务器磁盘与内存。
   - *防御*：上传后流式计算解压比（阈值 100:1），单层解压大小超限或解压层数 ≥ 3 时，直接判定为恶意文件并触发 `423 IAM_FILE_SCAN_FAILED`。
4. **租户伪造请求头越权跨租户串包（Tenant Header Spoofing）**：
   - *攻击*：在 HTTP 请求头中传入伪造的 `X-Iam-Tenant-Id: 2` 尝试窃取其他租户数据。
   - *防御*：网关外部拦截并强制从验证通过的 JWT Token 中提取真实的 `tenant_id` 覆写该头，后端 MyBatis 拦截器物理注入租户隔离条件。
5. **动态 Condition DSL 表达式注入与 RCE（DSL Injection Abuse）**：
   - *攻击*：在 ABAC 条件中输入恶意的 Java 反射或脚本执行字符串。
   - *防御*：自研专用受限 AST 求值器，禁止任何外部函数反射调用，仅支持白名单安全操作符，语法深度严格 ≤ 8。
6. **未授权转分享权限提权（Reshare Privilege Escalation）**：
   - *攻击*：仅持有资源读权限的用户，尝试将该资源以写权限分享给他人。
   - *防御*：权利下限原则校验。系统自动计算授予者权限交集，超出原权限范围直接抛出 `403 IAM_SHARE_OPERATION_ESCALATION`。
7. **重放历史请求绕过幂等性（Request Replay Abuse）**：
   - *攻击*：截获支付或审批请求包并重复发送。
   - *防御*：Redis Lua 租约幂等机制，比对请求体 SHA-256 哈希值，若一致则幂等重放历史响应，不一致则判定为篡改并报错 `409`。
8. **硬件 Passkey 凭据物理克隆（Authenticator Cloning Abuse）**：
   - *攻击*：物理复制硬件安全密钥并向服务器发起认证。
   - *防御*：单调递增 `sign_count` 校验，若客户端上报计数值 ≤ 数据库存储值，判定克隆并即刻吊销凭证。
9. **暴力破解租户登录密码（Password Brute Force）**：
   - *攻击*：针对特定用户名进行高频字典猜测。
   - *防御*：Argon2id 高计算成本天然增加破解门槛，配合 IP/账号双重滑动窗口限流（1分钟5次失败触发15分钟锁定及验证码）。
10. **修改密码后旧设备持有 Token 持续越权（Zombie Session Abuse）**：
    - *攻击*：员工离职或改密后，其手机端已颁发的旧 JWT 在 15 分钟内继续访问系统。
    - *防御*：改密原子递增 Redis 中的 `session_version`，网关会话围栏毫秒级生效，旧 Token 立即返回 `401`。
11. **组织部门层级成环破坏（Hierarchy Cycle Abuse）**：
    - *攻击*：将根部门移动至其子部门下，导致全系统组织树死循环崩溃。
    - *防御*：闭包表层级距离检索，若目标父节点属于当前节点的后代节点，硬阻断并抛出 `422`。
12. **虚假假审批绕过真实授权（Fake Approval Bypass）**：
    - *攻击*：攻击者伪造审批单通过状态，试图在未授权情况下访问资源。
    - *防御*：审批人同意时，系统在单事务中原子执行物理权限表的增写（`iam_user_role` 等），授权决策只认底层真实权限事实，不认临时审批单据。
13. **利用大文件上传消耗存储带宽（Bandwidth Exhaustion Abuse）**：
    - *攻击*：海量大文件通过业务应用服务器中转上传造成网络瘫痪。
    - *防御*：Presigned PUT URL 直传 S3 兼容对象存储，流量完全绕开微服务核心节点。
14. **伪造文件名或扩展名绕过安全检查（MIME Spoofing Abuse）**：
    - *攻击*：将可执行的 `.exe` 伪装成 `.pdf` 上传。
    - *防御*：Magic Number 文件头魔数深度探测，与扩展名校验比对，不匹配直接标记违规。
15. **利用深度分页消耗数据库缓冲池（Deep Pagination DoS）**：
    - *攻击*：请求 `page=100000, pageSize=100` 导致数据库产生全表扫描和巨量回表。
    - *防御*：严格限制 `pageSize <= 100`，超限分页引导采用单调游标查询（`id > #{lastId}`）。
16. **越权访问他人敏感字段（Sensitive Field Snooping）**：
    - *攻击*：普通员工调用员工接口尝试读取高管薪资列。
    - *防御*：列级 `FieldPolicy` 判定，若未明确授权 `READ` 则直接在网关或序列化层剔除该字段，即使返回也是全掩码 `"***"`。
17. **伪造网关内部委托头越权（Service Identity Spoofing）**：
    - *攻击*：攻击者绕过网关直接向内部微服务发送伪造的 `X-Iam-User-Id` 头。
    - *防御*：微服务间启用 mTLS 双向认证，网关注入带有 HMAC-SHA256 签名的内部委托头，微服务校验签名后方才信任。
18. **删除在用岗位导致名册数据孤儿（Position In-Use Deletion）**：
    - *攻击*：删除关键行政岗位导致大量用户职位属性悬空。
    - *防御*：在用引用计数强制断言，关联人员数 > 0 时硬阻断删除并返回 `409`。
19. **草稿菜单非法提前暴露（Unpublished Menu Leakage）**：
    - *攻击*：普通用户通过 API 提前获取正在测试中的草稿菜单项。
    - *防御*：客户端拉取导航接口严格过滤 `publish_status = 'PUBLISHED'`，草稿仅在管理后台可见。
20. **审计日志篡改与抵赖（Audit Log Tampering）**：
    - *攻击*：攻击者获取数据库权限后删除或修改自己的高危操作审计记录。
    - *防御*：审计记录在生成时计算包含 TraceId、操作人和载荷的不可逆数字指纹，异步归档转存至只读 ClickHouse 及冷归档存储，杜绝事后篡改。

***

### 13.3 零信任内部服务互信与网关签名委托头机制

- 网关验签客户端 Token 后，使用内部共享对称密钥对主体信息（`userId`, `tenantId`, `roles`, `timestamp`）进行 HMAC-SHA256 签名，生成内部签名头 `X-Iam-Internal-Signature`；
- 下游微服务接收到请求时，验证签名有效性且时戳偏差在 30 秒以内，从而安全信任该主体身份，无需重复执行昂贵的 JWT 验签。

> [🔝 回到目录索引](#目录索引)

***

## 第十四部分 统一安全审计 可观测性与生产运营 (Observability, Audit and Operations)

### 14.1 全链路安全审计模型与 MDC TraceId 贯通

全链路统一集成 `MDC` 与分布式链路追踪：

- 请求自网关进入时，分配或透传唯一 `X-Iam-Trace-Id`；
- 跨 HTTP 调用、异步 MQ 消息与 Scheduled Job 执行全程保留 TraceId；
- 审计记录（`iam_audit_log`，生产表结构以 Flyway `V1`\~`V5` 迁移为准）包含：`id`、`tenant_id`、`actor_id`、`action`、`resource_type`、`resource_id`、`detail`（JSON 摘要）、`trace_id`（入站链路 TraceId，由 `TraceContextConstants.currentTraceId()` 取值：优先 MDC，缺失才回退生成）、`created_at`；MQ 归集来源另含 `source_service`、`source_event_id`；
- `trace_id` 由 Flyway `V4__audit_trace_id.sql` 引入（`VARCHAR(64) NULL`），使审计流水可按 trace 与网关/各服务日志对账：同步经由 `/internal/v1/audit/logs` 写入的记录落库为入站 TraceId，异步 MQ 归集的事件在无入站上下文时落库为 `NULL`（禁止伪造随机值）；冷归档 Parquet schema 同步包含 `trace_id` 列（可空），保障离线审计与在线流水可按同一 trace 关联；
- `trace_id` 可检索：`GET /admin/v1/audit/logs?traceId=<trace>` 精确匹配（Flyway `V5__audit_tenant_trace_index.sql` 提供 `(tenant_id, trace_id, created_at)` 索引），管理端「审计日志」页面同步提供 TraceId 展示列与该筛选条件，实现从一次请求回溯到全部审计留痕；
- 审计写入/查询端点响应中的 `traceId` 与落库 `trace_id`、日志 MDC 同源，不得使用随机 UUID 等与链路无关的标识（契约见 §14.2.3）。

***

### 14.2 ClickHouse/OLAP 高速聚合与审计冷归档导出

- **实时消费入库**：审计微服务异步监听安全事件，经 MyBatis-Plus + XML Mapper 批量写入关系库审计主表（`iam_audit_log`）；
- **OLAP 秒级聚合**：`iam.audit.olap.engine` 可切换聚合引擎标签（默认 `relational`，当前落地为关系库聚合；`clickhouse` 为后续扩展位，真实 ClickHouse 适配器尚未接入），支持按租户、用户、时间范围的多维分析与安全合规报表生成；
- **冷归档导出**：超过指定保留期（默认 90 天，可经 `iam.audit.archive.sweep.retention-days` 调整）的历史日志，自动压缩为 Parquet 归档转存至 RustFS 冷存储，降低主库存储成本（实现契约见 §14.2.1、§14.2.2）。

#### 14.2.1 冷归档导出端点契约（`POST /api/v1/audit/archive-export`）

- **鉴权**：`@RequirePermission(resource = "audit-analytics", operation = "archive-export")`；租户由可信上下文（委托令牌 / `X-Tenant-Id`）解析，查询参数 `tenantId` 与可信租户不一致时返回 `403 IAM_TENANT_CONTEXT_MISMATCH`。
- **请求参数**（均为可选）：`from`、`to`（ISO-8601，如 `2026-01-01T00:00:00Z`）；`to` 缺省为当前时刻，`from` 缺省为 `to - 24h`；要求 `from < to`。
- **响应 `200`**：`ApiResponse.data = { tenantId: string, exportedCount: number, storageTarget: string, olapEngine: "parquet", exportedAt: string }`；`tenantId` 按 64 位整数字符串化契约返回。
- **错误码**：
  - `400 IAM_INVALID_REQUEST`：时间窗非法或缺少可信租户上下文；
  - `400 IAM_AUDIT_ARCHIVE_WINDOW_EXCEEDED`：窗口内行数超过 `iam.audit.archive.max-rows`（默认 100000），Fail-Closed 拒绝而非截断上传；
  - `403 IAM_TENANT_CONTEXT_MISMATCH`：请求租户与可信上下文不一致；
  - `503 IAM_AUDIT_ARCHIVE_NOT_CONFIGURED`：归档管线未启用（`iam.audit.archive.enabled=false`）或未配置 RustFS 端点/凭据。
- **存储布局**：`parquet/tenant=<tenantId>/dt=<YYYY-MM-DD>/audit-<fromEpoch>-<toEpoch>-<uuid8>.parquet`；文件为 Apache Parquet 容器（`AvroParquetWriter` 写入），`GZIP` 压缩，Avro schema 字段为 `id/tenant_id/actor_id/action/resource_type/resource_id/detail/trace_id/created_at/source_service/source_event_id`（`trace_id` 为可空字符串，MQ 归集记录为 `null`）。
- **幂等性**：非幂等——每次调用生成含随机后缀的新对象；重复调用产生重复归档对象，下游按对象键去重，重复归档不改变主库数据。

#### 14.2.2 自动归档扫描（`AuditColdArchiveJob`）

- 由 `iam-audit-service` 内的 `@Scheduled` 任务执行（`iam-job-service` 当前只提供手动触发面，无调度引擎），默认 cron `0 0 3 * * ?`。
- 每次扫描窗口为 `[now-retention-days-window-days, now-retention-days)`，默认保留 90 天、窗口 2 天（含 1 天重叠，宁可重复不可漏档）；窗口再按 `slice-days`（默认 1 天）切片逐段导出，避免单次超过 `max-rows`。
- 单个切片行数超限时记录告警并跳过该切片，不中断整轮扫描；归档管线未配置时立即终止扫描（Fail-Closed）。
- 配置项（前缀 `iam.audit.archive.sweep`）：`enabled`（默认 `false`，prod 默认 `true`）、`cron`、`retention-days`、`window-days`、`slice-days`。

#### 14.2.3 审计写入与检索端点契约（`POST /internal/v1/audit/logs`、`GET /admin/v1/audit/logs`）

- **鉴权**：
  - `POST /internal/v1/audit/logs` 为服务间内部端点，prod 由 `iam.security.internal-token` 校验 `X-IAM-Internal-Token`（`iam-audit-service/application-prod.yml` 默认 `enabled: true`，secret 为空即启动失败），网关不路由 `/internal/**`；
  - `GET /admin/v1/audit/logs` 需 `@RequirePermission(resource = "audit", operation = "read")`，租户取可信上下文（委托令牌 / `X-Tenant-Id`），查询参数 `tenantId` 与可信租户不一致时返回 `403 IAM_TENANT_CONTEXT_MISMATCH`，缺失可信租户返回 `400 IAM_INVALID_REQUEST`。
- **写入请求**：`{ tenantId, actorId, action, resourceType, resourceId, detail }`，`tenantId`/`actorId`/`resourceId` 必须为正整数，`action`/`resourceType` 非空，`detail` 为 JSON 摘要字符串；`trace_id` 由服务端从入站链路上下文取 `TraceContextConstants.currentTraceId()`（**不接受客户端传入**）。
- **查询参数**（均可选）：`actorId`、`action`、`traceId`（精确匹配，长度 ≤ 64，命中 Flyway `V5__audit_tenant_trace_index.sql` 的 `(tenant_id, trace_id, created_at)` 索引）、`from`、`to`（ISO-8601）、`limit`（默认 `100`，服务端钳制上限 `500`）；结果按 `created_at DESC, id DESC` 排序。
- **响应 `200`**：`ApiResponse.data[] = { id: string, tenantId: string, actorId: string, action: string, resourceType: string, resourceId: string, detail: string, traceId: string | null, createdAt: string }`——所有 64 位 ID 按 SPEC 47 §9.1（D-1）契约字符串化，`traceId` 与落库 `trace_id`、日志 MDC 同源，MQ 归集记录可为 `null`。
- **幂等性**：同步写入端点非幂等（每次生成新 `id`）；MQ 归集路径以唯一键 `(source_service, source_event_id)` 保证重复投递不产生重复审计行，重复消息直接确认丢弃。
- **错误码**：`400 IAM_INVALID_REQUEST`（参数校验失败）、`403 IAM_TENANT_CONTEXT_MISMATCH`（跨租户伪造）、`409 IAM_AUDIT_CONFLICT`（写入冲突）、`503 IAM_AUDIT_ARCHIVE_NOT_CONFIGURED`（仅归档端点）。

#### 14.2.4 MQ 死信台账与人工介入端点契约（`/admin/v1/audit/dead-letters`）

- **落库时机**：业务队列的 `default-requeue-rejected=false` + 指数退避重试（3 次）耗尽或监听器主动 `AmqpRejectAndDontRequeueException` 后，消息经 `<queue>.dlx` → `<queue>.dlq`；`DeadLetterArchiveListener` 监听 `iam.mq.dead-letter.queues` 配置的死信队列，先写入 `iam_mq_dead_letter` 再 ack。落库失败则抛出异常交回监听器重试（不在未留痕的情况下 ack），并在 ERROR 日志中带上 `queue/messageId/payload` 以便人工找回。
- **鉴权**：`@RequirePermission(resource = "mq-dead-letter", operation = "read" | "replay" | "discard")`；租户与操作人一律取自可信委托上下文（`X-Tenant-Id` / `X-User-Id` 与委托令牌不一致时返回 `403 IAM_TENANT_CONTEXT_MISMATCH` / `IAM_SUBJECT_CONTEXT_MISMATCH`）。台账可见范围为「本租户 + 无租户归属的全局消息」，杜绝跨租户窥探。
- **端点**：

| 方法     | 路径                                                    | 权限                       |
| :----- | :---------------------------------------------------- | :----------------------- |
| `GET`  | `/admin/v1/audit/dead-letters`                        | `mq-dead-letter:read`    |
| `GET`  | `/admin/v1/audit/dead-letters/{deadLetterId}`         | `mq-dead-letter:read`    |
| `POST` | `/admin/v1/audit/dead-letters/{deadLetterId}/replay`  | `mq-dead-letter:replay`  |
| `POST` | `/admin/v1/audit/dead-letters/{deadLetterId}/discard` | `mq-dead-letter:discard` |

- **查询参数**（均可选）：`status`（`PENDING`/`REPLAYED`/`DISCARDED`，大小写不敏感）、`queueName`（精确匹配）、`limit`（默认 `50`，服务端钳制 `1..200`）；结果按 `first_seen_at DESC, id DESC` 排序。
- **响应 `200`**：`ApiResponse.data[] = { id: string, tenantId: string | null, queueName, messageId, originalQueue, originalExchange, routingKey, eventType, errorCode, errorMessage, status, replayCount: number, resolutionNote, firstSeenAt, lastSeenAt, resolvedAt, resolvedBy: string | null, version: number }`——64 位 ID 按 SPEC 47 §9.1 字符串化，`replayCount`/`version` 为计数与版本，保持 JSON 数值；详情端点额外返回 `payload` 与 `headersJson`（列表端点刻意不返回，避免 200 条大报文）。
- **请求体**（`replay`/`discard`，可省略）：`{ note?: string }`，`note` 最长 512 字符，写入 `resolution_note`。
- **幂等性**：读端点幂等；`replay`/`discard` 基于 `version` 做 compare-and-set，重复处置同一记录返回 `409 IAM_DEAD_LETTER_CONFLICT`（不会二次投放）。`replay` 先发布后置位：发布失败记录保持 `PENDING` 供重试（Fail-Closed），并发竞态最坏情形是一次重复投递，由消费侧幂等（审计唯一键 `(source_service, source_event_id)`、共享 ACL 投影纪元）兜底。
- **错误码**：`400 IAM_INVALID_REQUEST`（参数非法/非正整数 ID）、`403 IAM_TENANT_CONTEXT_MISMATCH`/`IAM_SUBJECT_CONTEXT_MISMATCH`、`404 IAM_DEAD_LETTER_NOT_FOUND`、`409 IAM_DEAD_LETTER_CONFLICT`（已终态或并发处置）、`409 IAM_DEAD_LETTER_NOT_REPLAYABLE`（缺失原始交换机/路由键）、`503 IAM_DEAD_LETTER_REPLAY_DISABLED`（该服务未启用 MQ）、`503 IAM_DEAD_LETTER_REPLAY_UNAVAILABLE`（broker 不可达或消息头损坏）。
- **指标与容量治理**：`iam.mq.dlq.depth{queue}` gauge 由 `DeadLetterQueueDepthMetrics` 轮询（`iam.mq.dead-letter.depth-poll-interval`，默认 30s）写入，深度达到 `iam.mq.dead-letter.depth-alert-threshold`（默认 100）时输出 WARN 告警日志；已处置（`REPLAYED`/`DISCARDED`）记录由 `ScheduledDeadLetterCleanupTask` 按 `retention-days`（默认 30 天）清理，`PENDING` 记录永不自动删除。
- **配置项**（前缀 `iam.mq.dead-letter`）：`enabled`（默认 `true`，仍需 `iam.mq.enabled=true` 才启动监听器）、`queues`（默认 `iam.audit.auth-login.dlq,iam.authz.share-acl.dlq`）、`depth-poll-interval`、`depth-alert-threshold`、`retention-days`、`cleanup-batch-size`、`cleanup-cron`。未被列入 `queues` 的死信队列不会进入台账（Fail-Closed：宁可不可见，不可悄悄消费掉）。

#### 14.2.5 Outbox 死信与人工重投端点契约（`/admin/v1/{auth|sharing}/outbox-events`）

- **背景**：业务事务经 Outbox 表 `sys_outbox_event` 异步投递；relay 以指数退避重试 `maxAttempts`（默认 5）次后把事件置为 `DEAD` 并记录 `last_error_code`（见 §12.3 与 `DEC-012`）。`DEAD` 事件不会再被 relay 扫描，必须人工确认后重投，否则业务侧事件永久丢失。
- **数据归属**：`sys_outbox_event` 位于各业务服务自有库，因此管理端按服务分别暴露：`iam-auth-service`（`iam-auth-service/V2__session_projection_outbox.sql`）与 `iam-sharing-service`（`iam-sharing-service/V2__sharing_outbox.sql`）。两端点语义一致，仅库表归属不同。
- **契约索引**：本节给出资源统一定义（背景/鉴权/端点/查询/响应/状态机/运维指引）；三个写端点的请求体、响应示例、完整校验矩阵与审计检索分别见 §14.2.5.1（重投）、§14.2.5.2（追加额度）、§14.2.6（放弃）。
- **curl 示例的公共变量**（三个写端点示例共用；`auth` 与 `sharing` 仅路径前缀不同）：

```bash
GW="https://<gateway>"
TOKEN="<持有 outbox-event:read/replay/grant-budget/discard 中对应权限的访问令牌>"
TENANT=20001
USER=30001
EVENT=9001
AUTH_OUTBOX="$GW/admin/v1/auth/outbox-events"
SHARING_OUTBOX="$GW/admin/v1/sharing/outbox-events"
```

- **鉴权**：`@RequirePermission(resource = "outbox-event", operation = "read" | "replay" | "grant-budget" | "discard")`；租户取自可信委托上下文（`X-Tenant-Id` 与委托令牌不一致返回 `403 IAM_TENANT_CONTEXT_MISMATCH`）。查询、重投、追加额度、放弃均强制 `tenant_id = 可信租户`，不存在跨租户批量重投入口。
- **端点**：

| 服务                    | 方法     | 路径                                                             | 权限                          |
| :-------------------- | :----- | :------------------------------------------------------------- | :-------------------------- |
| `iam-auth-service`    | `GET`  | `/admin/v1/auth/outbox-events`                                 | `outbox-event:read`         |
| `iam-auth-service`    | `POST` | `/admin/v1/auth/outbox-events/{outboxEventId}/replay`          | `outbox-event:replay`       |
| `iam-auth-service`    | `POST` | `/admin/v1/auth/outbox-events/{outboxEventId}/budget-grant`    | `outbox-event:grant-budget` |
| `iam-auth-service`    | `POST` | `/admin/v1/auth/outbox-events/{outboxEventId}/discard`         | `outbox-event:discard`      |
| `iam-sharing-service` | `GET`  | `/admin/v1/sharing/outbox-events`                              | `outbox-event:read`         |
| `iam-sharing-service` | `POST` | `/admin/v1/sharing/outbox-events/{outboxEventId}/replay`       | `outbox-event:replay`       |
| `iam-sharing-service` | `POST` | `/admin/v1/sharing/outbox-events/{outboxEventId}/budget-grant` | `outbox-event:grant-budget` |
| `iam-sharing-service` | `POST` | `/admin/v1/sharing/outbox-events/{outboxEventId}/discard`      | `outbox-event:discard`      |

- **三个写端点的 curl 速查**（成功路径各一条，变量见上方公共变量；完整示例、错误分支与响应体见 §14.2.5.1 / §14.2.5.2 / §14.2.6）：

```bash
# ① 重投：DEAD → PENDING，随后由 relay 重新投递（无请求体）
curl -s -i -X POST -H "Authorization: Bearer $TOKEN" \
  -H "X-Tenant-Id: $TENANT" -H "X-User-Id: $USER" \
  "$AUTH_OUTBOX/$EVENT/replay"

# ② 追加额度：根因已修但预算耗尽时使用（body 必填 grantedReplays + reason）
curl -s -i -X POST -H "Authorization: Bearer $TOKEN" \
  -H "X-Tenant-Id: $TENANT" -H "X-User-Id: $USER" \
  -H "Content-Type: application/json" \
  -d '{"grantedReplays":2,"reason":"下游 MQ 已恢复，消费者已升级到 schema v2"}' \
  "$AUTH_OUTBOX/$EVENT/budget-grant"

# ③ 放弃：重投已无法修复时的终态出口（body 必填 reason，须写明业务补偿方式）
curl -s -i -X POST -H "Authorization: Bearer $TOKEN" \
  -H "X-Tenant-Id: $TENANT" -H "X-User-Id: $USER" \
  -H "Content-Type: application/json" \
  -d '{"reason":"消费端已下线该事件类型，已用离线脚本补齐会话投影（批次 B-20261212）"}' \
  "$AUTH_OUTBOX/$EVENT/discard"

# sharing 服务：把 $AUTH_OUTBOX 换成 $SHARING_OUTBOX，路径/权限/语义完全一致
```

- **查询参数**：`limit`（默认 `50`，服务端钳制 `1..200`）；只返回 `event_status = 'DEAD'` 的事件，按 `created_at DESC, id DESC` 排序。
- **响应 `200`**：`ApiResponse.data[] = { id: string, eventId: string, tenantId: string, aggregateId: string, aggregateVersion: number, schemaVersion: number, retryCount: number, manualReplayCount: number, manualReplayBudget: number, status, aggregateType, eventType, lastErrorCode: string | null, createdAt }`；64 位 ID 字符串化，`aggregateVersion`/`schemaVersion`/`retryCount`/`manualReplayCount`/`manualReplayBudget` 为版本与计数，保持 JSON 数值。列表、重投、追加额度、放弃的响应均不返回 `payload`（单条上限 64 KiB）；`lastErrorCode`、`manualReplayCount`、`manualReplayBudget` 必须返回，运维据此判断失败根因与剩余重投额度（有效上限 = `manualReplayBudget + iam.outbox.admin.max-manual-replays`）。
- **重投语义**：`UPDATE ... SET event_status='PENDING', retry_count=0, next_retry_at=now, claim_owner=NULL, claim_until=NULL, last_error_code='MANUAL_REPLAY', manual_replay_count=manual_replay_count+1, version=version+1 WHERE id=? AND tenant_id=? AND event_status='DEAD' AND manual_replay_count < ?`。三个条件共同构成 compare-and-set：`event_status='DEAD'` 保证不抢占 relay 租约（`PENDING`/`CLAIMED` 一律拒绝），`manual_replay_count < replayCap` 是**人工重投预算熔断**，其中 `replayCap = manual_replay_budget + maxManualReplays`（`maxManualReplays` 默认 3，配置 `iam.outbox.admin.max-manual-replays`），防止根因未修时被反复重投掩盖故障。并发重投只有一次成功，随后由 Outbox relay 按正常节奏重新投递到原始 `exchange_name`/`routing_key`，消费侧仍需保持幂等。
- **追加额度语义（`budget-grant`）**：`POST`，请求体 `{ grantedReplays: number, reason: string }`。`UPDATE sys_outbox_event SET manual_replay_budget = manual_replay_budget + #{granted}, last_error_code='MANUAL_REPLAY_BUDGET_GRANTED', version=version+1 WHERE id=? AND tenant_id=? AND event_status='DEAD' AND manual_replay_budget + #{granted} <= ?`。语义与约束：
  - 定位：根因（下游不可达 / schema 不兼容）**已修复**但基础预算耗尽时的正式出口，取代"让 DBA 手工重置 `manual_replay_count`"。
  - 只增不清零：`manual_replay_count` 保留历史，审计上不会被抹掉；追加后仍需**手动重投**，不会自动重发。
  - 双重上限：单次 `grantedReplays ≤ iam.outbox.admin.max-grant-per-request`（默认 5，超出返回 `400 IAM_INVALID_REQUEST`）；单事件累计 `manual_replay_budget ≤ iam.outbox.admin.max-total-granted-budget`（默认 20，超出返回 `409 IAM_OUTBOX_REPLAY_BUDGET_CAP_EXCEEDED`）。
  - 仅 `DEAD` 可追加：`PENDING`/`CLAIMED`/`PUBLISHED` 返回 `409 IAM_OUTBOX_EVENT_NOT_DEAD`，与非 `DEAD` 重投保持同一口径。
  - `reason` 必填（`@NotBlank`，≤200 字符），只落服务日志（`WARN`，含 `tenantId`/`eventId`/`granted`/`reason`），不写入 `last_error_code`（该列 128 字符，避免截断与语义污染）；库内以 `MANUAL_REPLAY_BUDGET_GRANTED` 留痕。
- **放弃语义（`discard`）**：`POST`，请求体 `{ reason: string }`。`UPDATE sys_outbox_event SET event_status='DISCARDED', next_retry_at=NULL, claim_owner=NULL, claim_until=NULL, last_error_code='MANUAL_DISCARD', version=version+1 WHERE id=? AND tenant_id=? AND event_status='DEAD'`。语义与约束：
  - 定位：追加额度到顶（`manual_replay_budget` 达 `max-total-granted-budget`）后仍反复失败，说明重投无法修复该死信；此端点给出**终态出口**，避免事件永久卡在 `DEAD` 且接口只会拒绝。
  - 不删除行：保留 `payload`、`last_error_code`、`manual_replay_count` 供审计与事后对账；`DISCARDED` 不会被 relay 扫描，也不再出现在 `DEAD` 管理列表。
  - 业务必须补偿：放弃意味着该业务事实不会经 MQ 传播，调用方须在业务侧完成数据修复（对账/补数），`reason` 必填且应写明补偿方式。
  - 仅 `DEAD` 可放弃：`PENDING`/`CLAIMED`/`PUBLISHED` 返回 `409 IAM_OUTBOX_EVENT_NOT_DEAD`；并发放弃（CAS 未命中）同码。
  - 清理策略：`DISCARDED` 行不参与 `ScheduledOutboxCleanupTask`（该任务只清 `PUBLISHED` 且有保留期），由运维按归档策略处理，接口不提供删除。
  - `reason` 必填（`@NotBlank`，≤200 字符），只落服务日志（`WARN`，含 `tenantId`/`eventId`/`reason`），库内以 `MANUAL_DISCARD` 留痕。
- **幂等性**：读端点幂等；重投对同一事件重复提交返回 `409 IAM_OUTBOX_EVENT_NOT_DEAD`，不会重复放行；预算耗尽返回 `409 IAM_OUTBOX_REPLAY_BUDGET_EXHAUSTED`；追加额度是**非幂等**的累加操作，重复提交会继续累加（受累计上限保护），因此前端每次提交都要求填写原因；放弃是幂等的终态迁移，重复提交返回 `409 IAM_OUTBOX_EVENT_NOT_DEAD`。
- **错误码**：`400 IAM_INVALID_REQUEST`（非正整数 ID / `limit` 越界 / `grantedReplays` 非正或超单次上限 / `reason` 为空或超长）、`403 IAM_TENANT_CONTEXT_MISMATCH`、`404 IAM_OUTBOX_EVENT_NOT_FOUND`（事件不存在或不属于本租户）、`409 IAM_OUTBOX_EVENT_NOT_DEAD`（事件处于 `PENDING`/`CLAIMED`/`PUBLISHED`/`DISCARDED`，不提供强制重发或重复终结）、`409 IAM_OUTBOX_REPLAY_BUDGET_EXHAUSTED`（人工重投次数达有效上限）、`409 IAM_OUTBOX_REPLAY_BUDGET_CAP_EXCEEDED`（追加额度将超过单事件累计上限）、`503 IAM_OUTBOX_ADMIN_UNAVAILABLE`（该运行时未装配 Outbox 基础设施，如未启用数据源）。
- **配置项**（`iam.outbox.admin.*`）：`max-manual-replays`（默认 `3`，基础人工重投预算）、`max-grant-per-request`（默认 `5`，单次追加上限）、`max-total-granted-budget`（默认 `20`，单事件累计追加上限）。
- **网关路由**：`iam-auth` 路由登记 `/admin/v1/auth/outbox-events`、`/admin/v1/auth/outbox-events/**`；`iam-sharing` 路由登记 `/admin/v1/sharing/outbox-events`、`/admin/v1/sharing/outbox-events/**`（`iam-gateway/src/main/resources/application.yml`）。`budget-grant`、`discard` 落在 `/**` 通配内，无需单独登记。
- **状态机**（仅人工重投可打破 `DEAD`，且受人工重投预算约束）：

```text
PENDING ──claim──> CLAIMED ──成功──> PUBLISHED（终态，保留 retention 后清理）
   ▲                  │
   │                  ├──可重试失败（retry_count < maxAttempts=5）──> PENDING（next_retry_at 指数退避）
   │                  └──重试耗尽 / 不可重试异常（retry_count >= 5）──> DEAD（relay 不再扫描）
   └───────────────────── 人工重投 POST {id}/replay（retry_count=0, last_error_code=MANUAL_REPLAY）───┘
DEAD ──追加额度 POST {id}/budget-grant（manual_replay_budget += n，仍停留在 DEAD，需再手动重投）──> DEAD
DEAD ──放弃 POST {id}/discard（last_error_code=MANUAL_DISCARD）──> DISCARDED（终态，保留审计、需业务补偿）
```

- **运维操作指引**：
  1. **触发条件**：`GET .../outbox-events` 返回非空，或监控发现业务侧事件缺失（如会话投影/共享 ACL 未更新）时，按 `eventType`、`aggregateType`/`aggregateId`、`lastErrorCode`、`retryCount` 定位根因。列表同时返回 `manualReplayCount`，用于判断该死信已被人工重投过几次（预算默认 3 次）。`payload` 不上管理端（单条上限 64 KiB，避免大报文拖垮列表）。`DEAD` 事件不会自动消失，仅 `PUBLISHED` 记录有保留期清理（`ScheduledOutboxCleanupTask`）。
  2. **先修根因再重投**：确认失败原因（下游不可达、schema 版本不兼容、路由键/交换机缺失）已排除，再执行 `POST .../{id}/replay`；否则事件会再次进入 `DEAD` 并额外消耗一轮重试预算。
  3. **调用示例**：只有查询需要额外示例（写端点见上方「三个写端点的 curl 速查」）。`X-Tenant-Id`/`X-User-Id` 由前端登录态注入；服务端以可信委托上下文裁决，二者不一致即 403。

```bash
# 查询本租户 DEAD 事件（limit 默认 50，服务端钳制 1..200）
curl -s -H "Authorization: Bearer $TOKEN" \
  -H "X-Tenant-Id: $TENANT" -H "X-User-Id: $USER" \
  "$AUTH_OUTBOX?limit=50"
```

4. **错误处置**：`404 IAM_OUTBOX_EVENT_NOT_FOUND`（ID 错误 / 跨租户）→ 重新查询列表确认；`409 IAM_OUTBOX_EVENT_NOT_DEAD`（事件正在投递或已发布，接口**不提供**强制重发，避免与 relay 租约抢同一行）→ 等待 relay 完成或重新查询，不要绕过接口改库；`409 IAM_OUTBOX_REPLAY_BUDGET_EXHAUSTED`（重投次数达有效上限）→ 根因未修则回到第 2 步，根因已修则转第 6 步追加额度；`409 IAM_OUTBOX_REPLAY_BUDGET_CAP_EXCEEDED`（该事件累计追加额度已达单事件上限）→ 说明重投已反复失败，必须回到第 2 步定位根因，不允许再扩大额度；`503 IAM_OUTBOX_ADMIN_UNAVAILABLE`（该服务未装配数据源/Outbox 组件或网关未放行路由）→ 先修部署，不接受"手工改库"绕过。
5. **结果验证**：重投成功后该事件从列表消失（列表只查 `DEAD`），库内应变为 `event_status='PENDING'`、`retry_count=0`、`manual_replay_count` 加 1、`last_error_code='MANUAL_REPLAY'`；relay 下一轮投递成功即转 `PUBLISHED`。若再次回到 `DEAD`（重新出现在列表且 `retryCount` 递增），说明根因未消除：`manualReplayCount` 会随每次人工重投递增，达到有效上限后接口直接拒绝。
6. **预算耗尽后的正式出口**：确认根因已修复（下游恢复、消费者已兼容新 schema）后，由具备 `outbox-event:grant-budget` 的运维调用 `POST .../{id}/budget-grant`，请求体填 `grantedReplays`（1 次起，单次不超过 `max-grant-per-request`）与必填的 `reason`。追加成功返回刷新后的事件快照（`manualReplayBudget` 已增加），随后仍需执行第 3 步手动重投。追加不解除"只能重投 `DEAD`"与"单事件累计上限"两条约束，也不清空 `manual_replay_count`。
7. **权限最小化**：`outbox-event:read` 供排查看板，`outbox-event:replay`/`grant-budget`/`discard` 仅授予运维管理员（三者风险递增，可分别授予）；未授予对应权限时前端按钮隐藏（服务端仍会以 403 拒绝越权调用）。
8. **重投已无法修复时的终态处置**：追加额度达上限仍反复失败，说明该事件不能靠 MQ 重投修复。持 `outbox-event:discard` 的运维调用 `POST .../{id}/discard`，请求体填 `reason`（须写明业务侧补偿方式），事件转 `DISCARDED` 终态并从 DEAD 列表消失。随后必须在业务侧完成数据修复（对账/补数），否则业务事实永久缺失；`DISCARDED` 记录保留供审计，接口不提供删除。完整契约（请求/响应示例、校验矩阵、审计查询）见 §14.2.6。
9. **与 MQ 死信的边界**：Outbox 死信（本端点）是"业务事务已提交、消息未投出"，重投由 relay 完成；MQ 消费死信（§14.2.4）是"消息已投出、消费失败"，重投直接回原始交换机。二者互不替代。

- **新增 Outbox 使用方检查清单**（`sys_outbox_event` 位于各服务自有库，无法跨库聚合，遗漏会导致该服务死信不可见）：
  1. 该服务 `pom.xml` 依赖 `iam-outbox-spring-boot-starter`，且 `mapper-locations` 包含 `classpath*:/mapper/**/*.xml`。
  2. 该服务 Flyway 迁移中 `sys_outbox_event` 含 `manual_replay_count INT UNSIGNED NOT NULL DEFAULT 0` 与 `manual_replay_budget INT UNSIGNED NOT NULL DEFAULT 0` 两列（与 `OutboxSchemaParityTest` 覆盖的 auth/sharing/authorization 三库保持一致；两列都不加 CHECK，避免破坏跨库约束一致性断言）。
  3. 该服务新增 `OutboxAdminController`（复制 auth 版，含 `replay`、`budget-grant`、`discard` 三个写端点，仅改 `@RequestMapping` 与本地 `ApiResponse` 包装），并依赖 `ObjectProvider` 注入以便在缺数据源时返回 503 而非启动失败。
  4. 网关 `application.yml` 对应路由追加 `/admin/v1/<service>/outbox-events` 与 `.../**` 两个 Path（`budget-grant`、`discard` 由 `/**` 覆盖，无需单独登记），并把该端点族的代表性路径加入 `iam-gateway` 的 `GatewayRouteCoverageTest.REQUIRED_PATHS`——该测试断言路由表覆盖每个管理端点族，未登记 Path 会直接构建失败（DEF-149）。
  5. 前端 `api/system/outbox.ts` 的 `OUTBOX_SOURCES` 追加一条（唯一真相，页面来源切换与请求路径同时生效），并在 `GetPageSchemaUseCase` 的 `outbox-events` 页面下登记三条操作：`operationId` 分别为 `outbox-event:replay`、`outbox-event:grant-budget`、`outbox-event:discard`（`controlId` 用 `btn-*`，仅供 DOM 定位，**前端 `hasOperation(...)` 必须传 `operationId`**，传 `controlId` 会恒为 false 并隐藏全部按钮）；三个权限码须同步登记到 `BootstrapTenantPermissionsUseCase` 的 `outbox-event` 资源操作列表，否则 `PermissionCatalogAndProdBaselineTest` 会失败。
  6. 冒烟：`GET` 返回 200（空列表也可）、无对应权限时 `POST` 返回 403；补一个 `OutboxAdminControllerTest` 覆盖 200 / 404 / 409(非 DEAD) / 409(预算耗尽) / 409(追加额度上限) / 409(重复放弃) / 400(超单次上限) / 503 八类结果。

##### 14.2.5.1 人工重投端点契约（`POST /admin/v1/{auth|sharing}/outbox-events/{id}/replay`）

> 三级阶梯的第 1 步：根因已排除、预算尚有余量时的首选动作。语义与熔断条件见本节前文「重投语义」，此处补齐请求/响应、校验矩阵、审计与前端入口。

- **请求**：无请求体（`Content-Type` 可省略）；路径参数 `outboxEventId` 必须是正整数十进制字符串，否则 `400 IAM_INVALID_REQUEST`。租户只能来自可信委托上下文或与之匹配的 `X-Tenant-Id`。

```bash
# ① auth 服务：重投（DEAD → PENDING，随后由 relay 按正常节奏重新投递）
curl -s -i -X POST -H "Authorization: Bearer $TOKEN" \
  -H "X-Tenant-Id: $TENANT" -H "X-User-Id: $USER" \
  "$AUTH_OUTBOX/$EVENT/replay"

# ② sharing 服务：语义相同，仅路径前缀不同
curl -s -i -X POST -H "Authorization: Bearer $TOKEN" \
  -H "X-Tenant-Id: $TENANT" -H "X-User-Id: $USER" \
  "$SHARING_OUTBOX/$EVENT/replay"

# ③ 失败分支（命令不变，-i 已回显状态行与 code；均不产生任何写入）
#    409 {"success":false,"code":"IAM_OUTBOX_EVENT_NOT_DEAD"}          ← 事件在投递/已发布/已放弃
#    409 {"success":false,"code":"IAM_OUTBOX_REPLAY_BUDGET_EXHAUSTED"} ← 人工重投预算已耗尽
#    404 {"success":false,"code":"IAM_OUTBOX_EVENT_NOT_FOUND"}         ← ID 错误或不属于本租户
```

- **响应 `200`**：返回处置后重新读取的事件快照（`status` 已为 `PENDING`、`retryCount` 归零、`manualReplayCount` 加 1、`lastErrorCode` 为 `MANUAL_REPLAY`），`payload` 不返回。

```json
{
  "success": true,
  "code": "OK",
  "data": {
    "id": "9001",
    "eventId": "9101",
    "tenantId": "1001",
    "aggregateType": "SESSION",
    "aggregateId": "5001",
    "retryCount": 0,
    "manualReplayCount": 2,
    "manualReplayBudget": 0,
    "status": "PENDING",
    "eventType": "auth.session.created",
    "lastErrorCode": "MANUAL_REPLAY",
    "createdAt": "2026-12-12T00:00:00Z"
  },
  "traceId": "..."
}
```

- **校验矩阵与错误码**：

| 情形                                                                    | HTTP | `code`                               |
| :-------------------------------------------------------------------- | :--: | :----------------------------------- |
| 重投成功                                                                  |  200 | `OK`                                 |
| ID 非正整数                                                               |  400 | `IAM_INVALID_REQUEST`                |
| 缺少 `outbox-event:replay` 权限                                           |  403 | 权限拒绝（统一安全层）                          |
| 委托上下文与 `X-Tenant-Id` 不一致                                              |  403 | `IAM_TENANT_CONTEXT_MISMATCH`        |
| 事件不存在或不属于本租户                                                          |  404 | `IAM_OUTBOX_EVENT_NOT_FOUND`         |
| 事件为 `PENDING`/`CLAIMED`/`PUBLISHED`/`DISCARDED`，或并发 CAS 未命中           |  409 | `IAM_OUTBOX_EVENT_NOT_DEAD`          |
| 已用完 `manualReplayCount < manualReplayBudget + max-manual-replays` 的额度 |  409 | `IAM_OUTBOX_REPLAY_BUDGET_EXHAUSTED` |
| 该服务未装配数据源/Outbox 组件，或网关未放行路由                                          |  503 | `IAM_OUTBOX_ADMIN_UNAVAILABLE`       |

- **前端入口**：`系统管理 → Outbox 死信重投`（`system/outbox-events`）行操作「重投」，门禁 `outbox-event:replay`（`PageOperation.operationId` 即权限码，**不是** `btn-*` 形式的 controlId）；确认框会提示"若根因未修复，事件会再次进入 DEAD 并消耗一次人工重投预算"，409 时提示追加额度或放弃两条后续路径。
- **审计检索**：重投历史可由 `manual_replay_count`（次数）与 `last_error_code='MANUAL_REPLAY'`（最近一次动作）追溯；如需逐次明细，检索服务日志中的 `Outbox 人工重投` 记录。
- **注意**：重投返回 200 只代表"已重新入队"，不代表投递成功；结果验证必须回看列表与 relay 日志（见本节运维指引第 5 步）。

##### 14.2.5.2 追加额度端点契约（`POST /admin/v1/{auth|sharing}/outbox-events/{id}/budget-grant`）

> 三级阶梯的第 2 步：根因已修复但基础预算耗尽时使用。语义与双重上限见本节前文「追加额度语义」，此处补齐请求/响应、校验矩阵与前端入口。

- **请求**：`Content-Type: application/json`，body `{ "grantedReplays": number, "reason": string }`。`grantedReplays` 必须为正整数且不超过 `iam.outbox.admin.max-grant-per-request`（默认 `5`）；`reason` 必填、1..200 字符。

```bash
# ① auth 服务：追加 2 次额度（不清零既有 manual_replay_count，追加后仍需手动重投）
curl -s -i -X POST -H "Authorization: Bearer $TOKEN" \
  -H "X-Tenant-Id: $TENANT" -H "X-User-Id: $USER" \
  -H "Content-Type: application/json" \
  -d '{"grantedReplays":2,"reason":"下游 MQ 已恢复，消费者已升级到 schema v2"}' \
  "$AUTH_OUTBOX/$EVENT/budget-grant"

# ② sharing 服务：语义相同，仅路径前缀不同
curl -s -i -X POST -H "Authorization: Bearer $TOKEN" \
  -H "X-Tenant-Id: $TENANT" -H "X-User-Id: $USER" \
  -H "Content-Type: application/json" \
  -d '{"grantedReplays":2,"reason":"共享 ACL 投影消费者已恢复"}' \
  "$SHARING_OUTBOX/$EVENT/budget-grant"

# ③ 失败分支（命令不变，-i 已回显状态行与 code）
#    400 {"success":false,"code":"IAM_INVALID_REQUEST"}                  ← grantedReplays 非正/超单次上限，或 reason 为空/超长
#    409 {"success":false,"code":"IAM_OUTBOX_EVENT_NOT_DEAD"}            ← 事件不在 DEAD
#    409 {"success":false,"code":"IAM_OUTBOX_REPLAY_BUDGET_CAP_EXCEEDED"} ← 单事件累计追加额度已达上限
```

- **响应 `200`**：返回刷新后的事件快照，`manualReplayBudget` 已累加、`status` 仍为 `DEAD`、`lastErrorCode` 为 `MANUAL_REPLAY_BUDGET_GRANTED`。

```json
{
  "success": true,
  "code": "OK",
  "data": {
    "id": "9001",
    "eventId": "9101",
    "tenantId": "1001",
    "retryCount": 5,
    "manualReplayCount": 3,
    "manualReplayBudget": 2,
    "status": "DEAD",
    "eventType": "auth.session.created",
    "lastErrorCode": "MANUAL_REPLAY_BUDGET_GRANTED",
    "createdAt": "2026-12-12T00:00:00Z"
  },
  "traceId": "..."
}
```

- **校验矩阵与错误码**：

| 情形                                                                               | HTTP | `code`                                  |
| :------------------------------------------------------------------------------- | :--: | :-------------------------------------- |
| 追加成功                                                                             |  200 | `OK`                                    |
| ID 非正整数 / `grantedReplays` 非正 / 超 `max-grant-per-request` / `reason` 空白或超 200 字符 |  400 | `IAM_INVALID_REQUEST`                   |
| 缺少 `outbox-event:grant-budget` 权限                                                |  403 | 权限拒绝（统一安全层）                             |
| 委托上下文与 `X-Tenant-Id` 不一致                                                         |  403 | `IAM_TENANT_CONTEXT_MISMATCH`           |
| 事件不存在或不属于本租户                                                                     |  404 | `IAM_OUTBOX_EVENT_NOT_FOUND`            |
| 事件处于 `PENDING`/`CLAIMED`/`PUBLISHED`/`DISCARDED`，或并发 CAS 未命中                     |  409 | `IAM_OUTBOX_EVENT_NOT_DEAD`             |
| 追加后单事件累计额度将超过 `max-total-granted-budget`（默认 20）                                  |  409 | `IAM_OUTBOX_REPLAY_BUDGET_CAP_EXCEEDED` |
| 该服务未装配数据源/Outbox 组件，或网关未放行路由                                                     |  503 | `IAM_OUTBOX_ADMIN_UNAVAILABLE`          |

- **前端入口**：同一页面行操作「追加额度」，门禁 `outbox-event:grant-budget`；弹窗要求填写追加次数（1..5）与必填原因，并提示"不会清零重投次数、不会自动重投"。
- **审计检索**：日志 `WARN Outbox 人工重投额度追加成功 tenantId=… eventId=… granted=… reason=…`；库内 `manual_replay_budget` 与 `last_error_code='MANUAL_REPLAY_BUDGET_GRANTED'`。
- **注意**：追加额度是**非幂等**累加操作，重复提交会继续累加（受单事件累计上限保护）；达到 `max-total-granted-budget` 后只能转 §14.2.6 放弃并做业务补偿。

#### 14.2.6 Outbox 死信放弃端点契约（`POST /admin/v1/{auth|sharing}/outbox-events/{id}/discard`）

> 与 §14.2.5 的 `replay`、`budget-grant` 共同构成"重投 → 追加额度 → 放弃"三级阶梯。放弃是唯一能把 `DEAD` 迁出且**不删除数据**的终态路径，用于"重投已确定无法修复"的情形：追加额度达 `max-total-granted-budget` 仍反复失败、消费端结构不兼容且无法回退、或业务事实已通过离线手段补偿。**它不修复任何数据**，只是把不可达的投递意图显式终结，因此必须与业务侧补偿成对出现。

- **权限与租户**：`@RequirePermission(resource = "outbox-event", operation = "discard")`，与 `replay`/`grant-budget` 相互独立授予（建议仅授予值班运维主管）。租户一律取自可信委托上下文；`X-Tenant-Id` 与之不一致返回 `403 IAM_TENANT_CONTEXT_MISMATCH`；不存在与跨租户的 ID 统一返回 `404 IAM_OUTBOX_EVENT_NOT_FOUND`，不泄露事件是否存在。
- **请求**：

| 位置     | 字段              |  必填 | 约束                      | 说明                                |
| :----- | :-------------- | :-: | :---------------------- | :-------------------------------- |
| path   | `outboxEventId` |  是  | 正整数（十进制字符串）             | 非正整数 → `400 IAM_INVALID_REQUEST`  |
| header | `X-Tenant-Id`   |  条件 | 必须与委托上下文一致              | 仅本地开发/单测在无委托上下文时回退                |
| body   | `reason`        |  是  | `@NotBlank`，`1..200` 字符 | 必须写明"为什么无法重投"与"业务侧如何补偿"，落 WARN 日志 |

```bash
# ① auth 服务：放弃（终态 DISCARDED，不删行；reason 必须写明业务侧补偿方式）
curl -s -i -X POST -H "Authorization: Bearer $TOKEN" \
  -H "X-Tenant-Id: $TENANT" -H "X-User-Id: $USER" \
  -H "Content-Type: application/json" \
  -d '{"reason":"消费端已下线该事件类型，已用离线脚本补齐会话投影（批次 B-20261212）"}' \
  "$AUTH_OUTBOX/$EVENT/discard"

# ② sharing 服务：语义相同，仅路径前缀不同
curl -s -i -X POST -H "Authorization: Bearer $TOKEN" \
  -H "X-Tenant-Id: $TENANT" -H "X-User-Id: $USER" \
  -H "Content-Type: application/json" \
  -d '{"reason":"共享 ACL 事件类型已下线，已通过离线对账补齐授权快照"}' \
  "$SHARING_OUTBOX/$EVENT/discard"

# ③ 失败分支（命令不变，-i 已回显状态行与 code）
#    400 {"success":false,"code":"IAM_INVALID_REQUEST"}       ← ID 非正整数，或 reason 为空/超 200 字符
#    409 {"success":false,"code":"IAM_OUTBOX_EVENT_NOT_DEAD"} ← 事件不在 DEAD（含重复放弃、并发 CAS 未命中）
#    404 {"success":false,"code":"IAM_OUTBOX_EVENT_NOT_FOUND"}← ID 错误或不属于本租户
```

- **响应 `200`**：返回处置后重新读取的事件快照，`status` 已为 `DISCARDED`、`lastErrorCode` 为 `MANUAL_DISCARD`；`payload` 不返回。

```json
{
  "success": true,
  "code": "OK",
  "data": {
    "id": "9001",
    "eventId": "9101",
    "tenantId": "1001",
    "aggregateType": "SESSION",
    "aggregateId": "5001",
    "retryCount": 5,
    "manualReplayCount": 3,
    "manualReplayBudget": 20,
    "status": "DISCARDED",
    "eventType": "auth.session.created",
    "lastErrorCode": "MANUAL_DISCARD",
    "createdAt": "2026-12-12T00:00:00Z"
  },
  "traceId": "..."
}
```

- **SQL 语义**（单条 compare-and-set，不提供批量放弃）：

```sql
UPDATE sys_outbox_event
SET event_status = 'DISCARDED', next_retry_at = NULL, claim_owner = NULL,
    claim_until = NULL, last_error_code = 'MANUAL_DISCARD', version = version + 1
WHERE id = ? AND tenant_id = ? AND event_status = 'DEAD'
```

- `claim_owner`/`claim_until` 显式置空，满足 `ck_outbox_claim_pair`（非 `CLAIMED` 时二者必须为 `NULL`）。
- 不写 `published_at`，满足 `ck_outbox_published_at`（非 `PUBLISHED` 时必须为 `NULL`）。
- 不改 `retry_count`、`manual_replay_count`、`manual_replay_budget`，完整保留"relay 失败次数 + 人工干预次数"的现场。
- `ck_outbox_status` 已由迁移放开到含 `DISCARDED`（auth `V12__outbox_discarded_status.sql`、sharing `V9__outbox_discarded_status.sql`、authorization `V13__outbox_discarded_status.sql`，三库表达式逐字一致）。
- **校验矩阵与错误码**：

| 情形                                                           | HTTP | `code`                         |
| :----------------------------------------------------------- | :--: | :----------------------------- |
| 处置成功                                                         |  200 | `OK`                           |
| ID 非正整数 / `reason` 空白或超 200 字符                               |  400 | `IAM_INVALID_REQUEST`          |
| 缺少 `outbox-event:discard` 权限                                 |  403 | 权限拒绝（统一安全层）                    |
| 委托上下文与 `X-Tenant-Id` 不一致                                     |  403 | `IAM_TENANT_CONTEXT_MISMATCH`  |
| 事件不存在或不属于本租户                                                 |  404 | `IAM_OUTBOX_EVENT_NOT_FOUND`   |
| 事件处于 `PENDING`/`CLAIMED`/`PUBLISHED`/`DISCARDED`，或并发 CAS 未命中 |  409 | `IAM_OUTBOX_EVENT_NOT_DEAD`    |
| 该服务未装配数据源/Outbox 组件，或网关未放行路由                                 |  503 | `IAM_OUTBOX_ADMIN_UNAVAILABLE` |

- **幂等性**：终态迁移天然幂等——首次成功后再调用，事件已非 `DEAD`，返回 `409 IAM_OUTBOX_EVENT_NOT_DEAD`（与重投、追加额度同一口径），不产生副作用；`DISCARDED` 事件不会被 relay 重新扫描，也不会回到列表。
- **可观测与审计**：
  - 服务日志：`WARN Outbox 死信事件已放弃 tenantId=… eventId=… reason=…`（`OutboxAdminController`）。
  - 库内留痕：`event_status='DISCARDED'`、`last_error_code='MANUAL_DISCARD'`、`version` 自增，其余字段原样保留。
  - 事后检索（服务自有库，只读；管理端列表只返回 `DEAD`，`DISCARDED` 不在列表内）：
    `SELECT id, tenant_id, event_type, aggregate_type, aggregate_id, retry_count, manual_replay_count, manual_replay_budget, last_error_code, created_at FROM sys_outbox_event WHERE event_status = 'DISCARDED' ORDER BY created_at DESC;`
  - 容量：`ScheduledOutboxCleanupTask` 只清理 `PUBLISHED` 且超过保留期的记录，`DISCARDED` **不自动删除**（人工操作频次极低），由运维按归档策略处理；接口不提供删除能力。
- **前端入口**：`系统管理 → Outbox 死信重投`（`system/outbox-events`，按「来源」切换 auth/sharing）行操作「放弃」，门禁 `outbox-event:discard`；弹窗强制填写原因，红色警示"不删除记录、必须在业务侧补偿"。重投返回 409 时提示语引导"先追加额度，确认无法修复再放弃"。
- **与 `budget-grant` 的取舍**：先判"根因能否修复"——能修则 `grant-budget` 后重投；不能修（消费端已下线、结构不可回退、已离线补偿）才 `discard`。二者不可互相替代：`grant-budget` 只延长重投窗口、不改变终态可达性；`discard` 不可逆，是终点。

> [🔝 回到目录索引](#目录索引)

***

### 14.3 分布式调度中心 (iam-job-service) 定时任务全量清单

调度分两层，**cron 不作为代码常量**：

- **`iam-job-service` 调度层**：`ScheduledJobDispatcher` 以 fixedDelay `iam.job.scheduler.poll-interval-ms`（默认 60s）轮询 `iam_job_definition`，按库表 `cron_expression` 触发对应 `JobExecutor`；作业启停与周期变更属数据面配置，不改代码。
- **各微服务内建调度层**：无独立调度中心依赖的清理/对账任务以 `@Scheduled(fixedDelayString=...)` 内建，间隔由配置项控制。

#### 14.3.1 库表驱动的作业（`iam_job_definition` 初始化数据）

| `job_code`                   | 默认 `cron_expression` | 执行器                                   | 核心治理职责                               |
| :--------------------------- | :------------------- | :------------------------------------ | :----------------------------------- |
| `SHARE_EXPIRATION_RECONCILE` | `0 0/5 * * * ?`      | `ShareExpirationReconcileJobExecutor` | 对齐已过期资源分享与槽位状态，推进 `projection_epoch` |
| `ORPHAN_SESSION_RECONCILE`   | `0 0/10 * * * ?`     | `OrphanSessionReconcileJobExecutor`   | 回收超时未完成的登录交付凭据与孤儿会话                  |
| `STORAGE_QUOTA_AUDIT`        | `0 0 2 * * ?`        | `StorageQuotaAuditJobExecutor`        | 比对物理 S3 占用与逻辑配额并校准                   |

#### 14.3.2 服务内建 `@Scheduled` 任务

| 所属模块                                      | 任务类                                         | 触发方式与默认间隔                                                                                                        | 核心治理职责                                                 |
| :---------------------------------------- | :------------------------------------------ | :--------------------------------------------------------------------------------------------------------------- | :----------------------------------------------------- |
| `iam-audit-service`                       | `AuditColdArchiveJob`                       | cron `iam.audit.archive.sweep.cron`（默认 `0 0 3 * * ?`），仅 `sweep.enabled=true` 装配                                  | 导出超保留期审计数据为 Parquet（GZIP）转储 RustFS（见 §14.2.2）          |
| `iam-audit-service`                       | `DeadLetterQueueDepthMetrics#poll`          | fixedDelay `iam.mq.dead-letter.depth-poll-interval`（默认 30s），仅 `iam.mq.enabled` + `iam.mq.dead-letter.enabled` 装配 | 轮询各死信队列深度写入 `iam.mq.dlq.depth` gauge 并越阈值告警（见 §14.2.4） |
| `iam-audit-service`                       | `ScheduledDeadLetterCleanupTask`            | cron `iam.mq.dead-letter.cleanup-cron`（默认 `0 30 2 * * ?`）                                                        | 清理超保留期的已处置死信台账记录，`PENDING` 永不清理                        |
| `iam-auth-service`                        | `ScheduledOrphanLoginSessionReconciler`     | fixedDelay `iam.auth.session-issuance.orphan-reconciliation-poll-delay`（默认 10s）                                  | 回收未确认登录交付/孤儿会话                                         |
| `iam-auth-service`                        | `ScheduledAuthHistoryCleanupTask`           | fixedDelay 默认 6h                                                                                                 | 清理过期认证历史                                               |
| `iam-auth-service`                        | `ScheduledWebAuthnChallengeCleanupTask`     | fixedDelay 默认 15m                                                                                                | 清理过期 WebAuthn 挑战                                       |
| `iam-authorization-service`               | `ScheduledAuthorizationArtifactCleanupTask` | fixedDelay 默认 15m                                                                                                | 清理过期授权计算产物/解释缓存                                        |
| `iam-file-service`                        | `ScheduledFileScanPoller`                   | fixedDelay 默认 5s                                                                                                 | 拉取病毒/DLP 扫描结果并推进文件状态                                   |
| `iam-file-service`                        | `ScheduledUploadSessionReaper`              | fixedDelay 默认 60s                                                                                                | 回收僵死分片上传会话                                             |
| `iam-file-service`                        | `ScheduledPurgeReconciler`                  | fixedDelay 默认 10m                                                                                                | 执行软删文件的物理清理                                            |
| `iam-file-service`                        | `ScheduledQuotaReconciler`                  | fixedDelay 默认 5m                                                                                                 | 校准租户逻辑配额                                               |
| `iam-workflow-service`                    | `WorkflowConfiguration#pollAndDispatch`     | fixedDelay 默认 5s                                                                                                 | 派发工作流回调 Outbox                                         |
| `iam-workflow-service`                    | `NativeTaskTimeoutScanner`                  | fixedDelay 默认 30s                                                                                                | 扫描原生审批任务超时并催办                                          |
| `iam-workflow-service`                    | `ScheduledWorkflowOutboxCleanupTask`        | fixedDelay 默认 1h                                                                                                 | 清理已发送工作流回调                                             |
| `iam-job-service`                         | `ScheduledJobDispatcher`                    | fixedDelay 默认 60s                                                                                                | 轮询作业定义并按 cron 触发                                       |
| `iam-job-service`                         | `ScheduledJobExecutionCleanupTask`          | fixedDelay 默认 6h                                                                                                 | 清理过期作业执行日志                                             |
| `iam-outbox-spring-boot-starter`（各服务）     | `ScheduledOutboxRelay`                      | fixedDelay 默认 1s                                                                                                 | Outbox 事件中继投递                                          |
| `iam-outbox-spring-boot-starter`（各服务）     | `ScheduledOutboxCleanupTask`                | fixedDelay 默认 1h                                                                                                 | 清理已投递 Outbox 记录                                        |
| `iam-idempotent-spring-boot-starter`（各服务） | `ScheduledIdempotencyCleanupTask`           | fixedDelay 默认 15m                                                                                                | 清理过期幂等记录                                               |

> 新增或调整定时任务须同步更新本节；`iam-job-service` 的周期变更只需改 `iam_job_definition.cron_expression`（或作业管理端点），无需改 spec 的 cron 列。

***

### 14.4 生产 SLO 指标体系与容量规划

#### 核心 SLO 体系

- **网关验签与拦截延迟**：P99 ≤ 5 ms。
- **决策引擎单次决策延迟**：P99 ≤ 10 ms（基于本地 Caffeine + Redis 多级缓存）。
- **可用性目标（SLO）**：核心认证鉴权流水线保障 ≥ 99.99% 高可用。

#### Prometheus 监控度量指标清单

实现以 Micrometer 命名（点分）注册，Prometheus 端点按 OpenMetrics 规则渲染为下划线并追加 `_total` 后缀（如 `iam.pep.decisions` → `iam_pep_decisions_total`）。

| 实现指标名（Micrometer）                 | 渲染名（Prometheus）                          | 类型与标签                                | 说明                                              |
| :-------------------------------- | :--------------------------------------- | :----------------------------------- | :---------------------------------------------- |
| `http.server.requests`（Spring 内建） | `http_server_requests_seconds_*`         | Timer，`service/method/status/uri`    | HTTP 请求量与耗时分布；各服务与网关均开启 `percentiles-histogram` |
| `iam.pep.decisions`               | `iam_pep_decisions_total`                | Counter，`resource/operation/outcome` | 服务端 PEP 授权拦截结论                                  |
| `iam.pep.decision.duration`       | `iam_pep_decision_duration_seconds_*`    | Timer，`resource/operation/outcome`   | PEP 单次决策耗时（对应 P99 ≤ 10 ms 目标）                   |
| `iam.pdp.decisions`               | `iam_pdp_decisions_total`                | Counter，`decision/reason`            | 授权决策引擎 ALLOW/DENY 计数                            |
| `iam.pdp.decision.duration`       | `iam_pdp_decision_duration_seconds_*`    | Timer                                | PDP 引擎计算耗时                                      |
| `iam.auth.login.attempts`         | `iam_auth_login_attempts_total`          | Counter，`outcome`                    | 认证登录成功/失败计数                                     |
| `iam.auth.refresh.attempts`       | `iam_auth_refresh_attempts_total`        | Counter，`outcome`                    | 刷新令牌轮换尝试计数                                      |
| `iam.outbox.claimed`              | `iam_outbox_claimed_total`               | Counter                              | Outbox 认领条数                                     |
| `iam.outbox.delivery`             | `iam_outbox_delivery_total`              | Counter，`outcome`                    | Outbox 投递结果分布                                   |
| `iam.outbox.delivery.duration`    | `iam_outbox_delivery_duration_seconds_*` | Timer，`outcome`                      | Outbox 单批投递耗时                                   |

> 尚未实现：`iam_outbox_pending_count`（积压 gauge）与 `iam_file_upload_bytes_total`（租户上传吞吐）。SLO 阈值（P99 ≤ 5 ms / 10 ms、99.99%）目前没有配套的 Prometheus 抓取与告警规则编排（`deploy/` 下无 prometheus/alertmanager 清单），如需闭环须另行补齐。

***

### 14.5 基础中间件 Docker Compose 运行时部署规格与编排架构

为了支撑企业级 IAM 微服务集群本地联调、CI/CD 自动化集成测试与基准运行时验证，系统在 `deploy/` 目录下提供了生产对齐的一键式基础中间件 Docker Compose 编排拓扑与运维脚本集：

#### 核心编排服务与端口映射清单

| 容器服务名              | 镜像版本                                      | 宿主机/容器端口                                                                                        | 核心职能与持久化卷                                                                 | 健康检查 / 依赖关系                                                                       |
| :----------------- | :---------------------------------------- | :---------------------------------------------------------------------------------------------- | :------------------------------------------------------------------------ | :-------------------------------------------------------------------------------- |
| **`mysql`**        | `mysql:8.4`                               | `127.0.0.1:${MYSQL_PORT:-3306}:3306`                                                            | 预初始化 9 个微服务物理库及 `nacos_config`、`seata` 库，挂载 `mysql_data`                  | `mysqladmin ping`，`interval: 5s`                                                  |
| **`redis`**        | `redis:7-alpine`                          | `127.0.0.1:${REDIS_PORT:-6379}:6379`                                                            | 会话版本栅栏、L2 决策缓存与防重放锁，AOF 挂载 `redis_data`                                   | `redis-cli ping`，`interval: 5s`                                                   |
| **`rabbitmq`**     | `rabbitmq:3.13-management-alpine`         | `127.0.0.1:${RABBITMQ_PORT:-5672}:5672`<br>`127.0.0.1:${RABBITMQ_MANAGEMENT_PORT:-15672}:15672` | 领域事件总线 `iam.domain.events` 异步广播，挂载 `rabbitmq_data`                        | `rabbitmq-diagnostics check_running`                                              |
| **`rustfs`**       | `${RUSTFS_IMAGE:-rustfs/rustfs:latest}`   | `127.0.0.1:${RUSTFS_PORT:-9000}:9000`<br>`127.0.0.1:${RUSTFS_CONSOLE_PORT:-9001}:9001`          | S3 兼容对象存储：大文件分片暂存与审计 Parquet 冷存储，挂载 `rustfs_data`                         | `curl -fsS http://127.0.0.1:9000/health`，`interval: 5s`                           |
| **`rustfs-init`**  | `${AWS_CLI_IMAGE:-amazon/aws-cli:2.22.0}` | *(无外部端口)*                                                                                       | 自动初始化 `iam-files` 与 `iam-audit-cold-archive` 存储桶（免依赖已受限的 `minio/mc` 外部镜像） | `depends_on: rustfs (condition: service_healthy)`                                 |
| **`nacos`**        | `nacos/nacos-server:v2.3.2`               | `127.0.0.1:${NACOS_PORT:-8848}:8848`<br>`127.0.0.1:${NACOS_GRPC_PORT:-9848}:9848`               | 单机模式配置与服务发现中心（`NACOS_AUTH_ENABLE=true`），数据卷 `nacos_data`                  | `curl -f http://localhost:8848/nacos/v1/console/health/readiness`，`interval: 15s` |
| **`seata-server`** | `seataio/seata-server:1.7.0`              | `127.0.0.1:${SEATA_PORT:-8091}:8091`<br>`127.0.0.1:${SEATA_CONSOLE_PORT:-7091}:7091`            | 分布式事务协调器（TC），`STORE_MODE=file` + `seata_data` 会话卷                         | `curl -sf http://127.0.0.1:7091/`，`interval: 15s`                                 |

> 除容器间互联所需的内部端口外，所有宿主机映射一律绑定 `127.0.0.1`，禁止 `0.0.0.0` 直连暴露（DEF-047）；生产部署须使用独立 overlay 覆盖文件而非放宽默认绑定。

#### 微服务多库隔离与 Flyway 协同规格

MySQL 容器通过 `deploy/mysql/init/01-init-databases.sql` 在首次启动时自动创建以下 9 个完全隔离的微服务物理库，以及 `nacos_config` 与 `seata` 两个中间件库：

- `iam_auth`: 认证会话、密码凭据与授权码；
- `iam_identity`: 用户账户、租户主体与档案拓展；
- `iam_organization`: 部门树状架构、岗位职位与用户归属；
- `iam_authorization`: RBAC 角色、功能权限、ABAC 规则与数据范围过滤模型；
- `iam_sharing`: 协同共享 ACL 策略与时间窗口委托；
- `iam_file`: 文件元数据、断点分片索引与对象存储配额；
- `iam_audit`: 统一不可变审计日志、安全告警事件与合规流水；
- `iam_job`: 分布式调度触发器与任务执行心跳日志；
- `iam_workflow`: 工作流模型、实例、任务与会签/回调状态。

各微服务启动时由内置的 Flyway 引擎自动拉取并执行 `src/main/resources/db/migration/V<N>__*.sql` 脚本，完成零人工干预的平滑演进与幂等升级。

#### 一键运维脚本套件

运维工具集中存放于 `deploy/scripts/`，采用 PowerShell 编写，支持本地及 CI 流水线调度：

- `deploy/scripts/start-infra.ps1`：环境预检、检测 Docker 守护进程，并在前台按健康依赖关系启动全量基础中间件；
- `deploy/scripts/stop-infra.ps1`：安全平飞终止容器集群，支持 `-RemoveVolumes` 标志位完成重置清库；
- `deploy/scripts/check-infra.ps1`：逐一探测各中间件 TCP 端口连通性及 HTTP 健康检查端点状态。

> [🔝 回到目录索引](#目录索引)

***

## 第十五部分 架构裁决台账与开放决策寄存器 (Architecture Decisions Register and Gates)

### 15.1 D-1 至 D-25 架构裁决全面拆解与执行标准

| 裁决编号     | 核心决策内容                | 权威执行标准与禁止项                                                    |
| :------- | :-------------------- | :------------------------------------------------------------ |
| **D-1**  | 租户编码字符集规范             | 必须小写字母开头，支持小写字母、数字与中划线，3-64 位（正则：`^[a-z][a-z0-9-]{2,63}$`）。   |
| **D-2**  | 64 位雪花算法 ID 传输防截断     | JSON 序列化一律转十进制字符串，数值字段显式保留 `@NumericLong`。杜绝前端 JS 截断。         |
| **D-3**  | 认证密码学标准               | 强制 Argon2id 哈希，拒绝明文或不可逆的旧算法（如 MD5/SHA1）。                      |
| **D-4**  | 令牌签名算法                | 统一 ECDSA ES256，通过标准 HTTPS JWKS 终端对外暴露公钥。                      |
| **D-5**  | Refresh Token 安全边界    | 仅允许存在于 HttpOnly Secure Strict Cookie，禁止返回给前端 JS 读取。           |
| **D-6**  | 网关签名委托头               | 网关将已验签的主体身份签名后注入内部头，下游服务直接互信。                                 |
| **D-7**  | 授权决策失败默认闭合            | 发生依赖中断或版本落后时，一律判定为 DENY 或返回 503，严禁降级放行。                       |
| **D-8**  | 数据范围 SQL 编译防注入        | 谓词生成强制使用 AST 参数化绑定，严禁使用原生字符串拼接。                               |
| **D-9**  | 脱敏掩码丢失防泄密             | 脱敏策略异常或缺失时，强制回退为全局全掩码 `"***"`。                                |
| **D-10** | 大文件上传架构               | 前端 Web Worker 增量哈希秒传 + 分片 Presigned PUT 直传 S3 兼容对象存储（RustFS）。 |
| **D-11** | 文件安全扫描状态机             | 上传合并后必须置为 SCAN\_PENDING，扫描通过后方可开放下载。                          |
| **D-12** | 跨服务投影纪元单调围栏           | 共享 ACL 引入单调递增 Epoch，防止分布式网络乱序脏读。                              |
| **D-13** | 事务性 Outbox 事件广播       | 业务写与事件记录在同本地事务提交，防双写不一致。                                      |
| **D-14** | 登录交付确认与孤儿会话回收         | 客户端须发送确认包，未确认会话由 Job 定时回收。                                    |
| **D-15** | 修改密码会话版本推进            | 用户改密或停用时，原子递增版本号，秒级踢出全端旧 Token。                               |
| **D-16** | Redis Lua 原子幂等状态机     | 引入加锁与完成两阶段 Lua 脚本，支持防重放与结果缓存。                                 |
| **D-17** | 外部密钥管理服务 (KMS) 抽象     | 提供标准 KeyProvider 接口，支持对接外部 HSM/KMS 或本地密钥。                     |
| **D-18** | S3 兼容存储物理擦除适配器        | 文件过期删除调用标准物理擦除，保障合规与不可恢复。                                     |
| **D-19** | 共享目标直读展开              | 支持直接向 ROLE 与 TEAM\_ROLE 分享，授权引擎执行动态扁平化。                       |
| **D-20** | Seata 跨库事务与撤销协同       | 分布式撤销场景集成 Seata 事务管理器与本地补偿机制。                                 |
| **D-21** | 服务端驱动前端导航 Schema      | 前端导航栏通过 `/admin/v1/navigation/schema` 动态下发并渲染。                |
| **D-22** | 分布式调度服务独立设防           | 独立 `iam-job-service` 避免在业务微服务节点上竞争资源。                         |
| **D-23** | 页面与字段元数据驱动 (SPEC 20)  | 按钮级别 `operations` 与字段 `columns` 由服务端元数据下发。                    |
| **D-24** | 调度中心租户配额巡检            | Job 服务支持多租户维度的定期容量审计与过期资源清理。                                  |
| **D-25** | 全量持久化纯 MyBatis XML 规范 | 生产代码杜绝一切注解 SQL 与 JdbcTemplate，100% 采用 XML Mapper。             |

***

### 15.2 DEC-001 至 DEC-014 生产准入清单与 Fail-Closed 默认安全值

| 决策编号      | 领域模块             | 生产准入条件与 Fail-Closed 安全默认值                           |
| :-------- | :--------------- | :-------------------------------------------------- |
| `DEC-001` | 密码加密参数           | 未接入外部定制时，强制使用 Argon2id (Memory 64MB, Iterations 3)。 |
| `DEC-002` | JWKS 轮转周期        | 密钥默认 90 天自动轮转，旧公钥保留 7 天宽限期。                         |
| `DEC-003` | 委托头签名算法          | 默认采用本地对称 HmacSHA256 签名，生产可配置为非对称签名。                 |
| `DEC-004` | 登录重试限流           | 单 IP/账号 1 分钟内连续失败 5 次，锁定 15 分钟并触发验证码。               |
| `DEC-005` | 会话最大并发数          | 单用户默认最大允许 5 个并发活跃会话，超出后挤退最早登录设备。                    |
| `DEC-006` | 权限缓存最大容量         | 本地 Caffeine 最大保留 50,000 条条目，TTL 设定为 60 秒。           |
| `DEC-007` | 数据范围超时阈值         | SQL 谓词编译解析超时上限 200ms，超时直接拒绝查询。                      |
| `DEC-008` | 字段脱敏回退策略         | 文本格式异常一律全掩码为 `"***"`，绝不输出源字符串。                      |
| `DEC-009` | 分片上传时效           | 分片上传会话有效期 24 小时，超时后未合并碎片由清理 Job 回收。                 |
| `DEC-010` | 扫描检毒超时           | 扫描超过 300 秒判定为 `SCAN_FAILED`，Fail-Closed 保持锁定状态。     |
| `DEC-011` | 幂等锁默认租约          | 并发请求租约锁超时上限 30 秒，结果缓存保留时长 24 小时。                    |
| `DEC-012` | Outbox 投递重试      | 连续失败重试最大 5 次，失败后进入死信告警队列人工介入。                       |
| `DEC-013` | 审计冷存储分界          | 生产日志活跃期 90 天，超过 90 天必须归档转移至冷存储。                     |
| `DEC-014` | Condition DSL 限制 | 深度 ≤ 8、Token ≤ 64、长度 ≤ 1024，超出直接抛错阻断。               |

***

> **纲领声明**：本规范集（`spec.md`）整合重构了系统规划中的 47 项子规范、25 项架构裁决与 14 项生产准入清单，为 `iam` 平台的全生命周期交付与演进确立了权威基线。

> [🔝 回到目录索引](#目录索引)
