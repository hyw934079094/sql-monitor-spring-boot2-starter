# API 文档（架构 / 工作原理 / 类职责）

本文档面向研发人员，说明 `sql-monitor-spring-boot-starter` 的整体架构、核心工作流程以及主要类的职责与扩展点。

## 1. 项目定位

- **类型**：Spring Boot Starter
- **目的**：在不侵入业务代码的前提下，对 MyBatis SQL 执行进行监控：
  - 统计 SQL 耗时与慢 SQL 计数
  - 可选对接 Micrometer 指标系统
  - 采集慢 SQL 明细日志（支持脱敏）
  - 高并发下通过异步化、采样、熔断降级保证业务稳定

## 2. 总体架构

### 2.1 组件划分

- **AutoConfiguration（自动装配层）**
  - 负责注册 Starter 的 Bean（拦截器、线程池、脱敏器、解析器、监控器等）

- **Interceptor（拦截层）**
  - MyBatis `Interceptor` 拦截 `Executor.query/update`，计时后将监控任务异步提交

- **Extractor / Handler（提取与处理层）**
  - 提取 SQL、参数、SQL 类型/表名等信息（按需、避免全量解析）
  - 记录日志、调用 SPI 扩展、上报 Micrometer 指标

- **Scheduler / Monitor（自监控层）**
  - 定时输出自身统计：总数、慢 SQL、严重慢 SQL、任务拒绝数、缓存大小等
  - 可选监控 MDC 传递命中率

### 2.2 关键线程模型

- **业务线程**：执行 MyBatis SQL
- **sqlMonitorExecutor**：异步执行监控任务
  - 队列满时直接拒绝，避免阻塞业务线程
  - 可配置线程池参数
- **Schedulers**：单线程定时任务
  - SQL 监控调度器
  - MDC 命中率调度器

## 3. 核心工作流程

以一次 SQL 执行为例：

1. MyBatis 调用 `Executor.query/update`
2. `UniversalSlowSqlInterceptor.intercept()`：
   - 记录开始时间 `start`
   - `invocation.proceed()` 执行业务 SQL
   - 计算耗时 `cost`
   - 调用 `submitMetricsTask(...)` 异步提交
3. 监控任务在线程池线程执行 `processSqlMetrics(...)`：
   - 先做 **计数**（总数/慢 SQL/严重慢 SQL），该部分不受降级影响
   - 熔断检查：若处于 OPEN（降级）且未到恢复时间，则直接返回（仅保留计数）
   - 判断是否需要提取详情 `needDetail`：
     - 慢 SQL（超过阈值）
     - 命中采样（`logEnabled=true` 且 `shouldSample(sqlId)`）
     - 需要上报 metrics（且 `metrics.enabled=true`）
   - 若需要详情：`SqlInfoExtractor.extractSqlInfo(invocation)`
     - 获取原始 SQL、参数
     - SQL 解析（`SqlParser`）得到类型/表名/where 等（try-catch 保护）
     - SQL 脱敏（`SqlSensitiveFilter`）得到 `filteredSql`
     - 获取 dbType（`DatabaseTypeDetector`）
     - 获取 traceId/userId（MDC 由 TaskDecorator 负责传递，Extractor 负责读取）
   - `SqlMetricsHandler.handleSqlMetrics(...)`
     - 若慢 SQL：构造 `SlowSqlLog` 输出（warn/error）并回调 `SlowSqlHandler` SPI
     - 若开启 metrics：上报 `Timer` / `Counter`
4. 异步任务异常处理：
   - 失败计数递增，达到阈值触发熔断（AtomicReference CAS）
   - 熔断期间只保留计数，避免监控自身拖垮业务

## 4. 主要类与职责说明

> 以包路径为主线说明。

### 4.1 `com.hyw.boot.autoconfigure`

#### `SlowSqlAutoConfiguration`
- **职责**：Starter 自动装配入口
- **注册的核心 Bean**：
  - `SlowSqlProperties`
  - `SqlSensitiveFilter`
  - `SqlParser`（默认 `JSqlParser`）
  - `TaskDecorator`（命名：`sqlMonitorMdcTaskDecorator`）
  - `ThreadPoolTaskExecutor`（命名：`sqlMonitorExecutor`）
  - `MdcMonitor` / `MdcMonitorScheduler`
  - `UniversalSlowSqlInterceptor`
- **关键点**：
  - `TaskDecorator` 使用命名 Bean + `@Qualifier`，避免与业务方全局 `TaskDecorator` 冲突

### 4.2 `com.hyw.boot.config`

