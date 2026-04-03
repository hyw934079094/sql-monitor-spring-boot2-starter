# 配置项对照表

> 配置前缀：`hyw.sql.monitor`  
> Java 类：`com.hyw.boot.config.SlowSqlProperties`

---

## 1. 基础配置

| application.yml key | Java 字段 | 类型 | 默认值 | 解释 | 生产建议 |
|---|---|---|---|---|---|
| `hyw.sql.monitor.enabled` | `enabled` | `boolean` | `true` | 总开关，关闭后拦截器直接放行 | 出现异常时可快速关闭止血 |
| `hyw.sql.monitor.slow-threshold` | `slowThreshold` | `long` | `1000` | 慢 SQL 阈值（ms），超过则 warn 日志 + 回调 handler | 核心链路建议 500~1000；离线任务可放宽到 3000~5000 |
| `hyw.sql.monitor.critical-threshold` | `criticalThreshold` | `long` | `5000` | 严重慢 SQL 阈值（ms），超过则 error 日志 | 建议 ≥ slowThreshold×2；校验逻辑自动修正 |
| `hyw.sql.monitor.log-enabled` | `logEnabled` | `boolean` | `false` | 是否启用采样日志（开启后按 sampleRate 输出 SQL 明细） | 高并发下建议关闭或配合极低采样率 |
| `hyw.sql.monitor.sample-rate` | `sampleRate` | `double` | `0.01` | 采样率 0~1；基于 Murmur3 Hash 确定性采样（同一 sqlId 结果稳定） | 高并发：0.001~0.01；排障时可临时调高 |
| `hyw.sql.monitor.max-sql-length` | `maxSqlLength` | `int` | `2000` | 日志中 SQL 文本最大字符长度，超出截断 | 一般保持默认；复杂 SQL 场景可调至 5000 |
| `hyw.sql.monitor.max-cache-size` | `maxCacheSize` | `int` | `1000` | Caffeine 缓存（Timer/Counter/采样结果）的最大条数 | 按项目 SQL 种类数调整；大型项目可调至 3000~5000 |
| `hyw.sql.monitor.db-type-cache-seconds` | `dbTypeCacheSeconds` | `int` | `60` | 数据库类型检测结果缓存有效期（秒） | 一般保持默认；DB 类型极少变化 |

**校验规则**：
- `slowThreshold ≤ 0` → 重置为 `1000`
- `criticalThreshold < slowThreshold` → 重置为 `slowThreshold × 2`
- `sampleRate` 自动 clamp 到 `[0, 1]`
- `maxSqlLength < 100` → 重置为 `100`
- `maxCacheSize < 100` → 重置为 `100`
- `dbTypeCacheSeconds < 1` → 重置为 `1`

---

## 2. 脱敏配置（sensitive）

> Java 内部类：`SlowSqlProperties.SensitiveConfig`

| application.yml key | Java 字段 | 类型 | 默认值 | 解释 | 生产建议 |
|---|---|---|---|---|---|
| `hyw.sql.monitor.sensitive.enabled` | `sensitive.enabled` | `boolean` | `true` | 脱敏总开关 | 生产环境强烈建议开启 |
| `hyw.sql.monitor.sensitive.mask-char` | `sensitive.maskChar` | `String` | `"*"` | 脱敏替换字符 | 保持默认即可 |
| `hyw.sql.monitor.sensitive.mask-length` | `sensitive.maskLength` | `int` | `4` | 前后缀保留字符数 & 掩码长度 | 保持默认即可；值越大保留越多原文 |
| `hyw.sql.monitor.sensitive.sensitive-fields` | `sensitive.sensitiveFields` | `List<String>` | `[password, pwd, secret, token, id_card, idcard, phone, mobile, email, bank_card, credit_card]` | 敏感字段名列表（正则匹配 SQL 中的 `field=value`） | 按业务补充；如 `salary`、`address` 等 |
| `hyw.sql.monitor.sensitive.sensitive-tables` | `sensitive.sensitiveTables` | `List<String>` | `[user, account, payment, customer]` | 敏感表名列表（命中后对整条 SQL 做激进全脱敏） | 按业务补充；注意表名大小写不敏感 |

