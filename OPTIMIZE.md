# OPTIMIZE.md — 分库分表与文件管理架构、业务及产品深度评审与优化蓝图

> **评审视角**：高级架构师（Architecture & Scalability） × 高级业务分析师（Domain & Business Analysis） × 高级产品经理（Product & UX）  
> **评审对象**：当前多租户 IAM 平台中的 **数据库分库分表体系（`iam-common-sharding` 及各业务服务落地）** 与 **文件管理体系（`iam-file-service`、`iam-gateway`、`iam-sharing-service` 联动及 `iam-admin-ui` 文件工作台）**  
> **证据基线**：基于仓库现有源码、Flyway DDL、MyBatis XML Mapper、Spring 配置与前端代码逐行核验，所有缺陷均附精确代码定位与可落地重构方案。

---

## 1. 总体评价与成熟度诊断

### 1.1 客观肯定：既有设计的工程亮点

在指出不足之前，当前设计在工程自律和基础框架层已具备若干值得保留的优势：

- **分库分表侧**：
  - **透明开关与零侵入单库态**：[`IamShardingAutoConfiguration.java`](file:///d:/release/iam/backend/iam-framework/iam-common-sharding/src/main/java/cc/ivera/iam/sharding/IamShardingAutoConfiguration.java#L30-L66) 默认 `iam.sharding.enabled=false`，单库研发与测试成本极低。
  - **物理元数据驱动 + Fail-Closed 拓扑校验**：[`ShardTopologyInspector.java`](file:///d:/release/iam/backend/iam-framework/iam-common-sharding/src/main/java/cc/ivera/iam/sharding/ShardTopologyInspector.java#L21-L33) 与 [`ShardTopologyValidator.java`](file:///d:/release/iam/backend/iam-framework/iam-common-sharding/src/main/java/cc/ivera/iam/sharding/ShardTopologyValidator.java) 拒绝未登记的无 `tenant_id` 表启动，避免隐式路由错乱。
  - **放弃重型 XA/Seata、坚持 `LOCAL` 单分片事务 + Outbox**：与 [`TenantPredicateFence.java`](file:///d:/release/iam/backend/iam-test-support/src/main/java/cc/ivera/iam/testsupport/tenant/TenantPredicateFence.java) 静态门禁方向正确。
- **文件管理侧**：
  - **S3/RustFS 预签名直传架构方向正确**：文件流绕开应用网关与 JVM 堆内存，服务端统一生成安全 `objectKey` 防止路径穿越。
  - **历史安全补丁意识清晰**：已通过 `DEF-150/152/154/156` 补齐了所有者范围秒传校验、孤儿对象宽限期与 Stale Purging 续跑状态机；前端已使用 Web Worker 流式增量计算大文件 SHA-256（[`sha256.worker.ts`](file:///d:/release/iam/frontend/iam-admin-ui/src/features/file-management/workers/sha256.worker.ts#L47-L68)）。

### 1.2 核心定性结论与成熟度矩阵

尽管基础骨架成形，但**两大模块均处于“概念验证（PoC）/ 受限演示态”，距离真正开启生产多租户分片与企业级文件管理上线仍有致命阻断点**：

1. **分库分表设计定性**：在 `iam.sharding.enabled=true` 真实开启后，**存在数学级 100% 数据倾斜（全落 `ds0`）以及多个核心服务的运行期直接报错/静默误删风险**；同时“只分库不分表 + 静态取模锁定”无法满足 B2B SaaS 头部大客户隔离、海量日志归档与合规数据驻留诉求。
2. **文件管理设计定性**：**真实端到端直传链路存在 100% 触发 `409` 的乐观锁断链 Bug**；对外宣称的“单文件 50 GiB”在网关超时、同步回拉验哈希、固定 5 MiB 分片突破 10,000 片上限等维度全面自相矛盾；安全层缺少文件级鉴权与真实内容扫描/DLP/配额初始化；业务与产品层缺失文件夹目录、版本管理、回收站、跨刷新续传与可用列表筛选。

| 评估维度 | 分库分表设计现状 | 文件管理设计现状 | 两域交叉现状（分片 × 文件） |
| :--- | :---: | :---: | :---: |
| **生产可用性（能否直接上线）** | **不可上线（P0 阻断）** | **不可上线（P0 阻断）** | **高危冲突（存在误删活跃文件风险）** |
| **扩展性与性能** | 差（2 幂次全落 `ds0`、无分表/读写分离） | 差（同步重下验哈希、串行分片、15s/45s 超时） | 差（`ds0` 全局表成为单点写热点） |
| **数据安全与隔离** | 中（`LOCAL` 事务被跨分片写破坏） | 弱（缺文件级越权校验、配额静默放行、假安全扫描） | 弱（跨租户物理去重违背合规隔离） |
| **B2B 业务闭环** | 弱（无大客户独享库/数据驻留/弹性迁移） | 弱（无目录树、版本、回收站、配额/法务保留管理） | 弱（无法按租户独立退服或迁移） |
| **产品与运维体验** | 缺失（无拓扑监控/热力图/迁库工作台） | 差（日期筛全空、硬截断 50 条、强制填技术字段） | 缺失（无孤儿对象跨分片审计视图） |

### 1.3 问题优先级总览

- **P0 生产阻断级（7 项）**：`OPT-SHARD-01`、`OPT-SHARD-02`、`OPT-SHARD-03`、`OPT-FILE-01`、`OPT-FILE-02`、`OPT-FILE-03`、`OPT-CROSS-01`
- **P1 架构与业务高危级（11 项）**：`OPT-SHARD-04`、`OPT-SHARD-05`、`OPT-SHARD-06`、`OPT-SHARD-07`、`OPT-SHARD-08`、`OPT-FILE-04`、`OPT-FILE-05`、`OPT-FILE-06`、`OPT-FILE-07`、`OPT-FILE-08`、`OPT-FILE-10`、`OPT-FILE-11`
- **P2 企业级演进与体验优化（6 项）**：`OPT-SHARD-09`、`OPT-SHARD-10`、`OPT-FILE-09`、`OPT-FILE-12`、`OPT-FILE-13`、`OPT-FILE-14`

---

## 2. 第一部分：分库分表设计深度评审（Sharding）

### 2.1 高级架构师视角：路由、拓扑、事务与运维硬伤

#### `OPT-SHARD-01` [P0 阻断] Snowflake ID 低 12 位常态归零 + `tenant_id mod N`，导致 2 的幂次分片下近 100% 生产租户全落 `ds0`

- **代码证据**：
  - 租户创建使用 Snowflake 有序正数 ID：[`TenantBootstrapUseCase.java`](file:///d:/release/iam/backend/iam-identity-service/src/main/java/cc/ivera/iam/identity/application/service/TenantBootstrapUseCase.java#L91) 调用 `idGenerator.nextId()`，底层绑定 [`IdentityPersistenceConfiguration.java`](file:///d:/release/iam/backend/iam-identity-service/src/main/java/cc/ivera/iam/identity/infrastructure/config/IdentityPersistenceConfiguration.java#L57-L61) 的 `TimeOrderedPositiveIdGenerator`。
  - ID 位结构在 [`TimeOrderedIdSequence.java`](file:///d:/release/iam/backend/iam-framework/iam-common-core/src/main/java/cc/ivera/iam/common/core/id/TimeOrderedIdSequence.java#L64-L68) 与 [`L87-L92`](file:///d:/release/iam/backend/iam-framework/iam-common-core/src/main/java/cc/ivera/iam/common/core/id/TimeOrderedIdSequence.java#L87-L92) 中定义为：
    $$\text{id} = (\text{elapsed} \ll 22) \mid (\text{nodeId} \ll 12) \mid \text{sequenceNo}$$
    且每次进入新的毫秒，`sequence` 严格重置为 `0`。
  - 分片路由算法 [`TenantHashShardingAlgorithm.java`](file:///d:/release/iam/backend/iam-framework/iam-common-sharding/src/main/java/cc/ivera/iam/sharding/TenantHashShardingAlgorithm.java#L75-L77) 直接执行纯取模：`toBigInteger(tenantId).mod(BigInteger.valueOf(shardCount))`。
  - 全仓 8 个开启分片预置的服务均默认配置 `ds0`、`ds1`（$N = 2 = 2^1$），例如 [`iam-identity-service/application.yml`](file:///d:/release/iam/backend/iam-identity-service/src/main/resources/application.yml#L39-L49)、[`iam-file-service/application.yml`](file:///d:/release/iam/backend/iam-file-service/src/main/resources/application.yml#L64-L74)。
  - 单元测试 [`TenantShardRoutingH2Test.java`](file:///d:/release/iam/backend/iam-framework/iam-common-sharding/src/test/java/cc/ivera/iam/sharding/TenantShardRoutingH2Test.java#L57-L60) 使用手工连续数字 `100, 101, 102, 103` 验证路由，完全掩盖了真实生产 ID 的位分布特征。
- **根因与风险**：
  - 租户创建属于极低频操作（绝少在同一毫秒内并发创建两个租户），因此 99.99% 情况下 `sequenceNo == 0`，生成的 `tenantId` 必然是 $4096$（$2^{12}$）的整数倍。
  - 当物理分片数 $N \in \{2, 4, 8, 16, 32, \dots, 4096\}$（业内最标准的 2 的幂次规划，包括本项目默认的 `N=2`）时，恒有：
    $$\text{tenantId} \bmod N \equiv 0$$
  - **直接后果**：生产环境扩容 2、4、8、16 个分片库后，**几乎 100% 的租户数据全部涌入 `ds0`**，其余分片永久空转，分库分表彻底失效且极其隐蔽！
- **优化方案**：
  1. **短期止血**：严禁直接对原始 Snowflake `tenantId` 取模；在 `TenantHashShardingAlgorithm` 中引入**确定性 64 位雪崩混合哈希**（如 SplitMix64 / MurmurHash3 64-bit finalizer）后再映射到逻辑槽位（例如 1024/4096 个虚拟槽位），并补充使用真实 `TimeOrderedPositiveIdGenerator` 连续跨毫秒生成 10,000 个租户的分布卡方检验单元测试（要求各分片偏差 < 3%）。
  2. **长期根治**：升级为**逻辑槽位 + 有版本租户放置目录（Tenant Placement Directory）**（详见 `OPT-SHARD-08`），使分片落点与 `tenantId` 算术公式彻底解耦。

---

#### `OPT-SHARD-02` [P0 阻断] 隐式跨库表、跨库 SQL 视图与全局表跨分片 JOIN，开启分片后核心业务直接崩溃或误删数据

- **代码证据**：
  1. **`iam-authorization-service` 隐式跨库直读 3 张异构服务表**：
     - [`AuthorizationPolicyMapper.xml`](file:///d:/release/iam/backend/iam-authorization-service/src/main/resources/mapper/AuthorizationPolicyMapper.xml#L44-L50) 与 [`L66-L70`](file:///d:/release/iam/backend/iam-authorization-service/src/main/resources/mapper/AuthorizationPolicyMapper.xml#L66-L70)、[`ShareAclProjectionMapper.xml`](file:///d:/release/iam/backend/iam-authorization-service/src/main/resources/mapper/ShareAclProjectionMapper.xml#L25-L45) 直接 `FROM/JOIN iam_user_role`、`iam_role`、`iam_team_member_role`，但 `iam-authorization-service` 自身的 Flyway 迁移中并不存在这 3 张表（分别归属 `iam-identity-service` 与 `iam-organization-service`）。
     - 一旦开启独立物理分片库 `iam_authorization_0/1`，核心鉴权与分享投影 SQL 将立即抛出 `Table doesn't exist` 导致全站鉴权不可用。
  2. **`iam-auth-service` 硬编码跨库 SQL 视图被拓扑巡检盲区绕过**：
     - [`V6__identity_read_views.sql`](file:///d:/release/iam/backend/iam-auth-service/src/main/resources/db/migration/V6__identity_read_views.sql#L1-L4) 在认证库中创建视图 `CREATE OR REPLACE VIEW iam_tenant/iam_user/iam_user_identity AS SELECT * FROM iam_identity.*`。
     - [`ShardTopologyInspector.java`](file:///d:/release/iam/backend/iam-framework/iam-common-sharding/src/main/java/cc/ivera/iam/sharding/ShardTopologyInspector.java#L48) 仅扫描 `new String[] {"TABLE"}`，完全忽略 `VIEW`。因此 ShardingSphere 既未为这 3 个视图配置分片规则，且一旦 `iam-identity-service` 开启分片拆为 `iam_identity_0/1` 或部署在独立数据库实例上，登录查询 [`AuthPersistenceMapper.xml`](file:///d:/release/iam/backend/iam-auth-service/src/main/resources/mapper/AuthPersistenceMapper.xml#L18-L32) 将直接崩溃！
  3. **`iam-file-service` 全局表（`ds0`）与分片表（`ds0..dsN-1`）跨库 JOIN**：
     - [`FilePersistenceMapper.xml`](file:///d:/release/iam/backend/iam-file-service/src/main/resources/mapper/FilePersistenceMapper.xml#L40-L51)（`findPurgeCandidates`）、[`L80-L91`](file:///d:/release/iam/backend/iam-file-service/src/main/resources/mapper/FilePersistenceMapper.xml#L80-L91)（`selectOrphanObjects`）、[`L95-L104`](file:///d:/release/iam/backend/iam-file-service/src/main/resources/mapper/FilePersistenceMapper.xml#L95-L104)（`selectStalePurgingFiles`）均执行 `iam_file`（分片表）与 `iam_file_object`（全局 SingleTable，仅存于 `ds0`）的跨库 `JOIN`/`LEFT JOIN`。
     - [`ShardingRuleBuilder.java`](file:///d:/release/iam/backend/iam-framework/iam-common-sharding/src/main/java/cc/ivera/iam/sharding/ShardingRuleBuilder.java#L28-L36) 未启用 `SQLFederationRuleConfiguration`（ShardingSphere 5.5 默认关闭）。开启分片后，轻则抛出跨库 JOIN 异常，重则 `selectOrphanObjects` 仅扫描 `ds0.iam_file` 判断 `f.id IS NULL`，**从而将 `ds1` 上活跃租户正在使用的物理对象判定为“孤儿对象”并从 S3/RustFS 永久物理删除**！
- **优化方案**：
  1. **消除跨服务隐式读表与跨库 VIEW**：为 `iam-authorization-service` 与 `iam-auth-service` 建立明确的**同库本地物化投影表**（通过各上游服务的 Outbox 事件异步投影，天然携带 `tenant_id` 并与本服务同分片落库），彻底废弃 `V6__identity_read_views.sql` 与跨库直查；或在 `ShardTopologyInspector` 中增加对 `VIEW` 的 Fail-Closed 启动阻断检测。
  2. **彻底解耦 `iam_file_object` 与 `iam_file` 跨库 JOIN**：详见第 4 部分专题（`OPT-CROSS-01`）。

---

#### `OPT-SHARD-03` [P0 阻断] `TenantBootstrapUseCase` 与 `CompleteFileUploadUseCase` 违反 `LOCAL` 单分片事务铁律

- **代码证据**：
  - `iam-identity-service` 中 [`application.yml`](file:///d:/release/iam/backend/iam-identity-service/src/main/resources/application.yml#L35-L38) 将 `iam_tenant` 注册为全局表（固定路由 `ds0`），而 `iam_user`、`iam_user_identity`、`iam_role`、`iam_user_role` 为分片表（按 `tenant_id` 路由至 `ds0..dsN-1`）。
  - 但 [`TenantBootstrapUseCase.java`](file:///d:/release/iam/backend/iam-identity-service/src/main/java/cc/ivera/iam/identity/application/service/TenantBootstrapUseCase.java#L83-L155) 使用单个 `@Transactional(rollbackFor = Exception.class)` 在同一事务中先后写入 `ds0.iam_tenant`（L97）、`dsK.iam_user / iam_role / iam_user_role`（L106–L146），**同时还在事务内同步执行外部 HTTP 调用** `permissionProvisioningPort.provisionAdminPermissions`（L150），最后再回头更新 `ds0.iam_tenant`（L153）。
  - `iam-file-service` 中 [`CompleteFileUploadUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/CompleteFileUploadUseCase.java) 在同一事务中同时写全局表 `ds0.iam_file_object` 与分片表 `dsK.iam_file / iam_file_upload_session / iam_file_tenant_quota`（虽在 [`iam-file-service/application.yml`](file:///d:/release/iam/backend/iam-file-service/src/main/resources/application.yml#L55-L57) 注释中声明为“红线”，但未做代码解耦也未在代码级阻断启动）。
- **根因与风险**：
  - ShardingSphere 默认 `LOCAL` 事务模式不提供跨库两阶段提交（2PC）。一旦 `OPT-SHARD-01` 修复后新租户路由至 `ds1`，上述两处核心写路径都将静默跨越 `ds0 + ds1` 两个物理连接：提交阶段若发生部分失败或异常回滚，将直接产生“孤立租户无管理员”或“对象已扣配额/已入库但文件记录丢失”的数据分裂。
  - 更严重的是，`TenantBootstrapUseCase` 在 DB 事务内做远程 HTTP 调权，在下游超时或慢响应时极易耗尽两库 Hikari 连接池。
- **优化方案**：
  1. **租户初始化改为显式状态机（Saga / Outbox）**：阶段 1 在 `ds0` 提交 `iam_tenant(status=INITIALIZING)` 并记录落点分片；阶段 2 在目标分片 `dsK` 单分片事务内初始化管理员、默认角色、凭据及 Outbox 事件；阶段 3 异步驱动 `iam-authorization-service` 权限目录初始化与 `iam-file-service` 默认存储配额初始化，完成后将 `iam_tenant` 置为 `ACTIVE`，失败可幂等重试或自动补偿。
  2. **上传完成解耦**：配合 `OPT-CROSS-01` 将 `iam_file_object` 纳入租户分片后，上传完成自然回归纯单分片本地事务。
  3. **运行期静态/动态守卫**：在测试和预发环境启用自定义 JDBC 事务连接拦截器，若单个 `LOCAL` 事务内获取了 ≥ 2 个不同物理分片连接直接 Fail-Fast 抛异常，防止未来需求回退引入跨分片事务。

---

#### `OPT-SHARD-04` [P1 高危] 全仓缺失 `BindingTableGroups`，同分片多表联查触发 $N \times N$ 笛卡尔积路由

- **代码证据**：
  - [`ShardingRuleBuilder.java`](file:///d:/release/iam/backend/iam-framework/iam-common-sharding/src/main/java/cc/ivera/iam/sharding/ShardingRuleBuilder.java#L47-L67) 仅调用 `sharding.setTables(tableRules)`，**完全未调用 `sharding.setBindingTableGroups(...)`**。
  - 各服务存在大量同租户分片表之间的 `JOIN` 查询，例如 [`FilePersistenceMapper.xml`](file:///d:/release/iam/backend/iam-file-service/src/main/resources/mapper/FilePersistenceMapper.xml#L18-L35) 中 `iam_file_scan_record JOIN iam_file`、组织服务中部门/团队/岗位联查、身份服务中用户与角色联查等。
- **根因与风险**：
  - 所有租户表明明都共享相同的分片键 `tenant_id` 与相同的 `TENANT_HASH` 算法（属于天然的**同位绑定表**），但在 ShardingSphere 未声明 `bindingTableGroups` 的情况下，只要 `JOIN` 查询未在每张表上显式携带相同的等值 `tenant_id`（特别是后台任务按状态扫描联查），引擎会按最坏情况执行 $N \times N$ 笛卡尔积路由，产生海量无效查询或错误结果集。
- **优化方案**：
  - 在 [`ShardingRuleBuilder.java`](file:///d:/release/iam/backend/iam-framework/iam-common-sharding/src/main/java/cc/ivera/iam/sharding/ShardingRuleBuilder.java#L65) 中自动将 `topology.shardedTables()` 全部注册为一个 `ShardingTableReferenceRuleConfiguration("iam_tenant_binding", String.join(",", topology.shardedTables()))`，并补充 H2/MySQL 多分片 `JOIN` 路由条数断言测试（断言 $N$ 次路由而非 $N^2$ 次）。

---

#### `OPT-SHARD-05` [P1 高危] “只分库不分表 + 静态取模锁定”无法应对头部大租户与海量流水表膨胀

- **代码证据**：
  - [`ShardingRuleBuilder.java`](file:///d:/release/iam/backend/iam-framework/iam-common-sharding/src/main/java/cc/ivera/iam/sharding/ShardingRuleBuilder.java#L56) 硬编码 `NoneShardingStrategyConfiguration`（[`docs/spec/spec.md`](file:///d:/release/iam/docs/spec/spec.md#L2873-L2900) §10.9.1 明确禁止同库分表）。
  - [`ISSUE.md`](file:///d:/release/iam/ISSUE.md#L793-L824) §33 中 `DEF-157` 已将静态分片数 $N$ 固化为“不可在线扩容、不支持单租户迁出”。
- **根因与风险**：
  - **大租户（Whale Tenant）噪声邻居问题**：企业级 B2B SaaS 呈典型幂律分布，前 5% 大客户往往贡献 70%–85% 的流量与存储。仅按 `tenant_id` 静态哈希分库意味着一个千万级审计日志或百万级文件的头部客户会拖垮所在分片上的所有中小租户，且无法在不停服的前提下将该大客户迁出至独立库。
  - **流水表无限膨胀**：`iam_audit_log`、`iam_login_session`、`sys_outbox_event`、`iam_file_scan_record`、`iam_wf_action_log` 等时序追加型表会随运行时间线性无限增长。单库单表突破数千万行后，B+Tree 高度上升、索引缓存命中率断崖下跌、历史数据清理 `DELETE` 会引发严重主从复制延迟与长事务锁表。
- **优化方案**：
  1. **高频流水表引入“租户分库 + 时间维度分区/分表”**：对审计日志、登录会话、Outbox 历史、扫描记录、审批日志在物理库内启用 MySQL 原生按月 `RANGE COLUMNS(created_at)` 分区（或复合分片键按月分表），配合自动化定时任务预建未来 3 个月分区并对超期冷分区执行秒级 `DROP PARTITION` / 归档对象存储，零锁表淘汰历史数据。
  2. **引入逻辑槽位 + 租户放置目录**：解耦租户到物理库的硬编码公式，为未来在线双写迁移单个大租户和按倍扩容（Slot Splitting）留出扩展点。

---

#### `OPT-SHARD-06` [P1 高危] 生产运维韧性不足：无读写分离、连接池失控风险、串行 Flyway 双触发与半失败漂移

- **代码证据**：
  - **无读写分离**：[`ShardDataSourceRegistry.java`](file:///d:/release/iam/backend/iam-framework/iam-common-sharding/src/main/java/cc/ivera/iam/sharding/ShardDataSourceRegistry.java#L40-L59) 每分片仅绑定单一主库 JDBC URL，[`ShardingRuleBuilder.java`](file:///d:/release/iam/backend/iam-framework/iam-common-sharding/src/main/java/cc/ivera/iam/sharding/ShardingRuleBuilder.java#L28-L36) 未集成 `ReadwriteSplittingRuleConfiguration`。
  - **连接池参数缺口与乘数爆炸**：[`ShardDataSourceRegistry.java`](file:///d:/release/iam/backend/iam-framework/iam-common-sharding/src/main/java/cc/ivera/iam/sharding/ShardDataSourceRegistry.java#L53-L58) 仅设了 `maximumPoolSize`、`minimumIdle`、`connectionTimeout`，缺失 `maxLifetime`（防止 MySQL `wait_timeout` 断连报错）、`keepaliveTime`、`leakDetectionThreshold` 与慢 SQL 监控。若集群部署 $P$ 个实例、$N$ 个分片、$8$ 个服务，连接总数达 $P \times N \times \text{maxPoolSize}$，在单 MySQL 实例承载多逻辑分片库时极易打爆 `max_connections`。
  - **启动期同步串行 Flyway + `ds0` 重复触发**：[`IamShardingAutoConfiguration.java`](file:///d:/release/iam/backend/iam-framework/iam-common-sharding/src/main/java/cc/ivera/iam/sharding/IamShardingAutoConfiguration.java#L57) 在构建 `dataSource` 时调用 [`ShardSchemaMigrator.java`](file:///d:/release/iam/backend/iam-framework/iam-common-sharding/src/main/java/cc/ivera/iam/sharding/ShardSchemaMigrator.java#L18-L24) 同步串行迁移所有分片；同时 [`L84-L89`](file:///d:/release/iam/backend/iam-framework/iam-common-sharding/src/main/java/cc/ivera/iam/sharding/IamShardingAutoConfiguration.java#L84-L89) 又暴露 `firstShardFlyway` 给 Spring Boot 的 `FlywayMigrationInitializer`，导致每次启动对 `ds0` 二次执行 `migrate()`。多 Pod 滚动发布时会在全部 $N$ 个分片上激烈争抢 Flyway 锁，且若 `ds0..ds2` 成功而 `ds3` 失败，集群将陷入 Schema 版本分裂（半成功无法自动回滚），重启探针超时引起雪崩。
- **优化方案**：
  1. **支持分片级主从读写分离**：扩展 `ShardingProperties.Shard` 支持可选 `readUrls` 列表，自动装配 ShardingSphere `ReadwriteSplittingRuleConfiguration`；审计检索、管理端报表、对账查询等重读请求走从库，事务内写后读自动粘滞主库。
  2. **补齐 Hikari 生产参数与连接预算校验**：补全 `maxLifetime`、`idleTimeout`、`keepaliveTime`、`leakDetectionThreshold` 及 Micrometer 指标暴露；按分片维度给出连接池容量计算公式并在 CI/Helm 模板中强约束。
  3. **DDL 迁移与应用启动解耦**：生产环境应禁止业务 Pod 启动时自动执行 `migrate()`，改为独立的 **Kubernetes Pre-Upgrade Migration Job**（支持并行校验、原子 Dry-Run、失败阻断发布）+ 应用启动仅执行 `flyway.validate()`；若保留启动迁移，应注册空操作 `FlywayMigrationStrategy` 避免 `ds0` 二次触发。

---

#### `OPT-SHARD-07` [P1 高危] 广播查询放大、跨分片子查询删除脆弱，以及测试与可观测性真空

- **代码证据**：
  - **Range 全广播**：[`TenantHashShardingAlgorithm.java`](file:///d:/release/iam/backend/iam-framework/iam-common-sharding/src/main/java/cc/ivera/iam/sharding/TenantHashShardingAlgorithm.java#L69-L72) 对所有范围查询直接广播至全部分片。
  - **后台轮询持续全库广播**：[`TenantPredicateFence.java`](file:///d:/release/iam/backend/iam-test-support/src/main/java/cc/ivera/iam/testsupport/tenant/TenantPredicateFence.java) 已登记 22 条无租户谓词 SQL 豁免；叠加文件扫描（`findRetryCandidates`）、配额对账（`findAllTenantQuotas`）、过期清理（`findExpiredSessions`）、Purge 候选查询等后台任务定时全分片广播，随分片数 $N$ 线性放大主库压力。
  - **跨分片子查询删除语义脆弱**：[`FilePersistenceMapper.xml`](file:///d:/release/iam/backend/iam-file-service/src/main/resources/mapper/FilePersistenceMapper.xml#L406-L423) 使用 `DELETE ... WHERE upload_session_id IN (SELECT id FROM iam_file_upload_session ... LIMIT #{limit})`，在分片广播下不仅实际清理量被放大为 $N \times \text{limit}$，还极易在 ShardingSphere 路由改写阶段触发不支持的子查询/LIMIT 限制异常。
  - **测试严重失真**：当前整个分片模块仅有 [`TenantShardRoutingH2Test.java`](file:///d:/release/iam/backend/iam-framework/iam-common-sharding/src/test/java/cc/ivera/iam/sharding/TenantShardRoutingH2Test.java) 一个 2 表 H2 玩具测试，从未对任何真实微服务的真实 MyBatis XML Mapper + 真实 MySQL 8 多分片实例 + 真实 Snowflake ID 执行集成测试。
- **优化方案**：
  1. **后台任务改为显式按分片迭代执行**：为后台 Worker 提供 `ShardExecutionTemplate`（通过 Hint 或直连物理分片列表逐片批处理，并结合分布式锁分片认领），消除隐式全分片广播与 `IN (SELECT ... LIMIT)` 脆弱 SQL。
  2. **建立 Testcontainers MySQL 多分片 CI 门禁**：至少对核心服务（`iam-identity`、`iam-auth`、`iam-authorization`、`iam-file`）建立 2 分片真实 MySQL 集成测试套件，覆盖登录、租户初始化、鉴权、文件上传/清理与真实 Snowflake 分布验证。
  3. **补齐分片可观测性**：暴露各分片独立 HealthIndicator、慢路由/广播路由告警计数器（Micrometer）、SQL 路由日志采样与分片连接池指标。

---

### 2.2 高级业务分析师视角：B2B 多租户商业化与合规治理缺口

#### `OPT-SHARD-08` [P1] 缺乏“租户放置目录（Tenant Placement Directory）”与分级隔离策略，无法支撑 B2B 商业化变现与合规硬需求

- **业务痛点**：
  - 当前“所有租户一律静态哈希混排”的架构，仅适配极早期均质小客户场景，无法回答 B2B 企业客户采购阶段最常提出的四个硬性商业与合规问题：
    1. **商业化分层售卖（Tiered Isolation）**：标准版/免费版租户共享池（Shared Shards），但金融/政企 VIP 客户愿意付费购买**物理独享库（Dedicated Shard / Silo Mode）**以获得性能 SLA 与安全审计背书——当前架构完全不支持单租户定向绑定。
    2. **地域数据驻留合规（Data Residency）**：出海或多区域运营需满足 GDPR（欧盟数据留存法兰克福）、中国《数据安全法》（境内数据留存国内），静态取模无法按 `region_code` 将租户定向路由至指定地域分片集群。
    3. **租户生命周期动态演进**：客户从试用版升级为万人规模企业版后需要**不停服迁入独立库**；或者大客户解约退服后要求提供“数据物理彻底擦除证明（Right to be Forgotten）”，混排静态哈希模式下极难安全彻底清理与举证。
    4. **全局租户目录一致性**：当前 `iam_tenant` 仅存于 `iam-identity-service` 的 `ds0`，其他 7 个业务服务无法感知租户所在分片、状态或隔离级别。
- **优化方案**：
  - 设计统一的 **租户路由目录服务 / 映射表（`iam_tenant_routing_directory`）**：记录 `tenant_id → (region_code, isolation_tier[SHARED|DEDICATED], logical_slot, shard_group_id, routing_version, migration_state)`。
  - 通过本地缓存 + Redis + 配置版本号广播下发至 8 个微服务（变更毫秒级收敛），路由算法优先查放置目录，无定制条目再回退至雪崩哈希槽位映射，天然支持**混合多租户（Pool + Bridge + Silo）**商业模式与在线双写迁移状态机（`NORMAL → DUAL_WRITE → BACKFILLING → VERIFYING → CUTOVER → DRAINED`）。

---

#### `OPT-SHARD-09` [P2] 缺乏跨租户平台运营分析与对账的 CQRS / OLAP 汇聚层

- **业务痛点**：
  - 平台运营方经常需要跨租户统计指标（如全平台活跃租户排行、存储消耗 Top 20 租户计费出账、全局安全告警汇总、跨租户文件审计大盘）。
  - 在分片模式下直接从 OLTP 分片库广播 `GROUP BY / ORDER BY / LIMIT` 既极慢又拖垮在线交易主库。
- **优化方案**：
  - 明确**读写分离与分析解耦边界**：通过 Binlog CDC（Debezium / Canal）或统一领域事件流将各分片关键业务表/审计表同步至只读分析库（ClickHouse / Doris / StarRocks 或独立只读汇聚库），所有平台级跨租户计费、报表与风控大盘严禁直连 OLTP 分片主库。

---

### 2.3 高级产品经理视角：平台可运维性与治理台体验

#### `OPT-SHARD-10` [P2] 分库分表对平台运维完全“黑盒”，缺少治理可视化与自助工具

- **产品短板**：
  - 管理后台完全没有任何分片拓扑可见性：运维人员无法在 UI 上查到“某大客户当前落在哪个物理分片”“各分片租户数量、磁盘占用、连接数和 QPS 倾斜度如何”“哪些 SQL 触发了全分片广播告警”。
  - 一旦发生分片故障、容量预警或客户申请数据迁移，只能依赖研发手工连库排障，不具备 SaaS 运营级可管理性。
- **产品优化建议**：
  - 在平台运维侧（仅面向平台 SRE / 超级运维，与普通租户隔离）规划 **“数据分片与隔离治理”只读/操作看板**：
    1. **分片拓扑与水位热力图**：展示各服务每个物理分片的健康状态、租户数、磁盘/行数占比、连接池利用率与倾斜度评分。
    2. **租户落点反查**：输入 `tenantCode` / `tenantId` 一键定位其在 8 个微服务的物理分片与隔离级别。
    3. **租户迁移工单流**：将“申请独享库 → 预检 → 双写追平 → 一致性校验 → 切流 → 旧片回收”产品化为可观测、可回滚的审批式运维工作流。

---

## 3. 第二部分：文件管理设计深度评审（File Management）

### 3.1 高级架构师视角：上传链路阻断、大文件矛盾与安全存储缺陷

#### `OPT-FILE-01` [P0 阻断] 分片上传乐观锁版本契约前后端断裂，真实直传 100% 触发 `409`，且并发分片上传被彻底封死

- **代码证据**：
  - 后端上报分片 [`ReportFileUploadPartUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/ReportFileUploadPartUseCase.java#L49-L85) 在每次上报新分片时校验 `session.version == command.expectedVersion`，随后调用 `incrementUploadedPartCount`（[`FilePersistenceMapper.xml`](file:///d:/release/iam/backend/iam-file-service/src/main/resources/mapper/FilePersistenceMapper.xml#L351) 执行 `SET uploaded_part_count = uploaded_part_count + 1, version = version + 1`）。
  - 但控制器 [`FileUploadController.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/interfaces/rest/FileUploadController.java#L155) 返回 **`204 No Content`**，完全不返回自增后的新 `version`！
  - 前端 [`useFileUploader.ts`](file:///d:/release/iam/frontend/iam-admin-ui/src/features/file-management/hooks/useFileUploader.ts#L199-L209) 上报分片成功后从未刷新 `task.version`（始终停留在初始值 `0`）。紧接着对 Part 2 调 `signUploadPart`（[`SignPartUploadUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/SignPartUploadUseCase.java#L60) 强校验 `session.version == command.expectedVersion`）或单分片完成后调 `completeUpload`（[`CompleteFileUploadUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/CompleteFileUploadUseCase.java#L102) 强校验 `session.version == command.expectedVersion`）时，`DB version(1) != client version(0)` → **100% 必抛 `409 VersionConflictException`**！
- **根因与架构级缺陷**：
  - 之所以测试期未暴露，是因为前端仅在 `DEV` 下靠 `simulateDevComplete` 绕过真实上传，而后端单元测试手工把 `expectedVersion` 硬编码加了 1。
  - 更深层的设计错误在于：**把单分片签名与单分片上报耦合到会话级全局乐观锁 `session.version` 上**。这从协议层面**彻底封死了浏览器多并发分片上传（3–6 路并发 PUT）**——只要任意两片并发上报，后到者必因版本号漂移而 `409` 失败，强迫大文件上传退化为极其低效的串行逐片上传！
- **优化方案**：
  1. **解耦会话状态锁与分片幂等写入**：
     - `signPart` 为无副作用读/签名操作，**仅校验 `session.status == INITIATED/UPLOADING` 且未过期，不得校验 `session.version`**（支持一次接口批量预签一批分片 URL，如 `POST /sessions/{id}/parts:batch-sign`，将 HTTP 交互次数降低 10–20 倍）。
     - `reportPart` 改用 `(upload_session_id, part_number)` 唯一约束做幂等 `INSERT ... ON DUPLICATE KEY UPDATE`（仅在 ETag 变化时报错），**不再对会话行 `version` 做 CAS 强锁**（或仅在真正需要状态跃迁 `INITIATED → COMPLETED / ABORTED` 时使用 `session.version`）；`uploadedPartCount` 改为按需 `COUNT(*)` 统计或无锁累加。
  2. **前后端版本契约闭环**：状态变更接口统一返回最新 `version` 与已上传分片进度，前端支持 4–6 路并发分片上传 + 指数退避单片重试。

---

#### `OPT-FILE-02` [P0 阻断] “单文件最大 50 GiB”承诺存在五重硬性自相矛盾，大文件上传必死

- **代码证据**：
  1. **同步全量回拉验哈希 + 网关 15s / S3 45s 硬超时**：
     - [`CompleteFileUploadUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/CompleteFileUploadUseCase.java#L142) 在同步 HTTP `POST /api/v1/file-uploads/{sessionId}/complete` 请求线程中调用 [`S3CompatibleStorageAdapter.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/infrastructure/storage/S3CompatibleStorageAdapter.java#L133-L183) 的 `verifyContentHash`，将刚上传完的整个文件从 S3/RustFS **重新全量下载回 `iam-file-service` 计算 SHA-256**！
     - 而 [`iam-gateway/application.yml`](file:///d:/release/iam/backend/iam-gateway/src/main/resources/application.yml#L12) 全局硬配 `response-timeout: 15s`，[`S3CompatibleStorageAdapter.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/infrastructure/storage/S3CompatibleStorageAdapter.java#L62-L63) 又硬编码 `apiCallAttemptTimeout=15s`、`apiCallTimeout=45s`。
     - **直接后果**：实际只要文件超过 **~150 MB–500 MB**，网关 15 秒直接断连报 `504 Gateway Timeout`，即使直连服务超过 45 秒也必报 `422`；同时造成内网带宽 2 倍放大，高并发大文件合并直接打满 Tomcat 线程池引发服务雪崩（DoS）。
  2. **固定 5 MiB 分片击穿 S3 与 DB 的 10,000 片硬上限**：
     - [`CreateFileUploadSessionUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/CreateFileUploadSessionUseCase.java#L33-L34) 与 [`L151-L152`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/CreateFileUploadSessionUseCase.java#L151-L152) 宣称 `MAX_FILE_SIZE = 50 GiB`（$53,687,091,200\text{ B}$），却硬编码固定 `PART_SIZE_BYTES = 5 MiB`（$5,242,880\text{ B}$）。
     - 50 GiB ÷ 5 MiB = **10,240 片**，直接击穿 S3 协议 10,000 分片硬上限与 DB 约束 [`V1__file_security_baseline.sql`](file:///d:/release/iam/backend/iam-file-service/src/main/resources/db/migration/V1__file_security_baseline.sql#L66) 的 `ck_upload_parts CHECK (part_count BETWEEN 1 AND 10000)`！超过 48.82 GiB 即直接建会话失败；即便 10 GiB 文件也需要 2,048 次 sign + 2,048 次 PUT + 2,048 次 report = 6,144 次 HTTP 往返！
  3. **错误码语义错配**：[`CreateFileUploadSessionUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/CreateFileUploadSessionUseCase.java#L128) 文件大小超限时竟抛出 `ResourceNotFoundException`（HTTP `404`）而非 `413 Payload Too Large`。
  4. **会话 TTL 硬编码 1 小时且无续期机制**：[`CreateFileUploadSessionUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/CreateFileUploadSessionUseCase.java#L36) 固定 `UPLOAD_SESSION_TTL = 1 hour`，上传数 GiB 文件在企业弱网/笔记本休眠场景下必然中途失效前功尽弃。
  5. **上传前强制算完整个文件 SHA-256**：[`useFileUploader.ts`](file:///d:/release/iam/frontend/iam-admin-ui/src/features/file-management/hooks/useFileUploader.ts#L108-L130) 选择 10 GiB 文件后必须先花数分钟本地读盘算完完整 SHA-256 才能发 `createSession`，体验极差且不可跳过/边传边算。
- **优化方案**：
  1. **动态自适应分片大小**：根据 `fileSize` 自动计算最优 `partSize`（如 ≤100 MiB 用 5 MiB；≤1 GiB 用 16 MiB；≤10 GiB 用 32 MiB；≤50 GiB 用 64–128 MiB），严格保证分片数落在 $1 \sim 1000$ 区间，既不突破 10,000 上限又极大减少元数据与 HTTP 往返开销。
  2. **彻底异步化哈希校验与内容验证（Fast Complete + Async Verify）**：
     - `POST /complete` 仅执行轻量的 S3 `completeMultipartUpload`（及校验 S3 原生 `ChecksumSHA256` 头，若存储支持）并将文件置为 `VERIFYING`，毫秒级返回给客户端（彻底避开网关 15s 超时）。
     - 完整字节流哈希核验、文件魔数识别、病毒/DLP 扫描统一放入异步流式 Worker 管道（流式边读边算 SHA-256 + 魔数 + ClamAV/YARA，单次顺序读盘流式完成，消除重复下载，且仅在校验通过后转入 `AVAILABLE` 供下载/秒传）。
  3. **会话自动续期与语义化错误码**：分片活跃上报自动滑动延长 `expires_at`（上限如 24h–7d）；超限改为返回 `413 FILE_SIZE_LIMIT_EXCEEDED`；大文件（如 >500 MiB）支持跳过前置全量秒传哈希、改用“边传分片边增量算哈希，合并时提交最终哈希”模式。

---

#### `OPT-FILE-03` [P0 阻断] 预签名直传/下载/预览契约多处错配，且存在云存储分片永久计费泄漏与高并发误杀

- **代码证据**：
  1. **下载文件全部丢原始文件名（变数字乱码）**：[`S3PresignerUrlAdapter.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/infrastructure/storage/S3PresignerUrlAdapter.java#L132-L134) 下载预签名仅设 `.responseContentDisposition("attachment")`，未传入 RFC 5987 编码的 `filename` / `filename*=UTF-8''...`。由于对象 Key 是 `{tenantId}/{sessionId}.ext`，所有业务用户下载的合同、报表文件名全部变成 `298173618273.pdf`！
  2. **小文件（≤5 MiB）强制 `application/octet-stream` 导致预览全部失效**：[`S3PresignerUrlAdapter.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/infrastructure/storage/S3PresignerUrlAdapter.java#L109) 单分片 `PutObject` 预签名硬编码 `.contentType("application/octet-stream")`；且 `SANDBOX_PREVIEW` 分支未设置 `.responseContentDisposition("inline")` 与 `.responseContentType(safeMime)`，浏览器加载图片/PDF 预览 URL 时可能直接触发下载框或渲染异常。
  3. **返回浏览器 Forbidden Header 与未签名头冲突**：[`SignPartUploadUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/SignPartUploadUseCase.java#L88-L89) 在 `requiredHeaders` 中下发了 `Content-Length`（浏览器 Fetch/XHR 规范明确禁止脚本设置的 Forbidden Header，部分环境会报错或被静默忽略）以及未参与 `UploadPartRequest` 签名的 `Content-Type`。
  4. **过期上传会话从不中止云端 Multipart，造成永久存储计费泄漏**：[`UploadSessionReaperUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/UploadSessionReaperUseCase.java#L29-L42) 根本未注入 `FileObjectStoragePort`，过期回收仅修改 DB 状态和释放配额，从未调用 `abortMultipartUpload`，已传到一半的 GB 级分片永久滞留 S3/RustFS 持续产生存储账单！
  5. **DB 事务内调用远端 `createMultipartUpload`**：[`CreateFileUploadSessionUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/CreateFileUploadSessionUseCase.java#L155-L157) 在 DB 事务内发网络请求创建分片会话，若后续 DB 写入回滚则泄漏远端 MultipartUpload 且拉长 DB 持锁时间。
  6. **高并发同内容上传误杀 500**：[`CompleteFileUploadUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/CompleteFileUploadUseCase.java#L150-L173) 在并发上传完全相同内容时，第二个请求写入 `iam_file_object` 触发 `uk_file_object_hash` 唯一键冲突后未捕获并复用已验证对象，直接返回 500 并泄漏刚上传完成的新物理对象。
  7. **配置模型错位**：[`FileStorageConfiguration.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/infrastructure/config/FileStorageConfiguration.java#L27-L52) 用 `iam.file.purge.storage` 控制整个服务的上传、预签名与存储适配器（语义误导极强），且 `public-endpoint` 靠硬编码字符串 `!"https://storage.local"` 判断是否回退至内网 `s3.endpoint`，极易在 K8s 环境下将内网域名 `http://rustfs:9000` 签发给公网浏览器导致全站上传/下载失败。
- **优化方案**：
  1. `ObjectUrlSignerPort` 签名接口显式接收 `originalFileName` 与经过白名单校验的 `detectedContentType`：下载模式设置 `attachment; filename="..."; filename*=UTF-8''...`，预览模式仅对安全白名单 MIME（图片、PDF 等，严禁 `text/html`、`image/svg+xml` 防存储型 XSS！）设置 `inline` + `responseContentType`。
  2. 清理 `requiredHeaders` 中的 Forbidden Header（移除 `Content-Length`），保证签名头与浏览器实际发送头 100% 一致，并在 RustFS/MinIO 桶策略中标准化 CORS 配置。
  3. `UploadSessionReaperUseCase` 注入 `FileObjectStoragePort` 执行 `abortMultipartUpload`，同时在存储桶层配置兜底的 **S3 Lifecycle Rule（7 天自动中止未完成 MultipartUpload）** 构成双保险。
  4. `createMultipartUpload` 移出 DB 事务或配套补偿清理；`CompleteFileUploadUseCase` 捕获唯一键冲突幂等复用已验证对象并异步清理重复物理对象；将存储配置统一重构到 `iam.file.storage.{provider,internal-endpoint,public-endpoint,bucket,...}`。

---

#### `OPT-FILE-04` [P1 高危] 文件级权限与归属校验彻底缺失（同租户横向越权），且 `PROXY` 模式与 `auditId` 名不副实

- **代码证据**：
  - [`AuthorizeFileDownloadUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/AuthorizeFileDownloadUseCase.java#L80-L114)、[`AuthorizeFilePreviewUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/AuthorizeFilePreviewUseCase.java) 与 [`DeleteLogicalFileUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/DeleteLogicalFileUseCase.java#L54-L92) 均只按 `(tenantId, fileId)` 查文件，**完全未校验当前操作人 `actorUserId` 是否为 `file.ownerUserId`、是否具备管理员权限、或是否在 `iam-authorization-service` / `iam-sharing-service` 中对该文件/所属业务资源拥有访问授权**！
  - 虽然 Controller 标注了粗粒度 `@RequirePermission(resource = "file", operation = "download/delete")`，但在多用户企业内，所有普通员工都会拥有 `file:download` 和 `file:delete`（用于管理自己的文件）。因此**任何普通员工只需遍历或猜测同租户他人的 `fileId`（甚至无需分享授权），即可下载或逻辑删除同租户任何同事的薪资单、合同等私有文件**！
  - 此外，[`AuthorizeFileDownloadUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/AuthorizeFileDownloadUseCase.java#L105-L114) 生成的 `auditId` 仅返回给前端，**从未写入审计表或发送 Outbox 事件至 `iam-audit-service`**；响应默认声称 `accessMode = PROXY`，实际下发的仍是直连 S3 预签名 URL，全仓并不存在服务端流式代理下载端点。
- **优化方案**：
  1. **构建文件级资源授权（Object-Level RBAC + ABAC + Sharing ACL）**：
     - 访问（下载/预览/治理/删除）文件前，必须执行三选一 Fail-Closed 校验：① `actorUserId == file.ownerUserId`；② 调用 `iam-authorization-service` 检查用户对文件绑定业务资源实例（`iam_file_reference`）的实例级权限或 `iam-sharing-service` 有效分享 ACL；③ 具备显式租户级高危特权（如 `file:admin-manage`）。
  2. **落库真实文件访问审计**：通过本地 Outbox 事务性发布 `FILE_DOWNLOAD_AUTHORIZED`、`FILE_PREVIEW_AUTHORIZED`、`FILE_DELETED` 事件至 `iam-audit-service`，确保 `auditId` 可在审计日志中心 100% 反查溯源。
  3. **名实相符的 `PROXY` 模式**：为金融/内网隔离场景提供真正基于 WebFlux/StreamingResponseBody 的服务端代理流式下载端点（支持服务端实时注入 PDF/图片水印、按 IP/会话绑定令牌防预签名 URL 被二次转发泄露），并支持通过策略按敏感级别动态切换 `PRESIGNED` 与 `PROXY`。

---

#### `OPT-FILE-05` [P1 高危] 租户存储配额静默失效（无配额行 = 无上限），且核心内容安全与治理能力全员纸面化

- **代码证据**：
  1. **租户存储配额静默绕过**：
     - [`JdbcTenantQuotaEnforcementAdapter.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/infrastructure/persistence/JdbcTenantQuotaEnforcementAdapter.java#L28-L30) 与 [`L50-L52`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/infrastructure/persistence/JdbcTenantQuotaEnforcementAdapter.java#L50-L52) 在 `iam_file_tenant_quota` 查不到租户记录时直接 `return` 放行！
     - 而**全仓不存在任何创建、初始化或修改 `iam_file_tenant_quota` 的 REST API、租户引导钩子或管理端页面**！这意味着所有新创建租户默认都处于**无限配额、无限单文件大小**的失控状态（违背 `AGENTS.md §4.2` Fail-Closed 红线）。
     - 同时 [`QuotaReconcileUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/QuotaReconcileUseCase.java#L41-L45) 一旦发现真实已用字节数大于配额上限就直接跳过不修正，导致超额租户的台账永久失真。
  2. **零真实内容检测（魔数、病毒、DLP、水印、冷归档、容灾演练全模拟）**：
     - `detected_content_type` 与 `extension` 在 [`FilePersistenceMapper.xml`](file:///d:/release/iam/backend/iam-file-service/src/main/resources/mapper/FilePersistenceMapper.xml#L163-L164) 恒写 `NULL` 且全仓从不更新。
     - [`LocalDeterministicScanAdapter.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/infrastructure/scan/LocalDeterministicScanAdapter.java#L50-L74) 零字节读取，仅查文件名是否在 9 个黑名单扩展名内——将恶意脚本或 HTML 改名为 `.pdf` 即可直接判 `CLEAN` 放行。
     - [`FileWatermarkAndDlpUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/FileWatermarkAndDlpUseCase.java#L79-L242) 中：
       - **DLP 检测**根本不读取对象存储内容，仅对 HTTP 请求体传入的字符串 `contentSample` 做正则匹配；而前端 [`FileLibraryPage.tsx`](file:///d:/release/iam/frontend/iam-admin-ui/src/pages/files/FileLibraryPage.tsx#L161-L163) 竟然硬编码传 `compressionRatio: 12, nestedArchiveDepth: 1, contentSample: record.fileName`（只扫了文件名！）。
       - **Glacier 归档/恢复**只更新 DB 字段，从未调用 S3 `CopyObject(StorageClass=GLACIER)` 或 `RestoreObject`。
       - **DR 容灾演练**硬编码默认值 `actualRpo=12, actualRto=185, verifiedObjects=25` 直接落库 `PASSED`，纯属虚假合规数据。
       - **动态水印**未配密钥时每次重启生成随机临时 `SecureRandom` 密钥（无法跨实例/重启验签），且前端 [`FileLibraryPage.tsx`](file:///d:/release/iam/frontend/iam-admin-ui/src/pages/files/FileLibraryPage.tsx#L691-L696) 只是弹一个 Ant Design `<Alert>` 打印文字参数，既未叠加在预览画面上，也未烧录进下载文件！
- **优化方案**：
  1. **配额 Fail-Closed 闭环**：租户初始化自动落库默认配额（如标准版 10 GiB / 单文件 2 GiB）；提供租户配额查询与调整 API（`/admin/v1/files/quotas`）；无配额行时应用系统级保守默认上限（而非无上限放行）；对账任务无条件校准真实用量并触发超额告警/只读保护。
  2. **接入真实内容安全流水线**：异步扫描 Worker 读取对象流头部使用 Apache Tika 识别真实魔数并回填 `detected_content_type`（阻断扩展名伪装）；生产环境通过 SPI 接入 ClamAV（`clamd` TCP 流式扫描）或商用 AV；压缩包解析真实检测 Zip Bomb（解压比、嵌套层数、总解压体积）；文本/PDF/Office 抽取真实内容做 DLP 识别。
  3. **去除虚假模拟功能，诚实分级实现**：Glacier 分层调用真实 S3 StorageClass / RestoreObject 或先下线入口待基础设施就绪；DR 演练改为真正对备区对象存储做抽样 `HeadObject` + ETag/SHA-256 校验并记录真实耗时；水印先在前端预览容器实现防篡改 Canvas/MutationObserver 透明平铺层，并针对 PDF/图片提供服务端代理实时加水印能力，密钥强制从外部 KMS/环境变量注入。

---

#### `OPT-FILE-06` [P1 高危] 后台 Worker 缺分布式并发协调，且秒传命中本人 `CLEAN` 对象后反而重新冻结为 `VERIFYING`

- **代码证据**：
  - 4 个定时 Worker（`ScheduledFileScanPoller`、`ScheduledPurgeReconciler`、`ScheduledQuotaReconciler`、`ScheduledUploadSessionReaper`）全部基于单机 `@Scheduled`，在多副本 K8s 部署下缺乏分布式租约或 `SELECT ... FOR UPDATE SKIP LOCKED` 认领保护（如 Purge、Reaper、QuotaReconcile 会并发重复扫全库触发重复 S3 删除与锁争用）。
  - [`CreateFileUploadSessionUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/CreateFileUploadSessionUseCase.java#L216-L217) 在秒传成功复用用户自己已通过扫描的 `AVAILABLE/CLEAN` 对象时，仍强制将新逻辑文件置为 `VERIFYING / PENDING`，导致用户“秒传”后无法立即可见/可下载，若开发环境未开扫描器更是永久卡死在“扫描中”。
- **优化方案**：
  - 后台 Worker 统一引入数据库抢占式批量认领（`claim` 字段 + `lease_until` + `SKIP LOCKED`）或统一交由 `iam-job-service` 集中调度分片执行。
  - 秒传命中同租户同所有者且底层对象为 `AVAILABLE` 且历史扫描结论为 `CLEAN`（且未触发当前版本策略升级）时，直接置为 `AVAILABLE / CLEAN` 立即可用；仅对新对象或策略升级后的对象触发异步复扫。

---

### 3.2 高级业务分析师视角：企业级文件管理核心业务缺口

#### `OPT-FILE-07` [P1] 缺失企业级文件管理三大支柱能力：目录树、版本管理、回收站

- **业务分析**：
  - **缺文件夹目录树（且与共享域割裂）**：当前 `iam_file` 是完全扁平的列表，没有任何 `folder_id` / `parent_id` / `materialized_path` 模型。然而同仓库的 [`ShareScopeType.java`](file:///d:/release/iam/backend/iam-sharing-service/src/main/java/cc/ivera/iam/sharing/domain/model/ShareScopeType.java#L6-L10) 已明确定义了 **`FOLDER_INHERITED`（文件夹前缀继承分享）**——文件域没有文件夹，分享域却做了文件夹继承，两大核心域彻底脱节！
  - **缺文件多版本管理（Versioning）**：企业文档（合同定稿、审批附件、制度规范）高频存在“同名覆盖更新、查看历史版本、误改一键回滚、版本差异追溯”需求；当前逻辑文件与物理对象为僵硬的 1:1 绑定，只能删旧传新导致 `fileId` 变更、所有历史业务引用和分享链接失效。
  - **缺回收站与误删恢复（Trash & Restore）**：当前 `V2` 设计了 30 天保留期软删（`status=DELETED`），但全仓既没有“回收站列表查询接口”，也没有“还原已删文件接口”——用户误删后，数据明明还在库里保留 30 天，却**只能干等它被物理清理而无法找回**，保留期形同虚设！
- **业务模型优化建议**：
  1. **引入租户内树形目录模型（`iam_file_folder`）**：支持物化路径 `path`（如 `/100/205/`）、防环校验、同级名称唯一约束、拖拽移动与路径前缀授权，与 `iam-sharing-service` 的 `FOLDER_INHERITED` 打通形成统一协作文档能力。
  2. **引入逻辑文件版本表（`iam_file_version`）**：`iam_file` 保持稳定 `fileId` 并指向 `current_version_no`，每次覆盖上传追加一条版本记录，支持保留最近 $K$ 个版本、查看历史版本下载与一键回滚，历史分享和业务引用不中断。
  3. **闭环回收站生命周期**：新增 `GET /api/v1/files/trash`、`POST /api/v1/files/{id}/restore`、`DELETE /api/v1/files/{id}/permanent`（需高权限且受 `legal_hold` 保护），真正兑现 30 天保留期的业务价值。

---

#### `OPT-FILE-08` [P1] 业务域挂载引用（`iam_file_reference`）半成品化与法务合规保留断链

- **业务分析**：
  - **业务挂载缺少查询与解绑**：业务单据（审批单、工单、合同、员工档案）挂载附件调用 `POST /api/v1/files/{id}/references` 后，全仓没有任何 `GET /api/v1/files/{id}/references`（查看文件被哪些单据引用）或 `DELETE /api/v1/files/{id}/references/{refId}`（解绑）接口；[`FileLibraryPage.tsx`](file:///d:/release/iam/frontend/iam-admin-ui/src/pages/files/FileLibraryPage.tsx) 仅把当前会话新建的引用存在前端 `useState` 内存中，刷新即失。
  - **删除保护策略单一**：当文件仍被生效中的审批单或财务凭证引用时，系统允许任意删除，缺少“存在有效业务引用时禁止删除（或仅允许解绑后自动进入孤儿回收）”的引用计数/级联保护机制。
  - **法务保留（`legal_hold`）与保留期（`retention_until`）为死字段**：数据库表与 Purge/Delete 逻辑都已检查这两个字段，但全仓无任何接口、权限码或界面可以开启/解除法务保留，合规官无法在诉讼调查期间冻结涉案文件。
- **优化方案**：
  - 补齐引用的完整 CRUD 与按 `(resourceId, resourceInstanceKey)` 反查附件列表接口；在 `DeleteLogicalFileUseCase` 中增加可配置的强引用保护策略。
  - 为合规管理员新增 `PUT /api/v1/files/{fileId}/legal-hold`（带强制理由与双人审批/审计留痕）与租户级默认保留期策略配置。

---

#### `OPT-FILE-09` [P2] 缺少租户级文件安全策略与外链协作能力

- **业务分析**：
  - 不同租户的安全诉求差异极大（金融客户禁传可执行文件/压缩包、要求全量下载强制加水印；设计公司需要上传 PSD/视频大文件并支持限时带密码外链分享给外部供应商）。
  - 当前所有限制（最大文件大小、黑名单扩展名、保留期 30 天、预览开关）全部硬编码在服务 YAML 或 Java 常量中，租户管理员无任何自助治理能力。
- **优化方案**：
  - 建立 `iam_file_tenant_policy` 租户策略表，允许租户管理员在平台上限内自助配置：MIME/扩展名白名单、单文件大小上限、保留期天数、是否强制预览/下载水印、是否允许外部匿名分享链接及默认有效期/密码/最大下载次数策略。

---

### 3.3 高级产品经理视角：终端用户与管理员体验短板

#### `OPT-FILE-10` [P0/P1] `FileLibraryPage` 存在严重交互硬伤、数据断层与“演示态”残留

- **代码证据**：
  1. **日期区间筛选器 100% 过滤为空 + 时间列全显示 `—`**：后端 [`FileReferenceController.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/interfaces/rest/FileReferenceController.java#L208-L218) 的 `FileSummaryResponse` **根本没有返回 `createdAt` 和 `updatedAt`**！导致 [`FileLibraryPage.tsx`](file:///d:/release/iam/frontend/iam-admin-ui/src/pages/files/FileLibraryPage.tsx#L303-L305) 的日期筛选逻辑 `item.createdAt !== undefined` 对所有后端拉取的文件永远返回 `false`，用户只要选任何日期范围列表立刻变空！
  2. **硬截断 50 条 + 前端假分页**：[`ListLogicalFilesUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/ListLogicalFilesUseCase.java#L14) 固定只查最近 `limit = 50` 条且不支持 `page/pageSize/cursor/keyword/status` 服务端查询，前端只是把这 50 条塞进表格假分页——租户第 51 个文件永远“人间蒸发”！
  3. **强制业务用户填写技术字段才能上传和下载**：
     - [`FileUploader/index.tsx`](file:///d:/release/iam/frontend/iam-admin-ui/src/features/file-management/components/FileUploader/index.tsx#L97-L121) 上传弹窗强迫用户填写 `资源 ID (1001)` 与 `资源实例 (demo-console)`；
     - [`FileLibraryPage.tsx`](file:///d:/release/iam/frontend/iam-admin-ui/src/pages/files/FileLibraryPage.tsx#L392-L397) 点击行内“下载”按钮时，若内存中无 `resourceId/resourceInstanceKey` 直接弹错“缺少资源上下文，请先在详情中补充资源 ID 与资源实例标识”——业务用户根本不知道什么是 `resourceId`！
  4. **开发/演示文案泄露到生产界面**：API 仍叫 `listDemoFiles`（[`api/index.ts`](file:///d:/release/iam/frontend/iam-admin-ui/src/features/file-management/api/index.ts#L221)），页面告警把接口失败归咎于“演示文件列表接口”。
- **产品优化方案**：
  - 彻底重构文件列表查询接口 `GET /api/v1/files`：支持服务端游标/页码分页、按文件名/扩展名/状态/扫描状态/文件夹/上传人/时间区间筛选与排序，补齐 `createdAt`、`updatedAt`、`ownerUserId/ownerName`、`detectedContentType`、`storageClass`、`legalHold` 等完整视图字段。
  - **解耦普通上传/下载与业务单据挂载**：个人/团队文件库默认直接上传与一键下载，无需手工输入 `resourceId/resourceInstanceKey`；业务引用上下文仅在被审批单/合同模块作为嵌入式附件组件调用时自动透传。
  - 清除全部 `demo` 命名、默认 `1001/demo-console` 占位符与演示提示。

---

#### `OPT-FILE-11` [P1] 缺失真正跨刷新断点续传与专业上传体验

- **代码证据**：
  - [`api/index.ts`](file:///d:/release/iam/frontend/iam-admin-ui/src/features/file-management/api/index.ts#L98) 已封装后端 `getUploadSession`，但**全仓 0 调用**；上传队列 `useUploadQueue` 仅存于浏览器内存 Zustand Store，刷新页面或网络闪断后任务全部丢失，无法复用未过期上传会话与已上传分片。
  - [`FileUploader/index.tsx`](file:///d:/release/iam/frontend/iam-admin-ui/src/features/file-management/components/FileUploader/index.tsx#L122-L134) 不支持文件夹拖拽上传，队列中缺少**实时上传速度（MB/s）、预计剩余时间（ETA）、暂停/恢复按钮、失败分片单独重试**。
- **产品优化方案**：
  - 利用 `IndexedDB`（或 `localStorage`）持久化 `(fileFingerprint: name+size+lastModified+sampleHash) → sessionId` 映射；用户重新选择同一大文件时自动调 `GET /api/v1/file-uploads/{sessionId}` 查询服务端 `uploadedParts` 跳过已传分片实现真正的跨刷新断点续传。
  - 升级上传队列浮窗（支持最小化至右下角不阻塞页面浏览），提供暂停/继续、并发限流、网速/ETA 展示、文件夹目录递归上传与关闭弹窗防误操作拦截。

---

#### `OPT-FILE-12` [P2] 在线预览能力极端受限，且动态水印未实际生效

- **代码证据**：
  - [`FilePreview/index.tsx`](file:///d:/release/iam/frontend/iam-admin-ui/src/features/file-management/components/FilePreview/index.tsx#L30-L51) 仅判断 `isImageContentType(contentType)` 用 `<img>` 展示图片；PDF、Word/Excel/PPT、Markdown/TXT/JSON/代码、音频、视频全部降级为 `<Empty>` 空白占位图！
  - 水印未与预览容器集成（[`FileLibraryPage.tsx`](file:///d:/release/iam/frontend/iam-admin-ui/src/pages/files/FileLibraryPage.tsx#L691-L696) 仅展示 Alert 文本）。
- **产品优化方案**：
  - 构建分级在线预览矩阵：
    - **原生/轻量前端直渲**：图片（支持缩放/旋转/灯箱）、PDF（`pdf.js` 沙箱渲染）、纯文本/JSON/Markdown/代码（高亮 + 大小截断保护）、音视频（`<video>`/`<audio>` Range 流式播放）。
    - **Office 文档预览**：通过独立无状态转码服务（LibreOffice / OnlyOffice / kkFileView 容器）将 DOCX/XLSX/PPTX 异步转 PDF/HTML 后进入沙箱预览（独立子域名隔离防同源 XSS）。
  - 所有预览容器默认叠加基于服务端签名水印参数生成的防删改透明斜向水印覆盖层（监听 `MutationObserver` 防止 F12 移除节点）。

---

#### `OPT-FILE-13` [P2] 批量协作操作、配额可视化与信息检索缺失

- **产品短板**：
  - 页面顶部看不到**当前租户存储配额进度条**（已用 / 总配额 / 临近超额红黄预警），用户只有上传失败时才知道容量不足。
  - 表格不支持复选框批量操作（批量删除、批量移动文件夹、批量打包 ZIP 下载、批量归档）。
  - 不支持卡片视图/列表视图切换（图片/素材管理场景极度依赖缩略图网格视图）。
- **产品优化建议**：
  - 顶部增加租户存储配额仪表条（显示已用/总容量、冷热存储占比、文件总数、回收站可释放空间）；
  - 补齐多选批量操作条（批量下载通过流式 ZIP 打包响应，避免服务器落临时大盘文件）；
  - 为图片/PDF 在异步扫描管道中顺带生成轻量 WebP 缩略图，支持列表/网格双视图切换。

---

#### `OPT-FILE-14` [P2] 信息架构角色错位：运维级容灾演练与普通业务文件库混排

- **代码证据**：
  - [`FileLibraryPage.tsx`](file:///d:/release/iam/frontend/iam-admin-ui/src/pages/files/FileLibraryPage.tsx) 将普通员工高频使用的“上传/下载/查看文件”与运维高危动作“S204 容灾演练（DR Drill）”“冷热分层归档”“DLP 扫描触发”平铺在同一页面中，角色心智严重混杂。
- **产品优化建议**：
  - 按角色清晰拆分两大一级入口（由服务端导航元数据下发权限隔离）：
    1. **文件中心（面向普通租户用户）**：我的文件 / 团队空间 / 共享给我 / 回收站，聚焦上传、目录组织、搜索、预览、版本与协作分享。
    2. **存储与文件治理（面向租户管理员 / 平台运维）**：存储配额管理、安全策略配置（MIME/水印/DLP）、隔离区（Quarantined Files）审核与处置、法务保留台账、冷热分层规则与独立运维页的容灾演练审计。

---

## 4. 第三部分：两域交叉专题 —— 分库分表 × 文件管理架构解耦方案（`OPT-CROSS-01`）

> **[P0 架构级核心矛盾]** 当前仓库中，**分库分表**与**文件管理**最大的结构性冲突集中在 **`iam_file_object`（全局跨租户去重表，固定放 `ds0`）** 与 **`iam_file`（按 `tenant_id` 分片表，分布于 `ds0..dsN-1`）** 的深度耦合。

### 4.1 当前跨租户全局去重设计引发的五大系统性灾难

1. **跨分片事务破坏 `LOCAL` 铁律**：`CompleteFileUploadUseCase` 必须在同一事务里写 `ds0.iam_file_object` 与 `dsK.iam_file` / `iam_file_upload_session` / `iam_file_tenant_quota`，导致分片开关无法安全开启。
2. **跨库 JOIN 触发崩溃或静默误删活跃对象**：`findPurgeCandidates`、`selectOrphanObjects`、`selectStalePurgingFiles` 全部执行 `iam_file JOIN iam_file_object`，未开 Federation 时直接抛异常或 `ds1` 活跃文件被误判为孤儿物理删除。
3. **`ds0` 单点写热点与容量瓶颈**：全平台所有租户的上传完成、引用计数更新、孤儿扫描全部汇集到 `ds0`，物理上消灭了分库的水平扩展收益。
4. **违背多租户物理隔离、数据驻留与退服合规**：跨租户共享同一物理对象意味着 A 租户与 B 租户共享同一条 S3/RustFS 存储记录，既无法满足 VIP 独享桶/客户自带密钥（BYOK/CMK）加密需求，也无法将某租户数据按地域隔离或在退服时向客户出具物理彻底擦除证明。
5. **跨租户侧信道探测隐患**：即便 `DEF-150` 已限制秒传仅限 `owner` 范围，但全局 `uk_file_object_hash` 唯一约束本身仍存在高并发写入冲突（A 租户与 B 租户同传一份敏感文档时相互抢锁/冲突）。

### 4.2 目标解耦架构对比与推荐决策

| 对比维度 | **方案 A：租户内去重，`iam_file_object` 纳入租户分片（强烈推荐默认方案）** | 方案 B：拆分独立 CAS 存储元数据域 + Outbox 最终一致（超大规模公有云网盘可选） |
| :--- | :--- | :--- |
| **表结构变更** | `iam_file_object` 增加 `tenant_id NOT NULL`，唯一键改为 `(tenant_id, hash_alg, content_hash)`，从 `global-tables` 移除 | `iam_file_object` 独立成专门的 CAS 服务或按 `content_hash` 独立分片；`iam-file-service` 严禁直接 JOIN |
| **单分片 `LOCAL` 事务** | **100% 回归纯单分片本地事务**，零分布式事务复杂度 | 需引入 Outbox / TCC / 异步对账状态机，复杂度高 |
| **跨库 JOIN 风险** | **100% 根除**（`iam_file` 与 `iam_file_object` 天然同位绑定在同分片） | 需彻底重写所有 Purge/Orphan SQL 为双阶段异步引用计数 |
| **数据隔离与合规** | **极佳**：支持租户级 KMS 密钥（BYOK）、租户专属桶、按地域存储、一键退服物理擦除 | 差：不同租户共享物理对象，无法做租户独立加密与物理隔离 |
| **存储去重率** | 保留企业内部重复上传（审批流转、群发附件、版本微调）**80%–90%+ 去重收益** | 略高（跨租户相同公共文件仅存一份），但 B2B 场景跨企业同文件比例实际极低 |
| **落地成本与风险** | **低（1–2 周可完成迁移与验证）** | 高（4–6 周，运维与一致性排障成本成倍增加） |

### 4.3 方案 A 推荐落地路径

1. **DDL 迁移**：通过新 Flyway 脚本为 `iam_file_object` 添加 `tenant_id` 列（历史数据按 `iam_file.tenant_id` 回填，若存在跨租户共用对象则在对象存储执行服务端 `CopyObject` 按租户拆分独立 `object_key`），重建唯一索引 `uk_file_object_tenant_hash(tenant_id, hash_alg, content_hash)`。
2. **分片拓扑升级**：将 [`iam-file-service/application.yml`](file:///d:/release/iam/backend/iam-file-service/src/main/resources/application.yml#L62-L63) 中的 `global-tables: [iam_file_object]` 清空，使 `iam-file-service` 全部表 100% 为同位绑定分片表。
3. **SQL 与用例收口**：`FilePersistenceMapper.xml` 中所有针对 `iam_file_object` 的增删改查强制补齐 `tenant_id` 谓词（移除其在 `TenantPredicateFence` 中的豁免）；S3/RustFS 对象路径天然隔离为 `{tenantId}/{yyyyMM}/{objectId}.{ext}`，为租户级桶策略与 BYOK 加密铺平道路。

---

## 5. 第四部分：分阶段优化实施路线图

建议严格按 **“P0 止血闭环 → P1 生产可用 → P2 企业级商业化演进”** 三个里程碑推进，避免一次性大爆炸重构：

### Phase 0：阻断级止血（目标：打通真实直传 + 消除分片开启必崩/误删缺陷）

| 序号 | 对应项 | 关键交付动作 | 量化验收标准 |
| :---: | :--- | :--- | :--- |
| 1 | `OPT-FILE-01` | 解耦 `signPart`/`reportPart` 的会话级乐观锁；支持批量预签名与前端 4 路并发分片上传 | 真实接入 RustFS/MinIO，连续上传 100 个单分片与多分片文件 0 次 `409`，并发吞吐提升 ≥ 3× |
| 2 | `OPT-FILE-02` | 自适应分片大小（保分片数 ≤ 1000）；`complete` 快速返回 + 异步流式校验哈希；修正 `413` 错误码与会话滑动续期 | 5 GiB+ 大文件通过 `iam-gateway`（保持 15s 响应超时）稳定上传完成，无 504/422 超时 |
| 3 | `OPT-FILE-03` | 修复预签名下载 RFC 5987 中文文件名、小文件真实 MIME、`inline` 预览头、移除 Forbidden Header；Reaper 补齐 `abortMultipartUpload` + 桶生命周期规则；捕获 `uk_file_object_hash` 并发冲突 | 中文/特殊字符文件名下载 100% 还原；100 并发上传同文件 0 次 500；过期会话云端分片清零 |
| 4 | `OPT-FILE-10` | `FileSummaryResponse` 补齐 `createdAt` 等字段；列表支持服务端分页与筛选；解耦普通文件库与 `resourceId` 必填限制 | 日期筛选正常生效；>1000 个文件分页完整可检索；普通用户零技术字段一键上传下载 |
| 5 | `OPT-SHARD-01` | `TenantHashShardingAlgorithm` 引入 64 位雪崩哈希混合映射，禁止对原始 Snowflake ID 直接取模 | 真实 `TimeOrderedPositiveIdGenerator` 跨毫秒生成 10,000 个租户，在 `N=2/4/8/16` 下各分片分布偏差 < 3% |
| 6 | `OPT-CROSS-01` | 落地**方案 A**：`iam_file_object` 纳入 `tenant_id` 分片，清除 `global-tables` 与跨库 JOIN | `iam-file-service` 开启 2 分片真实 MySQL 跑通上传/秒传/删除/Purge/孤儿回收，0 跨库事务与误删 |
| 7 | `OPT-SHARD-02/03` | 消除 `iam-authorization` 跨库直查与 `iam-auth` V6 跨库 VIEW（改本地投影表）；拆解 `TenantBootstrapUseCase` 跨分片事务与事务内 HTTP 调用 | 全链路 8 个服务开启 `IAM_SHARDING_ENABLED=true` 跑通“引导租户 → 登录 → 鉴权 → 上传下载”端到端集成测试 |

### Phase 1：生产安全与核心业务闭环（目标：满足真实 B2B 客户交付标准）

| 序号 | 对应项 | 关键交付动作 | 量化验收标准 |
| :---: | :--- | :--- | :--- |
| 1 | `OPT-FILE-04` | 落地文件级归属/分享/业务资源实例授权校验；补全文件访问 Outbox 审计；实现真流式 `PROXY` 下载端点 | 安全渗透测试验证同租户非授权用户遍历 `fileId` 100% 返回 `403`；每次下载/预览均在审计库留痕 |
| 2 | `OPT-FILE-05/06` | 租户配额 Fail-Closed 初始化与管理 API；接入 Tika 魔数校验 + ClamAV 流式查毒 + 真实 ZipBomb/DLP；Worker 引入分布式抢占锁；修复秒传 `CLEAN` 复用状态 | 伪装 `.pdf` 的可执行文件/EICAR 病毒样本 100% 被拦截隔离；新租户默认配额强拦截超限上传 |
| 3 | `OPT-FILE-07/08` | 交付**文件夹目录树**（对接 `iam-sharing-service` `FOLDER_INHERITED`）、**回收站与误删恢复**、**多版本基础模型**、业务引用反查/保护及法务保留管理 API | 文件夹分享子文件继承鉴权闭环；误删文件 30 天内可一键还原；法务保留中文件物理不可清理 |
| 4 | `OPT-FILE-11` | 前端基于 IndexedDB + `getUploadSession` 实现真正跨刷新断点续传、暂停/恢复、速率/ETA 与文件夹上传 | 1 GiB 文件传至 50% 刷新页面后重选文件秒级跳过已传分片完成续传 |
| 5 | `OPT-SHARD-04/05/06/07` | 自动注册全量 `BindingTableGroups`；海量流水表按月分区；补齐读写分离、Hikari 生产参数、独立 Migration Job 与 Testcontainers 多分片 CI 门禁 | 压测下联查路由数从 $N^2$ 降至 $N$；零启动期双 Flyway 冲突；CI 自动拦截跨分片事务与不兼容 SQL |

### Phase 2：企业级商业化与体验跃升（目标：支撑中大型 SaaS 商业变现与合规认证）

| 序号 | 对应项 | 关键交付动作 | 量化验收标准 |
| :---: | :--- | :--- | :--- |
| 1 | `OPT-SHARD-08/09/10` | 落地**租户放置目录（Tenant Placement Directory）** 支持大客户独享库（Silo）与地域数据驻留；建设 CDC → OLAP 跨租户运营分析层与分片治理看板 | 支持在不改代码前提下为 VIP 租户分配专属物理库，并可灰度在线迁移单租户 |
| 2 | `OPT-FILE-09/12/13/14` | 租户自助文件安全策略；PDF/Office/音视频沙箱预览 + 防篡改水印覆盖/烧录；配额仪表条 + 批量 ZIP 下载 + 缩略图网格视图；拆分业务文件库与管理员治理中心 | 主流 15 种办公/媒体格式支持在线带水印预览；普通员工与合规/运维管理员权限与菜单职责清晰隔离 |

---

## 6. 已落地优化进展记录（2026-12-16）

以下高优先级分库分表与文件管理优化项已完成代码落地与自动化回归验证：

1. **`OPT-SHARD-01` [P0 阻断] ✅**：[`TenantHashShardingAlgorithm.java`](file:///d:/release/iam/backend/iam-framework/iam-common-sharding/src/main/java/cc/ivera/iam/sharding/TenantHashShardingAlgorithm.java) 默认切换为 SplitMix64 64 位雪崩混合哈希（保留 `LEGACY_MOD` 兼容开关），[`TenantHashShardingAlgorithmTest.java`](file:///d:/release/iam/backend/iam-framework/iam-common-sharding/src/test/java/cc/ivera/iam/sharding/TenantHashShardingAlgorithmTest.java) 验证 100,000 个真实跨毫秒 Snowflake ID（`sequence=0`）在 `N=2/4/8/16` 下各分片分布偏差均 `< 3%`。
2. **`OPT-SHARD-02` [P0 阻断] ✅（核心止血）**：[`ShardTopologyInspector.java`](file:///d:/release/iam/backend/iam-framework/iam-common-sharding/src/main/java/cc/ivera/iam/sharding/ShardTopologyInspector.java) 增加 Fail-Closed `VIEW` 检测阻断，防止跨库 SQL 视图绕过拓扑巡检（`iam-auth-service` V6 跨库视图已于 `DEF-168` `V13` 移除）。
3. **`OPT-SHARD-04` [P1 高危] ✅**：[`ShardingRuleBuilder.java`](file:///d:/release/iam/backend/iam-framework/iam-common-sharding/src/main/java/cc/ivera/iam/sharding/ShardingRuleBuilder.java) 自动将所有租户分片表注册为 `iam_tenant_binding` 同位绑定表组，消除 $N \times N$ 笛卡尔积联查路由。
4. **`OPT-SHARD-06` [P1 高危] ✅（核心止血）**：[`ShardingProperties.java`](file:///d:/release/iam/backend/iam-framework/iam-common-sharding/src/main/java/cc/ivera/iam/sharding/ShardingProperties.java) 与 [`ShardDataSourceRegistry.java`](file:///d:/release/iam/backend/iam-framework/iam-common-sharding/src/main/java/cc/ivera/iam/sharding/ShardDataSourceRegistry.java) 补齐 Hikari `maxLifetime` / `idleTimeout` / `keepaliveTime` / `leakDetectionThreshold` 生产参数；[`IamShardingAutoConfiguration.java`](file:///d:/release/iam/backend/iam-framework/iam-common-sharding/src/main/java/cc/ivera/iam/sharding/IamShardingAutoConfiguration.java) 注册空操作 `FlywayMigrationStrategy` 消除 `ds0` 二次触发 `migrate()`。
5. **`OPT-SHARD-08` [P1] ✅（路由覆写接缝）**：`ShardingProperties` 与 `TenantHashShardingAlgorithm` 支持 `placement-overrides`（`tenantId -> shardName`）定向绑定 VIP 独享库与地域数据驻留分片。
6. **`OPT-FILE-01` [P0 阻断] ✅**：解耦 [`SignPartUploadUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/SignPartUploadUseCase.java) 与 [`ReportFileUploadPartUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/ReportFileUploadPartUseCase.java) 对会话级 `version` 的强锁，并移除 [`FilePersistenceMapper.xml`](file:///d:/release/iam/backend/iam-file-service/src/main/resources/mapper/FilePersistenceMapper.xml) `incrementUploadedPartCount` 中的 `version = version + 1`，消除真实直传 `409` 断链并支持并发分片上报。
7. **`OPT-FILE-02` [P0 阻断] ✅（自适应分片与 413 语义）**：[`CreateFileUploadSessionUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/CreateFileUploadSessionUseCase.java) 引入动态自适应分片大小（5/16/32/64 MiB，50 GiB 时仅 800 片永不击穿 10,000 片上限），超限改抛 [`FileSizeLimitExceededException.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/exception/FileSizeLimitExceededException.java)（HTTP `413 IAM_FILE_SIZE_LIMIT_EXCEEDED`）。
8. **`OPT-FILE-03` [P0 阻断] ✅**：[`S3PresignerUrlAdapter.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/infrastructure/storage/S3PresignerUrlAdapter.java) 补齐 RFC 5987 中文下载文件名与安全 MIME 白名单 `inline` 预览（阻断 HTML/JS/SVG XSS）；`SignPartUploadUseCase` 移除浏览器 Forbidden Header `Content-Length`；[`UploadSessionReaperUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/UploadSessionReaperUseCase.java) 过期回收自动调用 `abortMultipartUpload` 杜绝云存储分片泄漏。
9. **`OPT-FILE-04` [P1 高危] ✅（横向越权 IDOR 防护）**：[`AuthorizeFileDownloadUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/AuthorizeFileDownloadUseCase.java)、[`AuthorizeFilePreviewUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/AuthorizeFilePreviewUseCase.java) 与 [`DeleteLogicalFileUseCase.java`](file:///d:/release/iam/backend/iam-file-service/src/main/java/cc/ivera/iam/file/application/service/DeleteLogicalFileUseCase.java) 补齐对象级所有者（`ownerUserId`）Fail-Closed 校验，阻断同租户跨用户横向越权下载/预览/删除；新增 [`OptimizeFilePhase0Test.java`](file:///d:/release/iam/backend/iam-file-service/src/test/java/cc/ivera/iam/file/application/service/OptimizeFilePhase0Test.java) 全覆盖回归。
