# 部署 / 使用文档（接入、配置、最佳实践、排障）

本文档面向使用方工程，说明如何在 Spring Boot 项目中接入 `sql-monitor-spring-boot-starter`，如何配置、如何扩展以及生产最佳实践。

## 1. 适用范围与前置条件

- **JDK**：8+
- **Spring Boot**：2.x（推荐 2.7.x）
- **ORM**：MyBatis / MyBatis-Plus

> 说明：本 Starter 通过 MyBatis `Interceptor` 工作，因此只对 MyBatis 执行的 SQL 生效。

## 2. 依赖引入

在业务工程的 `pom.xml` 中引入：

```xml
<dependency>
    <groupId>com.hyw</groupId>
    <artifactId>sql-monitor-spring-boot-starter</artifactId>
    <version>2.0.0</version>
</dependency>
```

### 2.1 Micrometer（可选）

本 Starter 将 `micrometer-core` 声明为 **optional**：

- **如果你需要指标上报**：在业务工程引入 `spring-boot-starter-actuator`（或自行引入 micrometer 体系）
- **如果不需要指标**：无需引入，Starter 会自动跳过 metrics 上报

示例：

```xml
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-actuator</artifactId>
</dependency>
```

## 3. 开箱即用（零配置）

默认情况下：

- `hyw.sql.monitor.enabled=true`
- `slow-threshold=1000ms`，`critical-threshold=5000ms`
- 指标（metrics）默认启用但依赖 `MeterRegistry` 存在
- 默认**不**开启采样日志（`log-enabled=false`）

引入依赖即可生效，无需改动业务代码。

## 4. 配置项说明（application.yml）

> 配置前缀：`hyw.sql.monitor`

```yaml
hyw:
  sql:
    monitor:
      enabled: true
      slow-threshold: 1000
      critical-threshold: 5000
      log-enabled: false
      sample-rate: 0.01
      max-sql-length: 2000
      max-cache-size: 1000
      db-type-cache-seconds: 60

      sensitive:
        enabled: true
        mask-char: "*"
        mask-length: 4
        sensitive-fields:
          - password
          - token
          - phone
          - id_card
        sensitive-tables:
          - user
          - account

      pool:
        core-size: 2
        max-size: 4
        queue-capacity: 1000
        keep-alive-seconds: 60

      mdc:
        enabled: true
        monitor-rate: 0.01
        alert-threshold: 99.5
        mdc-keys:
          - traceId
          - spanId
          - userId
          - requestId
          - clientIp

      metrics:
        enabled: true
        include-sql-id: false
        percentile-histogram: true
        # client-percentiles: [0.5, 0.95, 0.99]   # 仅在 percentile-histogram=false 时生效
```

### 4.1 基础开关与阈值

- `enabled`
  - **作用**：总开关
  - **建议**：如出现异常，可快速通过配置关闭

- `slow-threshold` / `critical-threshold`
  - **作用**：慢 SQL 与严重慢 SQL 阈值
  - **建议**：
    - 先以 1000/5000ms 起步
    - 按业务场景调优：核心链路可更严格，离线任务可更宽松

### 4.2 采样日志

- `log-enabled`
  - **作用**：是否启用采样（用于输出更多 SQL 信息）
  - **注意**：开启后会增加解析/脱敏开销

- `sample-rate`
  - **作用**：采样率 0~1（确定性采样，同一 `sqlId` 在采样率不变时结果稳定）
  - **建议**：高并发环境建议从 `0.001 ~ 0.01` 起步

### 4.3 脱敏（sensitive）

- `sensitive.enabled`：脱敏总开关
- `mask-char`：脱敏字符
- `mask-length`：前后缀保留长度（也用于生成脱敏掩码长度）
- `sensitive-fields`：敏感字段名列表（用于正则脱敏）
- `sensitive-tables`：敏感表名（命中后使用更激进的全脱敏策略）

> 说明：脱敏是基于 SQL 字符串的正则处理，覆盖常见场景（=、IN、手机号、身份证），但不保证对所有动态 SQL 100% 完整。

### 4.4 线程池（pool）