**脱敏覆盖范围**：
- 敏感字段 `=` 赋值（单引号/双引号/无引号数字/`IN(...)` 子句）
- 敏感表的 `INSERT VALUES` / `SET` / `WHERE` 值
- 手机号（`1[3-9]xxxxxxxxx`，带边界断言避免误匹配数字常量）
- 身份证号（18位，含末位 X）

---

## 3. 线程池配置（pool）

> Java 内部类：`SlowSqlProperties.PoolConfig`  
> 对应 Spring Bean：`sqlMonitorExecutor`（`ThreadPoolTaskExecutor`）

| application.yml key | Java 字段 | 类型 | 默认值 | 解释 | 生产建议 |
|---|---|---|---|---|---|
| `hyw.sql.monitor.pool.core-size` | `pool.coreSize` | `int` | `2` | 核心线程数 | 低并发保持默认；高并发（QPS>1w）可调至 4~8 |
| `hyw.sql.monitor.pool.max-size` | `pool.maxSize` | `int` | `4` | 最大线程数 | 建议 ≤ CPU 核数；校验自动修正 ≥ coreSize |
| `hyw.sql.monitor.pool.queue-capacity` | `pool.queueCapacity` | `int` | `1000` | 任务队列容量 | 高并发建议 2000~5000；队列满则丢弃监控任务 |
| `hyw.sql.monitor.pool.keep-alive-seconds` | `pool.keepAliveSeconds` | `int` | `60` | 非核心线程空闲存活时间（秒） | 保持默认即可 |

**校验规则**：
- `coreSize < 1` → 重置为 `1`
- `maxSize < coreSize` → 重置为 `coreSize`
- `queueCapacity < 100` → 重置为 `100`
- `keepAliveSeconds < 10` → 重置为 `10`

**关键行为**：拒绝策略为 `AbortPolicy`，队列满时抛出 `TaskRejectedException`，由拦截器捕获并丢弃（不阻塞业务线程），同时递增 rejected 计数。

---

## 4. MDC 传递监控配置（mdc）

> Java 内部类：`SlowSqlProperties.MdcConfig`

| application.yml key | Java 字段 | 类型 | 默认值 | 解释 | 生产建议 |
|---|---|---|---|---|---|
| `hyw.sql.monitor.mdc.enabled` | `mdc.enabled` | `boolean` | `true` | MDC 传递监控开关（关闭后不检测 MDC 命中率） | 接入链路追踪时建议开启 |
| `hyw.sql.monitor.mdc.monitor-rate` | `mdc.monitorRate` | `double` | `0.01` | MDC 命中率检测采样率（0~1） | 保持默认即可；排障时可临时调高 |
| `hyw.sql.monitor.mdc.alert-threshold` | `mdc.alertThreshold` | `double` | `99.5` | 命中率低于该值（%）时输出告警日志 | 保持默认；若链路系统稳定可调至 99.9 |
| `hyw.sql.monitor.mdc.mdc-keys` | `mdc.mdcKeys` | `List<String>` | `[traceId, spanId, userId, requestId, clientIp]` | 需要在异步线程中传递并检测的 MDC keys | 按实际链路追踪框架调整 |

---

## 5. Micrometer 指标配置（metrics）

> Java 内部类：`SlowSqlProperties.MetricsConfig`  
> 前提：业务工程需存在 `MeterRegistry` Bean（通过 `spring-boot-starter-actuator` 引入）

