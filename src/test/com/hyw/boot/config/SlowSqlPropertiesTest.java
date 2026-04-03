package com.hyw.boot.config;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Properties;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/**
 * SlowSqlProperties 单元测试
 */
class SlowSqlPropertiesTest {

    private SlowSqlProperties props;

    @BeforeEach
    void setUp() {
        props = new SlowSqlProperties();
        props.init();
    }

    // ====== 默认值验证 ======

    @Test
    @DisplayName("默认配置值正确")
    void defaultValues() {
        assertTrue(props.isEnabled());
        assertEquals(1000, props.getSlowThreshold());
        assertEquals(5000, props.getCriticalThreshold());
        assertFalse(props.isLogEnabled());
        assertEquals(0.01, props.getSampleRate());
        assertEquals(2000, props.getMaxSqlLength());
        assertEquals(1000, props.getMaxCacheSize());
        assertEquals(60, props.getDbTypeCacheSeconds());
    }

    @Test
    @DisplayName("默认线程池配置正确")
    void defaultPoolConfig() {
        SlowSqlProperties.PoolConfig pool = props.getPool();
        assertEquals(2, pool.getCoreSize());
        assertEquals(4, pool.getMaxSize());
        assertEquals(1000, pool.getQueueCapacity());
        assertEquals(60, pool.getKeepAliveSeconds());
    }

    @Test
    @DisplayName("默认 MDC 配置正确")
    void defaultMdcConfig() {
        SlowSqlProperties.MdcConfig mdc = props.getMdc();
        assertTrue(mdc.isEnabled());
        assertEquals(0.01, mdc.getMonitorRate());
        assertEquals(99.5, mdc.getAlertThreshold());
        assertFalse(mdc.getMdcKeys().isEmpty());
    }

    @Test
    @DisplayName("默认 Metrics 配置正确")
    void defaultMetricsConfig() {
        SlowSqlProperties.MetricsConfig metrics = props.getMetrics();
        assertTrue(metrics.isEnabled());
        assertFalse(metrics.isIncludeSqlId());
        assertTrue(metrics.isPercentileHistogram());
    }

    // ====== 配置校验 ======

    @Test
    @DisplayName("slowThreshold 为负数时自动修正")
    void negativeSlowThresholdCorrected() {
        props.setSlowThreshold(-1);
        props.init();
        assertEquals(1000, props.getSlowThreshold());
    }

    @Test
    @DisplayName("criticalThreshold 小于 slowThreshold 时自动修正")
    void criticalThresholdAutoCorrect() {
        props.setSlowThreshold(2000);
        props.setCriticalThreshold(1000);
        props.init();
        assertEquals(4000, props.getCriticalThreshold());
    }

    @Test
    @DisplayName("sampleRate 超出 [0,1] 范围时自动修正")
    void sampleRateClamped() {
        props.setSampleRate(1.5);
        props.init();
        assertEquals(1.0, props.getSampleRate());

        props.setSampleRate(-0.5);
        props.init();
        assertEquals(0.0, props.getSampleRate());
    }

    @Test
    @DisplayName("maxSqlLength 太小时自动修正")
    void maxSqlLengthMinimum() {
        props.setMaxSqlLength(10);
        props.init();
        assertEquals(100, props.getMaxSqlLength());
    }

    @Test
    @DisplayName("线程池 maxSize 小于 coreSize 时自动修正")
    void poolMaxSizeCorrected() {
        props.getPool().setCoreSize(4);
        props.getPool().setMaxSize(2);
        props.init();
        assertEquals(4, props.getPool().getMaxSize());
    }

    // ====== mergeProperties ======

    @Test
    @DisplayName("mergeProperties 正确合并部分配置")
    void mergePropertiesPartial() {
        Properties newProps = new Properties();
        newProps.setProperty("slowThreshold", "3000");
        newProps.setProperty("sampleRate", "0.5");

        props.mergeProperties(newProps);
        assertEquals(3000, props.getSlowThreshold());
        assertEquals(0.5, props.getSampleRate());
        // 未指定的属性保持不变
        assertTrue(props.isEnabled());
    }

    // ====== 配置变更监听 ======

    @Test
    @DisplayName("配置变更时通知监听器")
    void configChangeNotifiesListener() {
        AtomicBoolean notified = new AtomicBoolean(false);
        props.addListener((oldConfig, newConfig) -> notified.set(true));

        Properties newProps = new Properties();
        newProps.setProperty("slowThreshold", "5000");
        props.mergeProperties(newProps);

        assertTrue(notified.get());
    }

    @Test
    @DisplayName("配置未变更时不通知监听器")
    void noChangeDoesNotNotify() {
        AtomicBoolean notified = new AtomicBoolean(false);
        props.addListener((oldConfig, newConfig) -> notified.set(true));

        // 重新合并相同配置
        Properties newProps = new Properties();
        newProps.setProperty("slowThreshold", "1000");
        props.mergeProperties(newProps);

        assertFalse(notified.get());
    }

    // ====== Snapshot ======

    @Test
    @DisplayName("SlowSqlConfigSnapshot 值对象比较正确")
    void snapshotEquality() {
        SlowSqlProperties.SlowSqlConfigSnapshot s1 =
                new SlowSqlProperties.SlowSqlConfigSnapshot(true, 1000, 5000, false, 0.01, 2000, 1000);
        SlowSqlProperties.SlowSqlConfigSnapshot s2 =
                new SlowSqlProperties.SlowSqlConfigSnapshot(true, 1000, 5000, false, 0.01, 2000, 1000);
        assertEquals(s1, s2);
    }
}
