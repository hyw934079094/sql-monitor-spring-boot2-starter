package com.hyw.boot.autoconfigure;

import com.hyw.boot.config.SlowSqlProperties;
import com.hyw.boot.filter.SqlSensitiveFilter;
import com.hyw.boot.interceptor.UniversalSlowSqlInterceptor;
import com.hyw.boot.monitor.MdcMonitor;
import com.hyw.boot.parser.SqlParser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.task.TaskDecorator;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SlowSqlAutoConfiguration 集成测试
 *
 * <p>使用 ApplicationContextRunner 模拟 Spring Boot 自动装配，
 * 验证各 Bean 的条件装配逻辑。</p>
 */
class SlowSqlAutoConfigurationTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(
                    DataSourceAutoConfiguration.class,
                    SlowSqlAutoConfiguration.class
            ))
            .withPropertyValues(
                    "spring.datasource.url=jdbc:h2:mem:testdb",
                    "spring.datasource.driver-class-name=org.h2.Driver"
            );

    @Test
    @DisplayName("默认配置下所有核心 Bean 正确注册")
    void allBeansRegistered() {
        contextRunner.run(context -> {
            assertThat(context).hasSingleBean(SlowSqlProperties.class);
            assertThat(context).hasSingleBean(SqlSensitiveFilter.class);
            assertThat(context).hasSingleBean(SqlParser.class);
            assertThat(context).hasSingleBean(MdcMonitor.class);
            assertThat(context).hasBean("sqlMonitorExecutor");
            assertThat(context).hasBean("sqlMonitorMdcTaskDecorator");
            assertThat(context).hasSingleBean(UniversalSlowSqlInterceptor.class);
        });
    }

    @Test
    @DisplayName("TaskDecorator 使用专属命名，不影响消费方自定义 Bean")
    void taskDecoratorIsNamedBean() {
        contextRunner.run(context -> {
            // 验证 sqlMonitorMdcTaskDecorator 存在
            assertThat(context).hasBean("sqlMonitorMdcTaskDecorator");
            TaskDecorator decorator = (TaskDecorator) context.getBean("sqlMonitorMdcTaskDecorator");
            assertThat(decorator).isNotNull();
        });
    }

    @Test
    @DisplayName("hyw.sql.monitor.enabled=false 时不注册任何 Bean")
    void disabledConfiguration() {
        contextRunner
                .withPropertyValues("hyw.sql.monitor.enabled=false")
                .run(context -> {
                    assertThat(context).doesNotHaveBean(UniversalSlowSqlInterceptor.class);
                    assertThat(context).doesNotHaveBean(SqlSensitiveFilter.class);
                });
    }

    @Test
    @DisplayName("MDC 监控可通过配置关闭")
    void mdcDisabled() {
        contextRunner
                .withPropertyValues("hyw.sql.monitor.mdc.enabled=false")
                .run(context -> {
                    assertThat(context).hasSingleBean(MdcMonitor.class);
                    // MdcMonitorScheduler 不应被注册
                    assertThat(context).doesNotHaveBean("mdcMonitorScheduler");
                });
    }

    @Test
    @DisplayName("自定义 slowThreshold 配置生效")
    void customSlowThreshold() {
        contextRunner
                .withPropertyValues("hyw.sql.monitor.slow-threshold=2000")
                .run(context -> {
                    SlowSqlProperties props = context.getBean(SlowSqlProperties.class);
                    assertThat(props.getSlowThreshold()).isEqualTo(2000);
                });
    }

    @Test
    @DisplayName("线程池配置生效")
    void poolConfiguration() {
        contextRunner
                .withPropertyValues(
                        "hyw.sql.monitor.pool.core-size=4",
                        "hyw.sql.monitor.pool.max-size=8",
                        "hyw.sql.monitor.pool.queue-capacity=2000"
                )
                .run(context -> {
                    ThreadPoolTaskExecutor executor =
                            (ThreadPoolTaskExecutor) context.getBean("sqlMonitorExecutor");
                    assertThat(executor.getCorePoolSize()).isEqualTo(4);
                    assertThat(executor.getMaxPoolSize()).isEqualTo(8);
                });
    }

    @Test
    @DisplayName("Metrics 配置默认不包含 sqlId")
    void metricsDefaultConfig() {
        contextRunner.run(context -> {
            SlowSqlProperties props = context.getBean(SlowSqlProperties.class);
            assertThat(props.getMetrics().isIncludeSqlId()).isFalse();
            assertThat(props.getMetrics().isPercentileHistogram()).isTrue();
        });
    }
}
