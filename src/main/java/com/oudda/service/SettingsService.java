package com.oudda.service;

import com.oudda.model.SystemSetting;
import com.oudda.repository.SystemSettingRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * وحدة الإعدادات — §3.18 (FR-208…FR-215)، الدفعة 5: مخزن مفتاح/قيمة
 * فوق جدول {@code system_settings} (DR-016) مع قيم افتراضية موثقة.
 * كل تغيير مهم يُسجَّل في سجل التدقيق عبر المتحكم (FR-215).
 *
 * <p>مفاتيح الإعدادات المعتمدة في الإصدار الأول:
 * <ul>
 *   <li>{@code system.name} — اسم النظام المعروض (DR-016).</li>
 *   <li>{@code system.timezone} — المنطقة الزمنية (Asia/Aden).</li>
 *   <li>{@code borrowing.maxDays} — أقصى مدة استعارة بالأيام (FR-210).</li>
 *   <li>{@code borrowing.reminderDaysBefore} — التنبيه قبل موعد الإرجاع بأيام (FR-212).</li>
 *   <li>{@code attachment.allowedExtensions} — أنواع المرفقات المسموحة مفصولة بفواصل (FR-213).</li>
 *   <li>{@code attachment.maxSizeMb} — الحد الأقصى لحجم المرفق بالميغابايت (FR-213).</li>
 *   <li>{@code notification.&lt;type&gt;.enabled} — تفعيل كل نوع إشعار (FR-181).</li>
 *   <li>{@code security.passwordMinLength} — الحد الأدنى لطول كلمة المرور (8 افتراضياً).</li>
 *   <li>{@code security.maxLoginAttempts} — حد محاولات الدخول الفاشلة قبل القفل (NFR-018 — القيمة
 *       غير معتمدة في §4.16؛ الافتراضي 5 ويُسجَّل الفشل في التدقيق، والقفل نفسه
 *       مؤجل حتى اعتماد السياسة — انظر BATCH4-8-REPORT.md).</li>
 *   <li>{@code backup.retentionDays} — مدة الاحتفاظ بالنسخ الاحتياطية (NFR-062).</li>
 * </ul>
 * القيم غير المدرجة هنا تُقرأ بقيمتها الافتراضية ولا تُنشأ صامتةً إلا
 * عند أول كتابة — فلا يمتلئ الجدول بمفاتيح لم يطلبها أحد.
 */
@Service
@Transactional
public class SettingsService {

    public static final Map<String, String> DEFAULTS = Map.ofEntries(
            Map.entry("system.name", "عُدّة (OUDDA)"),
            Map.entry("system.timezone", "Asia/Aden"),
            Map.entry("borrowing.maxDays", "14"),
            Map.entry("borrowing.reminderDaysBefore", "3"),
            Map.entry("attachment.allowedExtensions", "jpg,jpeg,png,gif,webp,pdf,doc,docx,xls,xlsx,txt,csv,zip"),
            Map.entry("attachment.maxSizeMb", "10"),
            Map.entry("security.passwordMinLength", "8"),
            Map.entry("security.maxLoginAttempts", "5"),
            Map.entry("backup.retentionDays", "30"),
            // أنواع الإشعارات السبعة مفعّلة افتراضياً (FR-181).
            Map.entry("notification.BORROWING_NEW.enabled", "true"),
            Map.entry("notification.BORROWING_RESULT.enabled", "true"),
            Map.entry("notification.RETURN_SOON.enabled", "true"),
            Map.entry("notification.OVERDUE.enabled", "true"),
            Map.entry("notification.MAINTENANCE_REPORT.enabled", "true"),
            Map.entry("notification.MAINTENANCE_ASSIGNED.enabled", "true"),
            Map.entry("notification.MAINTENANCE_UPDATE.enabled", "true"));

    /** أقسام صفحة الإعدادات بالترتيب — كل قسم مفاتيحه. */
    public static final Map<String, List<String>> SECTIONS = Map.of(
            "بيانات المؤسسة والنظام", List.of("system.name", "system.timezone"),
            "سياسات الاستعارة", List.of("borrowing.maxDays", "borrowing.reminderDaysBefore"),
            "المرفقات والملفات (FR-213)", List.of("attachment.allowedExtensions", "attachment.maxSizeMb"),
            "الأمان", List.of("security.passwordMinLength", "security.maxLoginAttempts"),
            "النسخ الاحتياطي", List.of("backup.retentionDays"),
            "الإشعارات (FR-181)", List.of("notification.BORROWING_NEW.enabled",
                    "notification.BORROWING_RESULT.enabled", "notification.RETURN_SOON.enabled",
                    "notification.OVERDUE.enabled", "notification.MAINTENANCE_REPORT.enabled",
                    "notification.MAINTENANCE_ASSIGNED.enabled", "notification.MAINTENANCE_UPDATE.enabled"));

