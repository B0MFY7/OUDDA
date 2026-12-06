package com.oudda;

import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ترحيل V3 — الدفعة 6: يُنفَّذ حرفياً على قاعدة H2 منفصلة بوضع
 * PostgreSQL (على غرار V2MigrationTest) — يثبت أن كل جملة في V3
 * صالحة تنفيذياً وأن جدول ملاحظات التدقيق وأعمدته تُنشأ فعلاً.
 * لا يغني عن تشغيل Flyway على Postgres حياً — ذلك يحتاج اتصالاً
 * حياً لم يُطلب.
 */
class V3MigrationTest {

    @Test
    void v3MigrationExecutesOnPostgresModeH2() throws Exception {
        String url = "jdbc:h2:mem:v3check;DB_CLOSE_DELAY=-1;MODE=PostgreSQL";
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE TABLE users (id BIGINT PRIMARY KEY)");
            statement.execute("CREATE TABLE activity_logs (id BIGINT PRIMARY KEY)");

            String sql = readMigration("db/migration/V3__batch6_audit_notes.sql");
            for (String part : sql.split(";")) {
                String stmt = part.lines()
                        .filter(line -> !line.trim().startsWith("--"))
                        .collect(Collectors.joining("\n")).trim();
                if (!stmt.isEmpty()) {
                    statement.execute(stmt);
                }
            }

            DatabaseMetaData meta = connection.getMetaData();
            assertTrue(tableExists(meta, "AUDIT_NOTES"), "audit_notes مفقود");
            for (String column : new String[]{"ACTIVITY_LOG_ID", "ENTITY_TYPE", "ENTITY_ID",
                    "AUTHOR_ID", "NOTE", "CREATED_AT"}) {
                assertTrue(columnExists(meta, "AUDIT_NOTES", column),
                        "audit_notes." + column + " مفقود");
            }
        }
    }

    private String readMigration(String path) throws Exception {
        try (InputStream in = getClass().getClassLoader().getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("ملف الترحيل غير موجود على المسار: " + path);
            }
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(in, StandardCharsets.UTF_8))) {
                return reader.lines().collect(Collectors.joining("\n"));
            }
        }
    }

    private boolean tableExists(DatabaseMetaData meta, String table) throws Exception {
        try (var rs = meta.getTables(null, null, table, new String[]{"TABLE"})) {
            return rs.next();
        }
    }

    private boolean columnExists(DatabaseMetaData meta, String table, String column) throws Exception {
        try (var rs = meta.getColumns(null, null, table, column)) {
            return rs.next();
        }
    }
}
