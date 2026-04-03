package com.hyw.boot.handler;

import com.hyw.boot.model.SlowSqlLog;

/**
 * 慢SQL处理器SPI接口
 *
 * <p>消费方实现此接口并注册为 Spring Bean，即可在检测到慢 SQL 时接收回调。
 * 典型用途：持久化到数据库、发送告警到钉钉/企业微信、写入 MQ 等。</p>
 *
 * <p><b>注意：</b>handle 方法在异步线程中执行，实现方需保证线程安全。</p>
 *
 * <p>支持多个实现，按 {@link org.springframework.core.annotation.Order @Order} 排序执行，
 * 每个 handler 异常隔离，不影响其他 handler。</p>
 *
 * @author hyw
 * @version 2.0.0
 */
public interface SlowSqlHandler {

    /**
     * 处理慢SQL日志
     *
     * @param slowSqlLog 慢SQL日志对象
     */
    void handle(SlowSqlLog slowSqlLog);
}
