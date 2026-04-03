package com.hyw.boot.interceptor.handler;

import com.hyw.boot.model.SqlInfo;

/**
 * 指标记录抽象接口
 *
 * <p>隔离 Micrometer 依赖：核心拦截器通过此接口操作指标，
 * 不直接引用任何 Micrometer 类型。当 Micrometer 不在 classpath 上时，
 * 使用 NoOp 实现，避免 {@code NoClassDefFoundError}。</p>
 *
 * @author hyw
 * @version 2.0.0
 */
public interface MetricsRecorder {

    /**
     * 记录 SQL 执行时间指标
     *
     * @param sqlInfo SQL 详情
     * @param cost    执行耗时（毫秒）
     */
    void recordMetrics(SqlInfo sqlInfo, long cost);

    /**
     * 指标是否启用
     */
    boolean isEnabled();

    /**
     * 清理缓存
     */
    void invalidateAll();

    /**
     * 获取当前缓存大小（用于监控）
     */
    long estimatedCacheSize();

    /**
     * 空实现（无 Micrometer 时使用）
     */
    MetricsRecorder NOOP = new MetricsRecorder() {
        @Override
        public void recordMetrics(SqlInfo sqlInfo, long cost) { }

        @Override
        public boolean isEnabled() { return false; }

        @Override
        public void invalidateAll() { }

        @Override
        public long estimatedCacheSize() { return 0; }
    };
}
