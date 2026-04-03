package com.hyw.boot.interceptor.handler;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.hyw.boot.config.SlowSqlProperties;
import com.hyw.boot.model.SqlInfo;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

public class MicrometerMetricsRecorder implements MetricsRecorder {

    private static final int TABLES_TAG_MAX_LENGTH = 50;
    private static final String UNKNOWN_DB_TYPE = "unknown";

    private final SlowSqlProperties properties;
    private final MeterRegistry meterRegistry;
    private final Cache<String, Timer> timerCache;
    private final Cache<String, Counter> counterCache;

    public MicrometerMetricsRecorder(SlowSqlProperties properties, MeterRegistry meterRegistry) {
        this.properties = properties;
        this.meterRegistry = meterRegistry;
        int max = properties.getMaxCacheSize();
        this.timerCache = Caffeine.newBuilder().maximumSize(max).expireAfterAccess(30, TimeUnit.MINUTES).build();
        this.counterCache = Caffeine.newBuilder().maximumSize(max).expireAfterAccess(30, TimeUnit.MINUTES).build();
    }

    @Override
    public boolean isEnabled() {
        return properties.getMetrics().isEnabled();
    }

    @Override
    public void recordMetrics(SqlInfo sqlInfo, long cost) {
        if (!isEnabled()) return;
        SlowSqlProperties.MetricsConfig mc = properties.getMetrics();
        String dbType = sqlInfo.getDbType() != null ? sqlInfo.getDbType() : UNKNOWN_DB_TYPE;
        String tablesTag = truncateTables(sqlInfo.getTables());
        String sqlType = sqlInfo.getSqlType() != null ? sqlInfo.getSqlType() : "unknown";
        boolean incId = mc.isIncludeSqlId();
        String safeId = sqlInfo.getSqlId() != null ? sqlInfo.getSqlId() : "unknown";

        String tKey = incId ? safeId + "_" + tablesTag + "_" + dbType : sqlType + "_" + tablesTag + "_" + dbType;
        Timer timer = timerCache.get(tKey, k -> {
            Timer.Builder b = Timer.builder("sql.execution.time").tags("sqlType", sqlType, "tables", tablesTag, "dbType", dbType);
            if (incId) b.tag("sqlId", safeId);
            if (mc.isPercentileHistogram()) b.publishPercentileHistogram();
            else b.publishPercentiles(mc.getClientPercentiles());
            return b.register(meterRegistry);
        });
        timer.record(Duration.ofMillis(cost));

        if (cost > properties.getSlowThreshold()) {
            String sKey = incId ? "slow_" + safeId + "_" + dbType : "slow_" + sqlType + "_" + dbType;
            Counter c = counterCache.get(sKey, k -> {
                Counter.Builder b = Counter.builder("sql.slow.count").tags("sqlType", sqlType, "dbType", dbType);
                if (incId) b.tag("sqlId", safeId);
                return b.register(meterRegistry);
            });
            c.increment();
        }
    }

    @Override
    public void invalidateAll() {
        timerCache.invalidateAll();
        counterCache.invalidateAll();
    }

    @Override
    public long estimatedCacheSize() {
        return timerCache.estimatedSize() + counterCache.estimatedSize();
    }

    private String truncateTables(List<String> tables) {
        if (tables == null || tables.isEmpty()) return "unknown";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < tables.size(); i++) {
            if (i > 0) sb.append(",");
            sb.append(tables.get(i));
        }
        String j = sb.toString();
        return j.length() > TABLES_TAG_MAX_LENGTH ? j.substring(0, TABLES_TAG_MAX_LENGTH) + "~" : j;
    }
}
