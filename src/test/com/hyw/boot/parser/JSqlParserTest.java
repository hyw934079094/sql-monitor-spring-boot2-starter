package com.hyw.boot.parser;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * JSqlParser 单元测试
 */
class JSqlParserTest {

    private JSqlParser parser;

    @BeforeEach
    void setUp() {
        parser = new JSqlParser();
    }

    // ====== SQL 类型识别 ======

    @Test
    @DisplayName("识别 SELECT 语句类型")
    void getSqlTypeSelect() {
        assertEquals("SELECT", parser.getSqlType("SELECT * FROM users WHERE id = 1"));
    }

    @Test
    @DisplayName("识别 INSERT 语句类型")
    void getSqlTypeInsert() {
        assertEquals("INSERT", parser.getSqlType("INSERT INTO users (name) VALUES ('test')"));
    }

    @Test
    @DisplayName("识别 UPDATE 语句类型")
    void getSqlTypeUpdate() {
        assertEquals("UPDATE", parser.getSqlType("UPDATE users SET name = 'test' WHERE id = 1"));
    }

    @Test
    @DisplayName("识别 DELETE 语句类型")
    void getSqlTypeDelete() {
        assertEquals("DELETE", parser.getSqlType("DELETE FROM users WHERE id = 1"));
    }

    @Test
    @DisplayName("无法解析的 SQL 返回 UNKNOWN")
    void getSqlTypeUnknown() {
        assertEquals("UNKNOWN", parser.getSqlType("THIS IS NOT SQL"));
    }

    // ====== 表名提取 ======

    @Test
    @DisplayName("提取单表查询的表名")
    void extractSingleTableName() {
        List<String> tables = parser.extractTableNames("SELECT * FROM users WHERE id = 1");
        assertEquals(1, tables.size());
        assertTrue(tables.contains("users"));
    }

    @Test
    @DisplayName("提取 JOIN 查询的多个表名")
    void extractJoinTableNames() {
        List<String> tables = parser.extractTableNames(
                "SELECT u.*, o.id FROM users u JOIN orders o ON u.id = o.user_id");
        assertTrue(tables.size() >= 2);
        assertTrue(tables.contains("users"));
        assertTrue(tables.contains("orders"));
    }

    @Test
    @DisplayName("提取 INSERT 语句的表名")
    void extractInsertTableName() {
        List<String> tables = parser.extractTableNames("INSERT INTO users (name) VALUES ('test')");
        assertTrue(tables.contains("users"));
    }

    @Test
    @DisplayName("无法解析的 SQL 返回空列表")
    void extractTableNamesFromInvalidSql() {
        List<String> tables = parser.extractTableNames("NOT A VALID SQL");
        assertNotNull(tables);
        assertTrue(tables.isEmpty());
    }

    // ====== 完整解析 ======

    @Test
    @DisplayName("解析 SELECT 语句完整信息")
    void parseSelectFull() {
        SqlParser.SqlParseResult result = parser.parse(
                "SELECT u.*, o.amount FROM users u " +
                "JOIN orders o ON u.id = o.user_id " +
                "WHERE u.status = 1 ORDER BY u.id LIMIT 10");

        assertEquals("SELECT", result.getSqlType());
        assertTrue(result.getTables().size() >= 2);
        assertTrue(result.isHasJoin());
        assertNotNull(result.getWhereCondition());
        assertNotNull(result.getOrderBy());
        assertNotNull(result.getLimit());
    }

    @Test
    @DisplayName("解析含子查询的 SELECT")
    void parseSelectWithSubQuery() {
        SqlParser.SqlParseResult result = parser.parse(
                "SELECT * FROM users WHERE id IN (SELECT user_id FROM orders)");

        assertEquals("SELECT", result.getSqlType());
        assertTrue(result.isHasSubQuery());
    }

    @Test
    @DisplayName("解析 UPDATE 语句")
    void parseUpdate() {
        SqlParser.SqlParseResult result = parser.parse(
                "UPDATE users SET name = 'test', age = 20 WHERE id = 1");

        assertEquals("UPDATE", result.getSqlType());
        assertNotNull(result.getWhereCondition());
        assertFalse(result.getColumns().isEmpty());
    }

    @Test
    @DisplayName("解析 INSERT 语句")
    void parseInsert() {
        SqlParser.SqlParseResult result = parser.parse(
                "INSERT INTO users (name, age) VALUES ('test', 20)");

        assertEquals("INSERT", result.getSqlType());
        assertFalse(result.getColumns().isEmpty());
    }

    @Test
    @DisplayName("解析 DELETE 语句")
    void parseDelete() {
        SqlParser.SqlParseResult result = parser.parse(
                "DELETE FROM users WHERE id = 1");

        assertEquals("DELETE", result.getSqlType());
        assertNotNull(result.getWhereCondition());
    }

    // ====== 便捷方法 ======

    @Test
    @DisplayName("isSelect 判断正确")
    void isSelectCorrect() {
        assertTrue(parser.isSelect("SELECT * FROM users"));
        assertFalse(parser.isSelect("INSERT INTO users (name) VALUES ('test')"));
    }

    @Test
    @DisplayName("isDml 判断正确")
    void isDmlCorrect() {
        assertTrue(parser.isDml("INSERT INTO users (name) VALUES ('test')"));
        assertTrue(parser.isDml("UPDATE users SET name = 'test'"));
        assertTrue(parser.isDml("DELETE FROM users WHERE id = 1"));
        assertFalse(parser.isDml("SELECT * FROM users"));
    }
}