| application.yml key | Java 字段 | 类型 | 默认值 | 解释 | 生产建议 |
|---|---|---|---|---|---|
| `hyw.sql.monitor.metrics.enabled` | `metrics.enabled` | `boolean` | `true` | 指标上报总开关（关闭后不注册任何 Timer/Counter） | 无 MeterRegistry 时自动跳过 |
| `hyw.sql.monitor.metrics.include-sql-id` | `metrics.includeSqlId` | `boolean` | `false` | 是否将 `sqlId`（MyBatis MappedStatement ID）作为 Micrometer tag | **强烈建议保持 false**；大型项目 sqlId 可达数千，开启会导致时间序列爆炸 |
| `hyw.sql.monitor.metrics.percentile-histogram` | `metrics.percentileHistogram` | `boolean` | `true` | 是否使用服务端直方图（Prometheus `histogram_quantile` 聚合） | Prometheus 场景推荐 true；其他后端按需 |
| `hyw.sql.monitor.metrics.client-percentiles` | `metrics.clientPercentiles` | `double[]` | `[0.5, 0.95, 0.99]` | 客户端百分位数（仅 `percentileHistogram=false` 时生效） | 非 Prometheus 场景使用 |

**上报的指标**：

| 指标名 | 类型 | tag 维度 | 说明 |
|---|---|---|---|
| `sql.execution.time` | Timer | `sqlType`, `tables`, `dbType`[, `sqlId`] | SQL 执行耗时分布 |
| `sql.slow.count` | Counter | `sqlType`, `dbType`[, `sqlId`] | 慢 SQL 次数 |

> `sqlId` tag 仅在 `include-sql-id=true` 时存在。

---

## 6. 配置热更新支持

以下配置项支持运行时热更新（通过 `refreshConfig()` 或 `mergeProperties()`）：

| 配置项 | 支持热更新 |
|---|---|
| `enabled` | ✅ |
| `slow-threshold` | ✅ |
| `critical-threshold` | ✅ |
| `log-enabled` | ✅ |
| `sample-rate` | ✅（变更后自动清空采样缓存） |
| `max-sql-length` | ✅ |
| `max-cache-size` | ✅ |
| `sensitive.*` | ❌（需重启，正则在 `@PostConstruct` 编译） |
| `pool.*` | ❌（线程池在启动时创建） |
| `mdc.monitor-rate` | ✅ |
| `mdc.alert-threshold` | ✅ |
| `mdc.mdc-keys` | ❌（需重启） |
| `metrics.*` | ❌（指标策略在首次注册时确定） |

---

## 7. 完整 YAML 示例（带注释）

```yaml
hyw:
  sql:
    monitor:
      # ===== 基础 =====
      enabled: true                       # 总开关
      slow-threshold: 1000               # 慢SQL阈值(ms)
      critical-threshold: 5000           # 严重慢SQL阈值(ms)
      log-enabled: false                 # 采样日志开关
      sample-rate: 0.01                  # 采样率(0~1)
      max-sql-length: 2000              # SQL最大记录长度
      max-cache-size: 1000              # 缓存最大条数
      db-type-cache-seconds: 60         # DB类型缓存时间(s)

      # ===== 脱敏 =====
      sensitive:
        enabled: true                    # 脱敏开关
        mask-char: "*"                   # 脱敏字符
        mask-length: 4                   # 前后缀保留长度
        sensitive-fields:                # 敏感字段名
          - password
          - pwd
          - secret
          - token
          - id_card
          - idcard
          - phone
          - mobile
          - email
          - bank_card
          - credit_card
        sensitive-tables:                # 敏感表名
          - user
          - account
          - payment
          - customer

      # ===== 线程池 =====
      pool:
        core-size: 2                     # 核心线程数
        max-size: 4                      # 最大线程数
        queue-capacity: 1000             # 队列容量(满则丢弃)
        keep-alive-seconds: 60           # 空闲存活时间(s)

      # ===== MDC =====
      mdc:
        enabled: true                    # MDC监控开关
        monitor-rate: 0.01               # MDC检测采样率
        alert-threshold: 99.5            # 命中率告警阈值(%)
        mdc-keys:                        # 传递的MDC keys
          - traceId
          - spanId
          - userId
          - requestId
          - clientIp

      # ===== Micrometer =====
      metrics:
        enabled: true                    # 指标上报开关
        include-sql-id: false            # sqlId作为tag(高基数警告!)
        percentile-histogram: true       # 服务端直方图(推荐)
        # client-percentiles:            # 客户端百分位(histogram=false时)
        #   - 0.5
        #   - 0.95
        #   - 0.99
```
