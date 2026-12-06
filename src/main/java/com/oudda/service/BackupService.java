package com.oudda.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * النسخ الاحتياطي والاستعادة — NFR-026…NFR-029 (الدفعة 5).
 *
 * <p>لقطة JSON عامة فوق JDBC (تعمل على PostgreSQL للإنتاج وعلى H2
 * للاختبار): كل جدول يُقرأ صفاً صفاً وتُشفَّر كل خلية بنوعها
 * ({@code S} نص، {@code N} عدد، {@code B} منطقي، {@code D} تاريخ،
 * {@code TS} طابع زمني، {@code BY} بايتات base64) فلا يضيع نوع عند
 * الاستعادة. لا كلمات مرور نصية إطلاقاً في اللقطة — كلمات المرور
 * مشفرة BCrypt أصلاً (NFR-009) وتُستعاد كما هي؛ وملف اللقطة نفسه
 * يُحفظ خارج جذر الويب في مجلد من متغير البيئة
 * {@code OUDDA_BACKUP_DIR} (الافتراضي {@code ~/.oudda/backups}).
 *
 * <p>الاستعادة: حذف بترتيب الأبناء أولاً ثم إدخال بترتيب الآباء أولاً،
 * داخل معاملة واحدة — فإما تُستعاد اللقطة كاملة أو لا شيء (NFR-022).
 * جداول البنية (flyway_schema_history) ليست جزءاً من اللقطة؛ وإعادة
 * تطبيق الترحيلات تتم من حزمة الترحيلات الحية لا من اللقطة.
 */
@Service
@Transactional
public class BackupService {

    /** ترتيب الإدخال (الآباء أولاً) — الحذف عكسه. */
    public static final List<String> TABLE_ORDER = List.of(
            "roles", "permissions", "permission_role", "users", "role_user",
            "asset_categories", "asset_locations", "assets", "system_settings",
            "borrowing_requests", "borrowing_records", "borrowing_extensions",
            "asset_inspections", "maintenance_requests", "maintenance_records",
            "asset_history", "notifications", "attachments",
            "asset_inventories", "asset_inventory_items", "activity_logs", "audit_notes");

    private static final DateTimeFormatter FILE_STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final SettingsService settings;

