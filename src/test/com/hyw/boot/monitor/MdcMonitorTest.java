package com.hyw.boot.monitor;

import com.hyw.boot.config.SlowSqlProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import static org.junit.jupiter.api.Assertions.*;

/**
 * MdcMonitor 单元测试
 */
class MdcMonitorTest {

    private MdcMonitor monitor;
    private SlowSqlProperties properties;

    @BeforeEach
    void setUp() {
        properties = new SlowSqlProperties();
        // 设置 100% 采样率以便测试
        properties.getMdc().setMonitorRate(1.0);
        monitor = new MdcMonitor(properties);
        MDC.clear();
    }

    @Test
    @DisplayName("所有 MDC keys 存在时记录为命中")
    void allKeysPresent() {
        for (String key : properties.getMdc().getMdcKeys()) {
            MDC.put(key, "test-value");
        }

        monitor.recordMdcStatus();
        MdcMonitor.MdcStats stats = monitor.getStats();

        assertEquals(1, stats.getTotal());
        assertEquals(1, stats.getHit());
        assertEquals(0, stats.getMiss());
        assertEquals(100.0, stats.getHitRate());
    }

    @Test
    @DisplayName("MDC keys 缺失时记录为未命中")
    void keysMissing() {
        // 不设置任何 MDC key
        monitor.recordMdcStatus();
        MdcMonitor.MdcStats stats = monitor.getStats();

        assertEquals(1, stats.getTotal());
        assertEquals(0, stats.getHit());
        assertEquals(1, stats.getMiss());
    }

    @Test
    @DisplayName("getAndResetStats 原子性获取并重置")
    void getAndResetStats() {
        monitor.recordMdcStatus();
        monitor.recordMdcStatus();

        MdcMonitor.MdcStats stats = monitor.getAndResetStats();
        assertEquals(2, stats.getTotal());

        // 重置后应为0
        MdcMonitor.MdcStats after = monitor.getStats();
        assertEquals(0, after.getTotal());
        assertEquals(0, after.getHit());
        assertEquals(0, after.getMiss());
    }

    @Test
    @DisplayName("部分 MDC keys 存在时记录为未命中")
    void partialKeys() {
        MDC.put("traceId", "trace-123");
        // 其他 keys 未设置

        monitor.recordMdcStatus();
        MdcMonitor.MdcStats stats = monitor.getStats();

        assertEquals(0, stats.getHit());
        assertEquals(1, stats.getMiss());
        assertFalse(stats.getMissByKey().isEmpty());
    }

    @Test
    @DisplayName("MdcStats.getHitRate 在无采样时返回 100%")
    void hitRateWhenNoSamples() {
        MdcMonitor.MdcStats stats = monitor.getStats();
        assertEquals(100.0, stats.getHitRate());
    }
}
