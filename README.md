# SQL Monitor Spring Boot Starter

> 慢 SQL 监控 Spring Boot Starter（Spring Boot 2 + JDK 8）

## 功能特性

- **慢 SQL 自动检测**：基于 MyBatis 拦截器，自动拦截 `query`/`update`，记录执行耗时
- **异步非阻塞**：监控逻辑在独立线程池中执行，不阻塞业务主链路
- **SQL 脱敏**：自动对敏感字段、敏感表、手机号、身份证进行脱敏
- **Micrometer 指标**：可选集成 Micrometer，上报 Timer/Counter 到 Prometheus 等监控系统
- **熔断降级**：监控组件连续失败时自动降级，保障业务稳定
- **MDC 链路追踪**：异步线程自动传递 traceId、spanId 等 MDC 上下文
- **SPI 扩展**：实现 `SlowSqlHandler` 接口即可自定义慢 SQL 处理逻辑
- **配置热更新**：运行时动态调整阈值、采样率等配置

## 快速开始

### 1. 引入依赖

```xml
<dependency>
    <groupId>com.hyw</groupId>
    <artifactId>sql-monitor-spring-boot-starter</artifactId>
    <version>2.0.0</version>
</dependency>
```

### 2. 零配置即可使用

引入依赖后，默认启用慢 SQL 监控（阈值 1000ms）。无需任何代码改动。

### 3. 自定义配置（可选）

```yaml
hyw:
  sql:
    monitor:
      enabled: true                    # 是否启用（默认 true）
      slow-threshold: 1000            # 慢 SQL 阈值，单位 ms（默认 1000）
      critical-threshold: 5000        # 严重慢 SQL 阈值，单位 ms（默认 5000）
      log-enabled: false              # 是否启用采样日志（默认 false）
      sample-rate: 0.01               # 采样率 0~1（默认 0.01 即 1%）
      max-sql-length: 2000            # 日志中 SQL 最大长度（默认 2000）
      max-cache-size: 1000            # 缓存最大条数（默认 1000）
      db-type-cache-seconds: 60       # 数据库类型缓存时间（默认 60s）

      # 脱敏配置
      sensitive:
        enabled: true                 # 是否启用脱敏（默认 true）
        mask-char: "*"                # 脱敏字符（默认 *）
        mask-length: 4                # 前后缀保留长度（默认 4）
        sensitive-fields:             # 敏感字段名（默认含 password/phone/email 等）
          - password
          - phone
          - id_card
        sensitive-tables:             # 敏感表名（默认含 user/account/payment 等）
          - user
          - account

      # 线程池配置
      pool:
        core-size: 2                  # 核心线程数（默认 2）
        max-size: 4                   # 最大线程数（默认 4）
        queue-capacity: 1000          # 队列容量（默认 1000）
        keep-alive-seconds: 60        # 空闲线程存活时间（默认 60s）

      # MDC 传递监控
      mdc:
        enabled: true                 # 是否启用 MDC 监控（默认 true）
        monitor-rate: 0.01            # MDC 采样率（默认 1%）
        alert-threshold: 99.5         # MDC 传递成功率告警阈值（默认 99.5%）
        mdc-keys:                     # 需要传递的 MDC keys
          - traceId
          - spanId
          - userId
          - requestId
          - clientIp

      # Micrometer 指标配置
      metrics:
        enabled: true                 # 是否启用指标上报（默认 true）
        include-sql-id: false         # 是否将 sqlId 作为 tag（默认 false，防止高基数）
        percentile-histogram: true    # 是否使用服务端直方图（默认 true，推荐）
```

## 扩展：自定义慢 SQL 处理

实现 `SlowSqlHandler` 接口并注册为 Spring Bean：

```java
@Component
@Order(1)
public class DingTalkSlowSqlHandler implements SlowSqlHandler {
    @Override
    public void handle(SlowSqlLog slowSqlLog) {
        // 发送钉钉告警
        if (slowSqlLog.getCost() > 5000) {
            dingTalkService.send("严重慢SQL: " + slowSqlLog.getSqlId());
        }
    }
}
```

## 兼容性

| 组件 | 版本要求 |
|------|---------|
| JDK | 8+ |
| Spring Boot | 2.x（2.7.x 推荐） |
| MyBatis / MyBatis-Plus | 3.x |
| Micrometer | 可选（通过 spring-boot-starter-actuator 引入） |

## 注意事项

- **Micrometer 为可选依赖**：如需指标上报，请在消费方引入 `spring-boot-starter-actuator`
- **高基数警告**：`metrics.include-sql-id=true` 会将每个 SQL 语句 ID 作为 Micrometer tag，大型项目中可能产生数千条时间序列，请谨慎开启
- **线程池队列满**：队列满时监控任务会被丢弃（不阻塞业务），日志中会输出 rejected 统计
- **多数据源**：自动检测所有 DataSource Bean 的数据库类型
