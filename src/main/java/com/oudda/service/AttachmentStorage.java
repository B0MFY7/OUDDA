package com.oudda.service;

import com.oudda.config.AttachmentProperties;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/**
 * التخزين المحلي للمرفقات (§3.20، FR-222/226/228):
 * الملفات محفوظة تحت جذر واحد خارج مسارات الويب الثابتة تماماً —
 * لا رابط مباشر لأي ملف إطلاقاً، والوصول الوحيد عبر متحكم المرفقات
 * بعد تحقق الصلاحية. اسم الملف المخزّن مولّد (UUID + الامتداد)
 * فلا يصل اسم ملف المستخدم أبداً إلى نظام الملفات، ولا تُستخدم أي
 * قيمة من المستخدم كمسار.
 *
 * <p>التخزين قابل للتبديل لاحقاً (خدمة خارجية/تخزين كائنات) دون
 * مساس بالخدمة — هذه الفئة هي نقطة التبديل الوحيدة.
 */
@Component
public class AttachmentStorage {

    private final Path root;

    public AttachmentStorage(AttachmentProperties props) {
        this.root = Path.of(props.getDir()).toAbsolutePath().normalize();
        try {
            Files.createDirectories(root);
        } catch (IOException e) {
            throw new IllegalStateException("تعذّر إنشاء مجلد تخزين المرفقات: " + root, e);
        }
    }

    /** جذر التخزين — للاختبارات والتشخيص فقط. */
    public Path getRoot() {
        return root;
    }

    /**
     * حفظ بايتات ملف وإعادة المسار النسبي المخزّن (اسم مولّد + الامتداد).
     * الامتداد مفروض من الطبقة الأعلى بعد التحقق — هنا لا يُقبل أي
     * مسار من المتصل إطلاقاً.
     */
    public String store(byte[] bytes, String extension) {
        String storedName = UUID.randomUUID() + "." + extension.toLowerCase();
        Path target = root.resolve(storedName);
        try {
            Files.write(target, bytes);
        } catch (IOException e) {
            throw new IllegalStateException("تعذّر حفظ الملف المرفق", e);
        }
        return storedName;
    }

    /** قراءة بايتات ملف مخزّن بمساره النسبي — مع حماية من الخروج عن الجذر. */
    public byte[] load(String relativePath) {
        Path resolved = resolveInsideRoot(relativePath);
        try {
            return Files.readAllBytes(resolved);
        } catch (IOException e) {
            throw new IllegalStateException("ملف المرفق غير موجود في التخزين", e);
        }
    }

    /** حذف ملف مخزّن — غيابه ليس خطأً (الحذف idempotent). */
    public void delete(String relativePath) {
        Path resolved = resolveInsideRoot(relativePath);
        try {
            Files.deleteIfExists(resolved);
        } catch (IOException e) {
            throw new IllegalStateException("تعذّر حذف ملف المرفق من التخزين", e);
        }
    }

    public boolean exists(String relativePath) {
        return Files.exists(resolveInsideRoot(relativePath));
    }

    /**
     * حلّ مسار نسبي داخل الجذر حصراً — أي محاولة خروج عن الجذر
     * (.. أو مسار مطلق أو فاصل) مرفوضة (FR-228 + NFR-013).
     */
    private Path resolveInsideRoot(String relativePath) {
        if (relativePath == null || relativePath.isBlank()) {
            throw new IllegalArgumentException("مسار المرفق فارغ");
        }
        Path resolved = root.resolve(relativePath).normalize();
        if (!resolved.startsWith(root) || resolved.equals(root)) {
            throw new IllegalArgumentException("مسار المرفق غير صالح");
        }
        return resolved;
    }
}
