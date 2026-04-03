package com.hyw.boot.interceptor.handler;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.hyw.boot.config.SlowSqlProperties;
import com.hyw.boot.handler.SlowSqlHandler;
import com.hyw.boot.model.SlowSqlLog;
import com.hyw.boot.model.SqlInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collections;
import java.util.List;

/**
 * SQL 指标处理器
 *
 * <p>负责慢 SQL 日志输出、SlowSqlHandler 回调、以及委托 {@link MetricsRecorder} 上报指标。
 * 本类不直接引用任何 Micrometer 类型，保证在 micrometer-core 不在 classpath 时也能正常加载。</p>
 *
 * @author hyw
 * @version 2.0.0
 */
public class SqlMetricsHandler {

    private static final Logger log = LoggerFactory.getLogger(SqlMetricsHandler.class);

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper()
            .disable(SerializationFeature.FAIL_ON_EMPTY_BEANS);

    private final SlowSqlProperties properties;
    private final MetricsRecorder metricsRecorder;
    private final List<SlowSqlHandler> slowSqlHandlers;

    public SqlMetricsHandler(SlowSqlProperties properties,
                             MetricsRecorder metricsRecorder,
                             List<SlowSqlHandler> slowSqlHandlers) {
        this.properties = properties;
        this.metricsRecorder = metricsRecorder != null ? metricsRecorder : MetricsRecorder.NOOP;
        this.slowSqlHandlers = slowSqlHandlers != null ? slowSqlHandlers : Collections.<SlowSqlHandler>emptyList();
    }

    /**
     * 处理 SQL 执行指标。
     *
     * @param sqlInfo    SQL 详情
     * @param sqlId      MyBatis MappedStatement ID
     * @param cost       执行耗时（毫秒）
     * @param error      执行异常，正常执行时为 null
     * @param methodName MyBatis Executor 方法名
     */
    public void handleSqlMetrics(SqlInfo sqlInfo, String sqlId,
                                 long cost, Exception error, String methodName) {
        if (cost > properties.getSlowThreshold()) {
            handleSlowSql(sqlInfo, sqlId, cost, error, methodName);
        }

        if (log.isDebugEnabled()) {
            log.debug("SQL执行 - {} - {}ms, 类型: {}, 表: {}, 数据库: {}",
                    sqlId, cost, sqlInfo.getSqlType(),
                    sqlInfo.getTables(), sqlInfo.getDbType());
        }

        metricsRecorder.recordMetrics(sqlInfo, cost);
    }

    /**
     * 构造慢 SQL 日志并按严重级别输出。
     */
    private void handleSlowSql(SqlInfo sqlInfo, String sqlId,
                               long cost, Exception error, String methodName) {
        SlowSqlLog logEntry = SlowSqlLog.builder()
                .timestamp(System.currentTimeMillis())
                .threadName(Thread.currentThread().getName())
                .sqlId(sqlId)
                .cost(cost)
                .method(methodName)
                .sqlType(sqlInfo.getSqlType())
                .tables(sqlInfo.getTables())
                .sql(sqlInfo.getFilteredSql())
                .params(sqlInfo.getParams())
                .hasJoin(sqlInfo.isHasJoin())
                .hasSubQuery(sqlInfo.isHasSubQuery())
                .whereCondition(sqlInfo.getWhereCondition())
                .hasError(error != null)
                .errorMessage(error != null ? error.getMessage() : null)
                .traceId(sqlInfo.getTraceId())
                .userId(sqlInfo.getUserId())
                .dbType(sqlInfo.getDbType())
                .build();

        if (cost > properties.getCriticalThreshold()) {
            log.error("严重慢SQL告警: {}", toJson(logEntry));
        } else {
            log.warn("慢SQL记录: {}", toJson(logEntry));
        }

        for (SlowSqlHandler handler : slowSqlHandlers) {
            try {
                handler.handle(logEntry);
            } catch (Exception e) {
                log.warn("SlowSqlHandler [{}] 执行失败: {}",
                        handler.getClass().getSimpleName(), e.getMessage());
            }
        }
    }

    private String toJson(Object obj) {
        try {
            return OBJECT_MAPPER.writeValueAsString(obj);
        } catch (Exception e) {
            return obj.toString();
        }
    }
}