    public static final Map<String, String> LABELS = Map.ofEntries(
            Map.entry("system.name", "اسم النظام"),
            Map.entry("system.timezone", "المنطقة الزمنية"),
            Map.entry("borrowing.maxDays", "أقصى مدة استعارة (أيام)"),
            Map.entry("borrowing.reminderDaysBefore", "التنبيه قبل موعد الإرجاع (أيام)"),
            Map.entry("attachment.allowedExtensions", "أنواع المرفقات المسموحة (مفصولة بفواصل)"),
            Map.entry("attachment.maxSizeMb", "الحد الأقصى لحجم المرفق (ميغابايت)"),
            Map.entry("security.passwordMinLength", "الحد الأدنى لطول كلمة المرور"),
            Map.entry("security.maxLoginAttempts", "حد محاولات الدخول الفاشلة"),
            Map.entry("backup.retentionDays", "مدة الاحتفاظ بالنسخ الاحتياطية (أيام)"),
            Map.entry("notification.BORROWING_NEW.enabled", "إشعار: طلب استعارة جديد"),
            Map.entry("notification.BORROWING_RESULT.enabled", "إشعار: نتيجة طلب استعارة"),
            Map.entry("notification.RETURN_SOON.enabled", "إشعار: قرب موعد إرجاع"),
            Map.entry("notification.OVERDUE.enabled", "إشعار: تأخر إرجاع"),
            Map.entry("notification.MAINTENANCE_REPORT.enabled", "إشعار: بلاغ عطل جديد"),
            Map.entry("notification.MAINTENANCE_ASSIGNED.enabled", "إشعار: إسناد صيانة"),
            Map.entry("notification.MAINTENANCE_UPDATE.enabled", "إشعار: تحديث صيانة"));

    private final SystemSettingRepository settings;

    public SettingsService(SystemSettingRepository settings) {
        this.settings = settings;
    }

    @Transactional(readOnly = true)
    public String get(String key, String fallback) {
        return settings.findByKey(key).map(SystemSetting::getValue).orElse(fallback);
    }

    @Transactional(readOnly = true)
    public String get(String key) {
        return get(key, DEFAULTS.getOrDefault(key, ""));
    }

    @Transactional(readOnly = true)
    public int getInt(String key, int fallback) {
        try {
            return Integer.parseInt(get(key, String.valueOf(fallback)).trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    @Transactional(readOnly = true)
    public boolean getBoolean(String key, boolean fallback) {
        // القيمة الموثقة في DEFAULTS تتقدم على البديل الممرَّر — فهي الافتراضي المعتمد.
        String value = get(key);
        if (value.isEmpty()) {
            value = String.valueOf(fallback);
        }
        return Boolean.parseBoolean(value.trim());
    }

    public SystemSetting set(String key, String value, String description) {
        SystemSetting setting = settings.findByKey(key).orElseGet(() -> {
            SystemSetting created = new SystemSetting();
            created.setKey(key);
            return created;
        });
        setting.setValue(value);
        if (description != null) {
            setting.setDescription(description);
        }
        return settings.save(setting);
    }

    /** كل الإعدادات المعروفة بقيمها الحالية — لصفحة الإعدادات. */
    @Transactional(readOnly = true)
    public Map<String, String> allKnown() {
        Map<String, String> result = new LinkedHashMap<>();
        DEFAULTS.forEach((key, fallback) -> result.put(key, get(key, fallback)));
        return result;
    }

    /** قائمة أنواع المرفقات المسموحة من الإعدادات (FR-213) — بديلها قيم الدفعة 3. */
    @Transactional(readOnly = true)
    public List<String> attachmentAllowedExtensions() {
        String raw = get("attachment.allowedExtensions");
        List<String> extensions = new java.util.ArrayList<>();
        for (String part : raw.split(",")) {
            String ext = part.trim().toLowerCase();
            if (!ext.isEmpty()) {
                extensions.add(ext);
            }
        }
        return extensions.isEmpty() ? List.of("jpg", "jpeg", "png", "pdf") : extensions;
    }

    /** الحد الأقصى لحجم المرفق بالبايت من الإعدادات (FR-213). */
    @Transactional(readOnly = true)
    public long attachmentMaxSizeBytes() {
        return (long) getInt("attachment.maxSizeMb", 10) * 1024 * 1024;
    }
}