监控任务在独立线程池 `sqlMonitorExecutor` 中执行：

- `core-size` / `max-size`
- `queue-capacity`
- `keep-alive-seconds`

**关键行为**：队列满时任务会被拒绝并丢弃（不阻塞业务线程），组件会记录 rejected 计数。

建议：

- 高并发下适当增大 `queue-capacity`
- 若监控任务中有外部 IO（比如 SlowSqlHandler 写 ES/MQ），建议 handler 自己再异步入队，避免占满监控线程池

### 4.5 MDC 传递与监控（mdc）

- `mdc.enabled`
  - **作用**：启用 MDC 传递命中率监控

- `mdc.monitor-rate`
  - **作用**：抽样检查 MDC 是否正确传递的概率

- `mdc.alert-threshold`
  - **作用**：命中率低于该阈值时告警（日志）

- `mdc.mdc-keys`
  - **作用**：需要在异步线程中传递的 MDC keys

## 5. 指标说明（metrics）

若业务工程存在 `MeterRegistry`，且 `metrics.enabled=true`：

- Timer：`sql.execution.time`
- Counter：`sql.slow.count`

### 5.1 Tag 策略与高基数说明

- 默认 tag：`sqlType`、`tables`、`dbType`
- `include-sql-id=false`（默认）：**强烈推荐**，可避免大规模项目中 `sqlId` 造成时间序列爆炸
- 若你确实需要按 `sqlId` 定位：可以 `include-sql-id=true`，但建议仅在小型项目或临时排障阶段开启

### 5.2 Percentile 策略

- 默认：`percentile-histogram=true`（建议 Prometheus 场景）
- 若你使用的监控后端不适配直方图，可设置：

```yaml
hyw:
  sql:
    monitor:
      metrics:
        percentile-histogram: false
        # client-percentiles: [0.5, 0.95, 0.99]
```

## 6. 扩展：自定义慢 SQL 处理（SlowSqlHandler SPI）

实现接口并注册 Spring Bean：

```java
@Component
@Order(1)
public class MySlowSqlHandler implements SlowSqlHandler {
    @Override
    public void handle(SlowSqlLog slowSqlLog) {
        // 例如：入 MQ / 写 ES / 告警
    }
}
```

注意事项：

- 回调在 **sqlMonitorExecutor 异步线程**中执行
- handler 应：
  - 线程安全
  - 尽量快（避免阻塞监控线程池）
  - 若包含外部 IO，建议再异步/缓冲

## 7. 生产最佳实践

- **先小流量验证**：
  - 先在测试/预发开启
  - 观察线程池拒绝数、日志量、CPU 占用

- **高并发默认配置建议**：
  - `log-enabled=false`
  - `sample-rate` 从 `0.001 ~ 0.01` 起步
  - `metrics.include-sql-id=false`

- **日志建议**：
  - 慢 SQL 日志建议由业务方使用异步 appender（如 Logback AsyncAppender）
  - 生产环境不要将该包整体设置为 DEBUG

- **熔断与降级**：
  - 当监控处理异常连续达到阈值会降级，仅保留计数
  - 这是“保护业务”的设计，出现降级请排查 handler/解析/脱敏的异常

## 8. 常见问题（FAQ）

### 8.1 引入后不生效

排查：

- 是否使用 MyBatis / MyBatis-Plus（非 JDBC Template / JPA）
- 是否设置了 `hyw.sql.monitor.enabled=false`
- 是否存在多个 `SqlSessionFactory` 或自定义 MyBatis 配置导致插件未加载（需要确认 MyBatis 插件链）

### 8.2 指标没有上报

- 是否引入 `spring-boot-starter-actuator` 并暴露 `MeterRegistry`
- `metrics.enabled` 是否为 true

### 8.3 线程池拒绝数增加

- handler 是否做了外部 IO 阻塞
- 是否需要增大 `pool.max-size` / `queue-capacity`
- 是否开启了过高的采样率或过低阈值导致慢 SQL 明细太多

## 9. 验证与回归

- 项目已提供单测/集成测试：执行

```bash
mvn test
```

