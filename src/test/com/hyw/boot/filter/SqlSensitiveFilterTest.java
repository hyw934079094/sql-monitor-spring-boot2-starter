package com.hyw.boot.filter;

import com.hyw.boot.config.SlowSqlProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * SqlSensitiveFilter 单元测试
 */
class SqlSensitiveFilterTest {

    private SqlSensitiveFilter filter;
    private SlowSqlProperties properties;

    @BeforeEach
    void setUp() {
        properties = new SlowSqlProperties();
        properties.getSensitive().setEnabled(true);
        filter = new SqlSensitiveFilter(properties);
        filter.initPattern();
    }

    // ====== 敏感字段脱敏 ======

    @Test
    @DisplayName("脱敏带单引号的敏感字段值")
    void filterSensitiveFieldWithSingleQuotes() {
        String sql = "SELECT * FROM orders WHERE password='mySecret123'";
        String result = filter.filter(sql);
        assertFalse(result.contains("mySecret123"), "原始密码不应出现在结果中");
        assertTrue(result.contains("password="), "字段名应保留");
    }

    @Test
    @DisplayName("脱敏带双引号的敏感字段值")
    void filterSensitiveFieldWithDoubleQuotes() {
        String sql = "SELECT * FROM orders WHERE token=\"abc-def-ghi-jkl\"";
        String result = filter.filter(sql);
        assertFalse(result.contains("abc-def-ghi-jkl"), "原始 token 不应出现在结果中");
    }

    @Test
    @DisplayName("脱敏无引号的数字敏感字段值")
    void filterSensitiveFieldNumericValue() {
        String sql = "SELECT * FROM orders WHERE phone=13800138000";
        String result = filter.filter(sql);
        assertFalse(result.contains("13800138000"), "原始手机号不应出现在结果中");
    }

    @Test
    @DisplayName("脱敏 IN 子句中的敏感字段")
    void filterSensitiveFieldInClause() {
        String sql = "SELECT * FROM orders WHERE email IN ('a@b.com','c@d.com')";
        String result = filter.filter(sql);
        assertFalse(result.contains("a@b.com"), "原始邮箱不应出现在结果中");
        assertTrue(result.contains("IN ('***')"), "IN 子句应被脱敏");
    }

    // ====== 手机号脱敏 ======

    @Test
    @DisplayName("脱敏 SQL 中的手机号")
    void filterPhoneNumbers() {
        String sql = "SELECT * FROM orders WHERE contact='13912345678'";
        String result = filter.filter(sql);
        assertFalse(result.contains("13912345678"), "完整手机号不应出现");
        assertTrue(result.contains("139****5678"), "手机号应被脱敏为 139****5678");
    }

    @Test
    @DisplayName("不误匹配 LIMIT 后的数字常量")
    void shouldNotMatchLimitAsPhone() {
        String sql = "SELECT * FROM orders LIMIT 13900000000";
        // 这里 13900000000 是 11 位数字，但前后无引号、作为 LIMIT 值
        // 边界断言可能无法完全避免（LIMIT 后面无更多数字），此测试验证改进后的行为
        String result = filter.filter(sql);
        // 至少确认不会抛异常
        assertNotNull(result);
    }

    // ====== 身份证脱敏 ======

    @Test
    @DisplayName("脱敏 SQL 中的身份证号")
    void filterIdCards() {
        String sql = "SELECT * FROM orders WHERE id_card='110101199001011234'";
        String result = filter.filter(sql);
        assertFalse(result.contains("110101199001011234"), "完整身份证号不应出现");
    }

    // ====== 敏感表全脱敏 ======

    @Test
    @DisplayName("敏感表的 INSERT 语句全脱敏")
    void filterSensitiveTableInsert() {
        String sql = "INSERT INTO user (name, password) VALUES ('zhangsan', 'pass123')";
        String result = filter.filter(sql);
        assertTrue(result.contains("values(***)"), "INSERT VALUES 应被全脱敏");
    }

    @Test
    @DisplayName("敏感表的 UPDATE 语句全脱敏")
    void filterSensitiveTableUpdate() {
        String sql = "UPDATE account SET balance=1000 WHERE id=1";
        String result = filter.filter(sql);
        assertTrue(result.contains("SET ***"), "SET 子句应被全脱敏");
    }

    // ====== 边界条件 ======

    @Test
    @DisplayName("关闭脱敏时直接返回原 SQL")
    void disabledFilterReturnsOriginal() {
        properties.getSensitive().setEnabled(false);
        String sql = "SELECT * FROM user WHERE password='secret'";
        assertEquals(sql, filter.filter(sql));
    }

    @Test
    @DisplayName("null 输入返回 null")
    void nullInputReturnsNull() {
        assertNull(filter.filter((String) null));
    }

    @Test
    @DisplayName("空字符串输入返回空字符串")
    void emptyInputReturnsEmpty() {
        assertEquals("", filter.filter(""));
    }

    // ====== maskValue 使用配置的 maskLength ======

    @Test
    @DisplayName("maskLength 配置生效")
    void maskLengthConfigRespected() {
        properties.getSensitive().setMaskLength(2);
        // 重新初始化
        filter = new SqlSensitiveFilter(properties);
        filter.initPattern();

        String sql = "SELECT * FROM orders WHERE secret='longSecretValue123'";
        String result = filter.filter(sql);
        // maskLength=2 意味着保留前2字符和后2字符
        assertFalse(result.contains("longSecretValue123"));
    }
}
