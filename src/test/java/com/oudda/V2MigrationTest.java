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
 * ترحيل V2 (الدفعة 2): يُنفَّذ حرفياً على قاعدة H2 منفصلة بوضع
 * PostgreSQL — لأن اختبارات Spring تستخدم ddl-auto=create-drop
 * مع تعطيل Flyway، فلا يتحقق من ملف الترحيل أي اختبار آخر.
 * يثبت هذا الاختبار أن كل جملة في V2 صالحة تنفيذياً وأن الجدول
 * والأعمدة الجديدة تُنشأ فعلاً (جدول borrowing_extensions + أعمدة
 * الفحص والمراجعة). لا يغني عن تشغيل Flyway على Postgres حياً —
 * ذلك يحتاج اتصالاً حياً لم يُطلب.
 */
class V2MigrationTest {

    @Test
    void v2MigrationExecutesOnPostgresModeH2() throws Exception {
        String url = "jdbc:h2:mem:v2check;DB_CLOSE_DELAY=-1;MODE=PostgreSQL";
        try (Connection connection = DriverManager.getConnection(url, "sa", "");
             Statement statement = connection.createStatement()) {
            // حد أدنى من الجداول التي يشير إليها V2 بمفاتيح خارجية.
            statement.execute("CREATE TABLE users (id BIGINT PRIMARY KEY)");
            statement.execute("CREATE TABLE assets (id BIGINT PRIMARY KEY)");
            statement.execute("CREATE TABLE borrowing_records (id BIGINT PRIMARY KEY)");
            statement.execute("CREATE TABLE maintenance_requests (id BIGINT PRIMARY KEY)");
            statement.execute("CREATE TABLE asset_inspections (id BIGINT PRIMARY KEY)");

            String sql = readMigration("db/migration/V2__batch2_extensions_inspection_review.sql");
            for (String part : sql.split(";")) {
                String stmt = part.lines()
                        .filter(line -> !line.trim().startsWith("--"))
                        .collect(Collectors.joining("\n")).trim();
                if (!stmt.isEmpty()) {
                    statement.execute(stmt);
                }
            }

            DatabaseMetaData meta = connection.getMetaData();
            assertTrue(tableExists(meta, "BORROWING_EXTENSIONS"), "borrowing_extensions مفقود");
            assertTrue(columnExists(meta, "BORROWING_EXTENSIONS", "REQUESTED_DUE_AT"),
                    "borrowing_extensions.requested_due_at مفقود");
            assertTrue(columnExists(meta, "BORROWING_EXTENSIONS", "STATUS"),
                    "borrowing_extensions.status مفقود");
            for (String column : new String[]{"RESULT", "STATUS", "REVIEWED_BY", "REVIEWED_AT", "REVIEW_NOTES"}) {
                assertTrue(columnExists(meta, "ASSET_INSPECTIONS", column),
                        "asset_inspections." + column + " مفقود");
            }
            for (String column : new String[]{"REVIEWED_BY", "REVIEWED_AT", "REVIEW_NOTES", "REVIEW_OUTCOME"}) {
                assertTrue(columnExists(meta, "MAINTENANCE_REQUESTS", column),
                        "maintenance_requests." + column + " مفقود");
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