    public BackupService(JdbcTemplate jdbc, ObjectMapper mapper, SettingsService settings) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.settings = settings;
    }

    public Path backupDir() {
        String dir = System.getenv("OUDDA_BACKUP_DIR");
        if (dir == null || dir.isBlank()) {
            dir = System.getProperty("user.home") + "/.oudda/backups";
        }
        return Path.of(dir);
    }

    public record BackupInfo(String fileName, long sizeBytes, String createdAt, Map<String, Integer> tableCounts) {
    }

    /** إنشاء لقطة جديدة + حذف لقطات أقدم من مدة الاحتفاظ (NFR-062). */
    public BackupInfo createBackup() throws IOException {
        Path dir = backupDir();
        Files.createDirectories(dir);
        Map<String, List<Map<String, Object>>> tables = new LinkedHashMap<>();
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String table : TABLE_ORDER) {
            if (!tableExists(table)) {
                continue;
            }
            List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM " + table);
            List<Map<String, Object>> encoded = new ArrayList<>();
            for (Map<String, Object> row : rows) {
                Map<String, Object> encodedRow = new LinkedHashMap<>();
                row.forEach((column, value) -> encodedRow.put(column.toLowerCase(), encode(value)));
                encoded.add(encodedRow);
            }
            tables.put(table, encoded);
            counts.put(table, encoded.size());
        }
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("format", "oudda-backup");
        snapshot.put("version", 1);
        snapshot.put("createdAt", LocalDateTime.now().toString());
        snapshot.put("tables", tables);
        String fileName = "oudda-backup-" + LocalDateTime.now().format(FILE_STAMP) + ".json";
        Path file = dir.resolve(fileName);
        Files.writeString(file, mapper.writeValueAsString(snapshot), StandardCharsets.UTF_8);
        pruneOldBackups();
        return new BackupInfo(fileName, Files.size(file), LocalDateTime.now().toString(), counts);
    }

    /** لقطات موجودة — الأحدث أولاً. */
    public List<BackupInfo> listBackups() throws IOException {
        Path dir = backupDir();
        if (!Files.isDirectory(dir)) {
            return List.of();
        }
        List<BackupInfo> result = new ArrayList<>();
        try (var stream = Files.list(dir)) {
            List<Path> files = stream
                    .filter(p -> p.getFileName().toString().startsWith("oudda-backup-")
                            && p.getFileName().toString().endsWith(".json"))
                    .sorted((a, b) -> b.getFileName().toString().compareTo(a.getFileName().toString()))
                    .toList();
            for (Path file : files) {
                result.add(new BackupInfo(file.getFileName().toString(), Files.size(file),
                        Files.getLastModifiedTime(file).toString(), Map.of()));
            }
        }
        return result;
    }

    /** قراءة لقطة والتحقق من صيغتها دون كتابة — يعيد عدد الصفوف لكل جدول. */
    @SuppressWarnings("unchecked")
    public Map<String, Integer> inspectBackup(Path file) throws IOException {
        Map<String, Object> snapshot = mapper.readValue(Files.readString(file), Map.class);
        if (!"oudda-backup".equals(snapshot.get("format"))) {
            throw new IllegalArgumentException("ملف النسخة الاحتياطية ليس بصيغة عُدّة المعتمدة");
        }
        Map<String, List<Map<String, Object>>> tables =
                (Map<String, List<Map<String, Object>>>) snapshot.get("tables");
        Map<String, Integer> counts = new LinkedHashMap<>();
        tables.forEach((table, rows) -> counts.put(table, rows.size()));
        return counts;
    }

    /** استعادة لقطة كاملة داخل معاملة واحدة (NFR-022/025). */
    @SuppressWarnings("unchecked")
    public Map<String, Integer> restoreBackup(Path file) throws IOException {
        Map<String, Object> snapshot = mapper.readValue(Files.readString(file), Map.class);
        if (!"oudda-backup".equals(snapshot.get("format"))) {
            throw new IllegalArgumentException("ملف النسخة الاحتياطية ليس بصيغة عُدّة المعتمدة");
        }
        Map<String, List<Map<String, Object>>> tables =
                (Map<String, List<Map<String, Object>>>) snapshot.get("tables");
        Map<String, Integer> counts = new LinkedHashMap<>();
        // الحذف: الأبناء أولاً.
        List<String> deleteOrder = new ArrayList<>(TABLE_ORDER);
        java.util.Collections.reverse(deleteOrder);
        for (String table : deleteOrder) {
            if (tables.containsKey(table) && tableExists(table)) {
                jdbc.execute("DELETE FROM " + table);
            }
        }
        // الإدخال: الآباء أولاً.
        for (String table : TABLE_ORDER) {
            List<Map<String, Object>> rows = tables.get(table);
            if (rows == null || !tableExists(table)) {
                continue;
            }
            Map<String, Integer> columnTypes = columnTypes(table);
            for (Map<String, Object> row : rows) {
                List<String> columns = new ArrayList<>(row.keySet());
                String placeholders = String.join(", ", columns.stream().map(c -> "?").toList());
                String sql = "INSERT INTO " + table + " (" + String.join(", ", columns)
                        + ") VALUES (" + placeholders + ")";
                Object[] args = columns.stream()
                        .map(column -> decode(row.get(column), columnTypes.getOrDefault(column, Types.VARCHAR)))
                        .toArray();
                jdbc.update(sql, args);
            }
            counts.put(table, rows.size());
        }
        return counts;
    }

    private void pruneOldBackups() throws IOException {
        int retentionDays = settings.getInt("backup.retentionDays", 30);
        Path dir = backupDir();
        if (!Files.isDirectory(dir) || retentionDays <= 0) {
            return;
        }
        long cutoff = System.currentTimeMillis() - (long) retentionDays * 24 * 60 * 60 * 1000;
        try (var stream = Files.list(dir)) {
            stream.filter(p -> p.getFileName().toString().startsWith("oudda-backup-"))
                    .filter(p -> {
                        try {
                            return Files.getLastModifiedTime(p).toMillis() < cutoff;
                        } catch (IOException e) {
                            return false;
                        }
                    })
                    .forEach(p -> {
                        try {
                            Files.deleteIfExists(p);
                        } catch (IOException ignored) {
                            // فشل حذف لقطة قديمة لا يلغي إنشاء الجديدة (FR-235 بروحه).
                        }
                    });
        }
    }

    private boolean tableExists(String table) {
        try {
            Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM " + table, Integer.class);
            return count != null;
        } catch (Exception e) {
            return false;
        }
    }

    private Map<String, Integer> columnTypes(String table) {
        Map<String, Integer> types = new LinkedHashMap<>();
        try (var connection = jdbc.getDataSource().getConnection()) {
            var meta = connection.getMetaData();
            try (var columns = meta.getColumns(null, null, table, null)) {
                while (columns.next()) {
                    types.put(columns.getString("COLUMN_NAME").toLowerCase(),
                            columns.getInt("DATA_TYPE"));
                }
            }
            if (types.isEmpty()) {
                // بعض القواعد تعيد أسماء الجداول بأحرف كبيرة.
                try (var columns = meta.getColumns(null, null, table.toUpperCase(), null)) {
                    while (columns.next()) {
                        types.put(columns.getString("COLUMN_NAME").toLowerCase(),
                                columns.getInt("DATA_TYPE"));
                    }
                }
            }
        } catch (Exception ignored) {
            // بلا أنواع: يُفك الترميز كسلسلة نصية.
        }
        return types;
    }

    /** ترميز خلية واحدة مع نوعها. */
    static Map<String, Object> encode(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Boolean b) {
            return Map.of("t", "B", "v", b.toString());
        }
        if (value instanceof Number n) {
            return Map.of("t", "N", "v", n.toString());
        }
        if (value instanceof java.sql.Date d) {
            return Map.of("t", "D", "v", d.toLocalDate().toString());
        }
        if (value instanceof java.sql.Timestamp ts) {
            return Map.of("t", "TS", "v", ts.toLocalDateTime().toString());
        }
        if (value instanceof LocalDateTime ldt) {
            return Map.of("t", "TS", "v", ldt.toString());
        }
        if (value instanceof LocalDate ld) {
            return Map.of("t", "D", "v", ld.toString());
        }
        if (value instanceof byte[] bytes) {
            return Map.of("t", "BY", "v", Base64.getEncoder().encodeToString(bytes));
        }
        return Map.of("t", "S", "v", String.valueOf(value));
    }

    /** فك ترميز خلية حسب نوع عمود قاعدة البيانات. */
    @SuppressWarnings("unchecked")
    static Object decode(Object encoded, int sqlType) {
        if (encoded == null) {
            return null;
        }
        Map<String, Object> cell = (Map<String, Object>) encoded;
        String type = (String) cell.get("t");
        String value = String.valueOf(cell.get("v"));
        return switch (type) {
            case "B" -> Boolean.parseBoolean(value);
            case "N" -> switch (sqlType) {
                case Types.BIGINT -> Long.parseLong(value);
                case Types.INTEGER, Types.SMALLINT, Types.TINYINT -> Integer.parseInt(value);
                case Types.DOUBLE, Types.FLOAT, Types.REAL -> Double.parseDouble(value);
                case Types.DECIMAL, Types.NUMERIC -> new java.math.BigDecimal(value);
                default -> {
                    try {
                        yield Long.parseLong(value);
                    } catch (NumberFormatException e) {
                        yield new java.math.BigDecimal(value);
                    }
                }
            };
            case "D" -> java.sql.Date.valueOf(LocalDate.parse(value));
            case "TS" -> java.sql.Timestamp.valueOf(LocalDateTime.parse(value));
            case "BY" -> Base64.getDecoder().decode(value);
            default -> value;
        };
    }
}