#### `SlowSqlProperties`
- **职责**：配置聚合与校验、动态刷新、监听器通知
- **配置分组**：
  - 基本开关与阈值：`enabled/slowThreshold/criticalThreshold`
  - 采样日志：`logEnabled/sampleRate`
  - 限制：`maxSqlLength/maxCacheSize/dbTypeCacheSeconds`
  - `SensitiveConfig`：脱敏配置
  - `PoolConfig`：线程池配置
  - `MdcConfig`：MDC 监控配置
  - `MetricsConfig`：Micrometer 指标策略（是否包含 sqlId、是否启用直方图等）

### 4.3 `com.hyw.boot.interceptor`

#### `UniversalSlowSqlInterceptor`
- **职责**：MyBatis 插件入口，负责计时、异步提交、熔断降级、确定性采样
- **关键点**：
  - 异步化：`sqlMonitorExecutor.submit(...)`
  - 过载保护：线程池拒绝即丢弃监控任务，记录 rejected 计数
  - 熔断：`AtomicReference<CircuitBreakerState>` 确保状态转换原子性
  - 采样：Murmur3 对 `sqlId` 做确定性采样，结果缓存（Caffeine）

### 4.4 `com.hyw.boot.interceptor.handler`

#### `SqlInfoExtractor`
- **职责**：从 MyBatis Invocation 中提取 `SqlInfo`（SQL、参数、表名、SQL 类型、where、dbType、traceId/userId 等）
- **关键点**：
  - `maxSqlLength` 截断
  - 脱敏器 `SqlSensitiveFilter`
  - 解析器 `SqlParser`

#### `SqlMetricsHandler`
- **职责**：
  - 慢 SQL 日志/严重告警输出
  - 回调 SPI：`SlowSqlHandler`
  - Micrometer 指标上报（Timer/Counter）
- **关键点（已优化）**：
  - 默认不将 `sqlId` 作为 tag（避免高基数）
  - 默认使用 `publishPercentileHistogram`（推荐 Prometheus 场景）

#### `SqlMonitorScheduler`
- **职责**：定时输出监控自身统计（总数、慢/严重慢、拒绝、缓存大小等）

#### `DatabaseTypeDetector`
- **职责**：检测并缓存 dbType
- **策略**：
  - 优先读取 MyBatis `databaseId`
  - 回退遍历 `ApplicationContext` 中所有 `DataSource` Bean 并从 JDBC URL 推断
  - double-check + 缓存有效期减少反射开销

### 4.5 `com.hyw.boot.filter`

#### `SqlSensitiveFilter`
- **职责**：对 SQL 字符串进行脱敏
- **能力**：
  - 敏感字段：`field='value'` / `field="value"` / `field=123` / `field IN (...)`
  - 敏感表：对 INSERT/UPDATE/WHERE 做“全脱敏”策略
  - 手机号、身份证号脱敏

### 4.6 `com.hyw.boot.parser`

#### `SqlParser`（接口）
- **职责**：抽象 SQL 解析能力，输出统一 `SqlParseResult`

#### `JSqlParser`（实现）
- **职责**：基于第三方 JSqlParser 解析 SQL
- **输出**：SQL 类型、表名、where、join/subquery、order by、limit、columns 等

### 4.7 `com.hyw.boot.monitor`

#### `MdcMonitor`
- **职责**：采样检查异步线程中 MDC keys 是否存在，统计 hit/miss

#### `MdcMonitorScheduler`
- **职责**：定时输出 MDC 命中率并在低于阈值时告警

### 4.8 `com.hyw.boot.decorator`

#### `EnhancedMdcTaskDecorator`
- **职责**：将提交任务时的 MDC 上下文复制到异步线程执行，执行后恢复

### 4.9 `com.hyw.boot.handler`（SPI）

#### `SlowSqlHandler`
- **职责**：慢 SQL 扩展点
- **调用时机**：当识别为慢 SQL 时，`SqlMetricsHandler` 回调
- **线程模型**：在 `sqlMonitorExecutor` 异步线程中执行，要求实现方线程安全、快速（必要时再异步/入队）

### 4.10 `com.hyw.boot.model`

#### `SqlInfo`
- **职责**：内部数据载体（SQL 明细、解析结果、脱敏 SQL、dbType、traceId/userId 等）

#### `SlowSqlLog`
- **职责**：输出/回调的慢 SQL 日志模型

## 5. 关键设计与边界说明

- **性能优先**：监控逻辑不阻塞业务线程；队列满丢弃；熔断降级
- **指标高基数控制**：默认聚合维度不含 `sqlId`；如需细粒度可配置开启
- **脱敏策略**：基于 SQL 字符串正则，覆盖常见场景但不保证 100% 语义完整；强合规场景建议结合参数层脱敏

## 6. 对外可视为“API”的点（使用方）

- 配置项：`SlowSqlProperties`（见部署文档）
- 扩展点：实现 `SlowSqlHandler` 并注册为 Spring Bean
- 指标：
  - `sql.execution.time`（Timer）
  - `sql.slow.count`（Counter）

