package com.oudda.config;

import java.util.List;
import java.util.Map;

/**
 * كتالوج الصلاحيات — §2.6 في SRS: 13 مجموعة و81 رمزاً.
 * الأسماء حرفياً من AccessControlSeeder في مستودع Laravel المرجعي
 * (HEAD b51bed5) — أي اختلاف لاحق في الأسماء قرار موثق لا اجتهاد صامت.
 *
 * <p>الصلاحيات الافتراضية للأدوار (الدفعة 1 — د-6): كل قائمة أدناه مبنية
 * حرفياً من مصفوفة الصلاحيات §2.5 مع تفصيل §2.3 لكل دور، والمرجع الدقيق
 * لكل مجموعة موثق في BATCH1-REPORT.md §2. القواعد المطبقة في التحويل
 * من خلايا المصفوفة (نعم / محدود / حسب التفويض / لا / لا*) إلى رموز:
 * <ul>
 *   <li>«نعم» = كل رموز العملية المقابلة.</li>
 *   <li>«محدود» = رمز العرض فقط (VIEW) للعملية، إلا حيث تسمي المصفوفة
 *       نطاقاً يتطلب رمزاً تنفيذياً صريحاً.</li>
 *   <li>«حسب التفويض» و«لا» و«لا*» = لا شيء افتراضياً؛ تُمنح لاحقاً
 *       بإسناد صريح من المدير (FR-019).</li>
 *   <li>«نعم عند الحاجة/عند التفويض» = تُعامل كـ«حسب التفويض»: لا شيء افتراضياً.</li>
 * </ul>
 * وثلاثة رموز تُمنح لكل الأدوار الثمانية لأن SRS يطلبها من كل مستخدم:
 * REPORTDASHBOARDVIEW (لوحة حسب الدور — FR-028) وNOTIFICATION_VIEW و
 * NOTIFICATIONMARKREAD (مركز إشعارات لكل مستخدم — FR-169…181، و§2.3:
 * الموظف «متابعة إشعاراته»).
 */
public final class PermissionCatalog {

    private PermissionCatalog() {
    }

    /** الأدوار الثمانية (ROLE-01…ROLE-08، §2.3) بأسمائها العربية حرفياً. */
    public static final List<String> ROLES = List.of(
            "مدير النظام",
            "مدير المؤسسة",
            "مدير الأصول",
            "أمين المستودع",
            "مسؤول الاعتماد",
            "فني الصيانة",
            "الموظف / المستعير",
            "المراجع"
    );

    /** الصلاحيات الـ81 — الترتيب حسب مجموعات §2.6. */
    public static final List<String> PERMISSIONS = List.of(
            // الحسابات (7)
            "ACCOUNT_VIEW", "ACCOUNT_CREATE", "ACCOUNT_UPDATE", "ACCOUNT_ACTIVATE",
            "ACCOUNT_DEACTIVATE", "ACCOUNTRESETPASSWORD", "ACCOUNTASSIGNROLE",
            // الأدوار والصلاحيات (8)
            "ROLE_VIEW", "ROLE_CREATE", "ROLE_UPDATE", "ROLE_ASSIGN", "ROLE_REVOKE",
            "PERMISSION_VIEW", "PERMISSION_ASSIGN", "PERMISSION_REVOKE",
            // الأصول (8)
            "ASSET_VIEW", "ASSET_CREATE", "ASSET_UPDATE", "ASSETCHANGESTATUS",
            "ASSET_TRANSFER", "ASSET_ARCHIVE", "ASSET_RETIRE", "ASSET_EXPORT",
            // التصنيفات والمواقع (8)
            "CATEGORY_VIEW", "CATEGORY_CREATE", "CATEGORY_UPDATE", "CATEGORY_DELETE",
            "LOCATION_VIEW", "LOCATION_CREATE", "LOCATION_UPDATE", "LOCATION_DELETE",
            // رموز QR (6)
            "QR_VIEW", "QR_GENERATE", "QR_PRINT", "QR_SCAN", "QR_REVOKE", "QR_REGENERATE",
            // الاستعارة (9)
            "BORROWING_VIEW", "BORROWING_CREATE", "BORROWING_APPROVE", "BORROWING_REJECT",
            "BORROWING_ISSUE", "BORROWING_RETURN", "BORROWING_EXTEND", "BORROWING_CANCEL",
            "BORROWINGOVERDUEVIEW",
            // الفحص (5)
            "INSPECTION_VIEW", "INSPECTION_CREATE", "INSPECTION_UPDATE",
            "INSPECTION_SUBMIT", "INSPECTION_REVIEW",
            // الصيانة (8)
            "MAINTENANCE_VIEW", "MAINTENANCE_CREATE", "MAINTENANCE_ASSIGN",
            "MAINTENANCE_UPDATE", "MAINTENANCE_START", "MAINTENANCE_COMPLETE",
            "MAINTENANCE_REVIEW", "MAINTENANCECOSTVIEW",
            // السجل التاريخي (2)
            "HISTORY_VIEW", "HISTORY_EXPORT",
            // التدقيق (4)
            "AUDITLOGVIEW", "AUDITREPORTVIEW", "AUDITREPORTEXPORT", "AUDITNOTECREATE",
            // التقارير (6)
            "REPORTDASHBOARDVIEW", "REPORTASSETVIEW", "REPORTBORROWINGVIEW",
            "REPORTMAINTENANCEVIEW", "REPORTFINANCIALVIEW", "REPORT_EXPORT",
            // الإشعارات (4)
            "NOTIFICATION_VIEW", "NOTIFICATIONMARKREAD", "NOTIFICATION_MANAGE",
            "NOTIFICATIONSETTINGSUPDATE",
            // إعدادات النظام (6)
            "SYSTEMSETTINGSVIEW", "SYSTEMSETTINGSUPDATE",
            "SYSTEMSECURITYVIEW", "SYSTEMSECURITYUPDATE",
            "SYSTEMBACKUPMANAGE", "SYSTEMLOGVIEW"
    );

    /**
     * مجموعات الصلاحيات الـ13 (§2.6.1…§2.6.13) بأسمائها العربية — تُستخدم
     * في واجهة إدارة صلاحيات الدور (FR-019) لعرض الرموز مجمّعة.
     */
    public static final List<Map.Entry<String, List<String>>> PERMISSION_GROUPS = List.of(
            Map.entry("الحسابات", List.of("ACCOUNT_VIEW", "ACCOUNT_CREATE", "ACCOUNT_UPDATE",
                    "ACCOUNT_ACTIVATE", "ACCOUNT_DEACTIVATE", "ACCOUNTRESETPASSWORD", "ACCOUNTASSIGNROLE")),
            Map.entry("الأدوار والصلاحيات", List.of("ROLE_VIEW", "ROLE_CREATE", "ROLE_UPDATE",
                    "ROLE_ASSIGN", "ROLE_REVOKE", "PERMISSION_VIEW", "PERMISSION_ASSIGN", "PERMISSION_REVOKE")),
            Map.entry("الأصول", List.of("ASSET_VIEW", "ASSET_CREATE", "ASSET_UPDATE", "ASSETCHANGESTATUS",
                    "ASSET_TRANSFER", "ASSET_ARCHIVE", "ASSET_RETIRE", "ASSET_EXPORT")),
            Map.entry("التصنيفات والمواقع", List.of("CATEGORY_VIEW", "CATEGORY_CREATE", "CATEGORY_UPDATE",
                    "CATEGORY_DELETE", "LOCATION_VIEW", "LOCATION_CREATE", "LOCATION_UPDATE", "LOCATION_DELETE")),
            Map.entry("رموز QR", List.of("QR_VIEW", "QR_GENERATE", "QR_PRINT", "QR_SCAN", "QR_REVOKE", "QR_REGENERATE")),
            Map.entry("الاستعارة", List.of("BORROWING_VIEW", "BORROWING_CREATE", "BORROWING_APPROVE",
                    "BORROWING_REJECT", "BORROWING_ISSUE", "BORROWING_RETURN", "BORROWING_EXTEND",
                    "BORROWING_CANCEL", "BORROWINGOVERDUEVIEW")),
            Map.entry("الفحص", List.of("INSPECTION_VIEW", "INSPECTION_CREATE", "INSPECTION_UPDATE",
                    "INSPECTION_SUBMIT", "INSPECTION_REVIEW")),
            Map.entry("الصيانة", List.of("MAINTENANCE_VIEW", "MAINTENANCE_CREATE", "MAINTENANCE_ASSIGN",
                    "MAINTENANCE_UPDATE", "MAINTENANCE_START", "MAINTENANCE_COMPLETE",
                    "MAINTENANCE_REVIEW", "MAINTENANCECOSTVIEW")),
            Map.entry("السجل التاريخي", List.of("HISTORY_VIEW", "HISTORY_EXPORT")),
            Map.entry("التدقيق", List.of("AUDITLOGVIEW", "AUDITREPORTVIEW", "AUDITREPORTEXPORT", "AUDITNOTECREATE")),
            Map.entry("التقارير", List.of("REPORTDASHBOARDVIEW", "REPORTASSETVIEW", "REPORTBORROWINGVIEW",
                    "REPORTMAINTENANCEVIEW", "REPORTFINANCIALVIEW", "REPORT_EXPORT")),
            Map.entry("الإشعارات", List.of("NOTIFICATION_VIEW", "NOTIFICATIONMARKREAD", "NOTIFICATION_MANAGE",
                    "NOTIFICATIONSETTINGSUPDATE")),
            Map.entry("إعدادات النظام", List.of("SYSTEMSETTINGSVIEW", "SYSTEMSETTINGSUPDATE",
                    "SYSTEMSECURITYVIEW", "SYSTEMSECURITYUPDATE", "SYSTEMBACKUPMANAGE", "SYSTEMLOGVIEW"))
    );

    /** مدير النظام: كل الصلاحيات الـ81 (البذرة المرجعية — بلا استثناء). */
    public static final List<String> ADMIN_PERMISSIONS = PERMISSIONS;

    /**
     * مدير المؤسسة — 55 صلاحية (ROLE-02، §2.3 + §2.5):
     * إدارة المستخدمين «نعم»، إدارة الأدوار «محدود» (عرض فقط)، إدارة إعدادات
     * النظام «محدود» (عرض الإعدادات فقط)، إضافة/تعديل الأصول «نعم»، إدارة
     * التصنيفات والمواقع «نعم»، إنشاء QR «نعم»، تقديم طلب استعارة «نعم عند
     * الحاجة» → مُنح BORROWING_CREATE (يستعير عند حاجته هو)؛ اعتماد الطلبات
     * «نعم»؛ تنفيذ التسليم/الإرجاع «نعم عند التفويض» → لم تُمنح افتراضياً؛
     * تسجيل الفحص «نعم»؛ إنشاء بلاغ صيانة «نعم»؛ عرض سجل دورة الحياة «نعم»؛
     * عرض سجل التدقيق «نعم»؛ استخراج التقارير «نعم» (كلها).
     * الدفعة 2: + BORROWING_EXTEND — يمدد إعارته هو ويقرر تمديدات غيره
     * (FR-100، مع BORROWING_APPROVE للقرار).
     */
    public static final List<String> ORG_MANAGER_PERMISSIONS = List.of(
            "ACCOUNT_VIEW", "ACCOUNT_CREATE", "ACCOUNT_UPDATE", "ACCOUNT_ACTIVATE",
            "ACCOUNT_DEACTIVATE", "ACCOUNTRESETPASSWORD", "ACCOUNTASSIGNROLE",
            "ROLE_VIEW", "PERMISSION_VIEW",
            "ASSET_VIEW", "ASSET_CREATE", "ASSET_UPDATE", "ASSETCHANGESTATUS",
            "ASSET_TRANSFER", "ASSET_ARCHIVE", "ASSET_RETIRE", "ASSET_EXPORT",
            "CATEGORY_VIEW", "CATEGORY_CREATE", "CATEGORY_UPDATE", "CATEGORY_DELETE",
            "LOCATION_VIEW", "LOCATION_CREATE", "LOCATION_UPDATE", "LOCATION_DELETE",
            "QR_VIEW", "QR_GENERATE", "QR_PRINT",
            "BORROWING_VIEW", "BORROWING_CREATE", "BORROWING_APPROVE", "BORROWING_REJECT",
            "BORROWING_EXTEND", "BORROWINGOVERDUEVIEW",
            "INSPECTION_VIEW", "INSPECTION_CREATE", "INSPECTION_SUBMIT", "INSPECTION_REVIEW",
            "MAINTENANCE_VIEW", "MAINTENANCE_CREATE", "MAINTENANCE_ASSIGN",
            "MAINTENANCE_REVIEW", "MAINTENANCECOSTVIEW",
            "HISTORY_VIEW", "HISTORY_EXPORT",
            "AUDITLOGVIEW",
            "REPORTDASHBOARDVIEW", "REPORTASSETVIEW", "REPORTBORROWINGVIEW",
            "REPORTMAINTENANCEVIEW", "REPORTFINANCIALVIEW", "REPORT_EXPORT",
            "NOTIFICATION_VIEW", "NOTIFICATIONMARKREAD",
            "SYSTEMSETTINGSVIEW"
    );

    /**
     * مدير الأصول — 40 صلاحية (ROLE-03، §2.3 + §2.5):
     * إضافة/تعديل الأصول «نعم»، إدارة التصنيفات والمواقع «نعم»، إنشاء QR
     * «نعم» (+ مسح/إلغاء/إعادة إنشاء من §3.8 FR-083/084)، تقديم طلب استعارة
     * «نعم عند الحاجة» → BORROWING_CREATE، اعتماد الطلبات «حسب التفويض» →
     * لم تُمنح، تسجيل الفحص «نعم»، إنشاء بلاغ صيانة «نعم»، اعتماد إعادة
     * الأصل للخدمة «حسب السياسة» → لم تُمنح، عرض سجل دورة الحياة «نعم»،
     * عرض سجل التدقيق «محدود» (عرض فقط)، تقارير الأصول فقط.
     * الدفعة 2: + BORROWING_EXTEND — يمدد إعارته هو (FR-100).
     */
    public static final List<String> ASSET_MANAGER_PERMISSIONS = List.of(
            "ASSET_VIEW", "ASSET_CREATE", "ASSET_UPDATE", "ASSETCHANGESTATUS",
            "ASSET_TRANSFER", "ASSET_ARCHIVE", "ASSET_RETIRE", "ASSET_EXPORT",
            "CATEGORY_VIEW", "CATEGORY_CREATE", "CATEGORY_UPDATE", "CATEGORY_DELETE",
            "LOCATION_VIEW", "LOCATION_CREATE", "LOCATION_UPDATE", "LOCATION_DELETE",
            "QR_VIEW", "QR_GENERATE", "QR_PRINT", "QR_SCAN", "QR_REVOKE", "QR_REGENERATE",
            "BORROWING_VIEW", "BORROWING_CREATE", "BORROWING_EXTEND",
            "INSPECTION_VIEW", "INSPECTION_CREATE", "INSPECTION_SUBMIT", "INSPECTION_REVIEW",
            "MAINTENANCE_VIEW", "MAINTENANCE_CREATE", "MAINTENANCE_ASSIGN",
            "MAINTENANCE_REVIEW", "MAINTENANCECOSTVIEW",
            "HISTORY_VIEW",
            "REPORTDASHBOARDVIEW", "REPORTASSETVIEW", "REPORT_EXPORT",
            "NOTIFICATION_VIEW", "NOTIFICATIONMARKREAD"
    );

    /**
     * أمين المستودع — 20 صلاحية (ROLE-04، §2.3 + §2.5):
     * عرض الأصول «نطاق المستودع»، إدارة المواقع «محدود» (عرض فقط)، تنفيذ
     * التسليم «نعم»، تنفيذ الإرجاع «نعم»، تسجيل الفحص «فحص الاستلام»،
     * إنشاء بلاغ صيانة «نعم»، عرض سجل دورة الحياة «محدود»، تقارير المستودع
     * (أصول + استعارة)، نقل الأصول «تسجيل النقل المسموح» (§2.3).
     */
    public static final List<String> STOREKEEPER_PERMISSIONS = List.of(
            "ASSET_VIEW", "ASSET_TRANSFER",
            "LOCATION_VIEW",
            "QR_VIEW", "QR_SCAN",
            "BORROWING_VIEW", "BORROWING_ISSUE", "BORROWING_RETURN", "BORROWINGOVERDUEVIEW",
            "INSPECTION_VIEW", "INSPECTION_CREATE", "INSPECTION_SUBMIT",
            "MAINTENANCE_VIEW", "MAINTENANCE_CREATE",
            "HISTORY_VIEW",
            "REPORTDASHBOARDVIEW", "REPORTASSETVIEW", "REPORTBORROWINGVIEW",
            "NOTIFICATION_VIEW", "NOTIFICATIONMARKREAD"
    );

    /**
     * مسؤول الاعتماد — 8 صلاحيات (ROLE-05، §2.3 + §2.5):
     * اعتماد/رفض طلبات الاستعارة «نعم» (+ عرض الطلبات لمراجعتها — FR-092)،
     * تقارير الطلبات، لوحة تحكم، إشعارات. الثلاث الأولى مطابقة للبذرة
     * المرجعية (AccessControlSeeder)؛ الأربع المضافة من §2.5/FR-028/§3.15.
     * الدفعة 2: + BORROWING_EXTEND — يقرر طلبات التمديد (FR-100، مع
     * BORROWING_APPROVE)؛ البذرة المرجعية لم تكن تعرف التمديد أصلاً.
     */
    public static final List<String> APPROVER_PERMISSIONS = List.of(
            "BORROWING_VIEW", "BORROWING_APPROVE", "BORROWING_REJECT", "BORROWING_EXTEND",
            "REPORTDASHBOARDVIEW", "REPORTBORROWINGVIEW",
            "NOTIFICATION_VIEW", "NOTIFICATIONMARKREAD"
    );

    /**
     * فني الصيانة — 17 صلاحية (ROLE-06، §2.3 + §2.5):
     * تسجيل الفحص «نعم»، إنشاء بلاغ صيانة «نعم»، تنفيذ الصيانة «نعم»
     * (وحده)، عرض سجل دورة الحياة «محدود»، تقارير الصيانة، تسجيل التكاليف
     * (§2.3: «تسجيل الإجراءات والقطع والتكاليف»)، ولا يغيّر حالة أصل
     * (قيد §2.3: لا اعتبار أصل متاحاً قبل استكمال الصيانة والفحص والاعتماد).
     */
    public static final List<String> TECHNICIAN_PERMISSIONS = List.of(
            "ASSET_VIEW",
            "QR_VIEW", "QR_SCAN",
            "INSPECTION_VIEW", "INSPECTION_CREATE", "INSPECTION_SUBMIT",
            "MAINTENANCE_VIEW", "MAINTENANCE_CREATE", "MAINTENANCE_UPDATE",
            "MAINTENANCE_START", "MAINTENANCE_COMPLETE", "MAINTENANCECOSTVIEW",
            "HISTORY_VIEW",
            "REPORTDASHBOARDVIEW", "REPORTMAINTENANCEVIEW",
            "NOTIFICATION_VIEW", "NOTIFICATIONMARKREAD"
    );

    /**
     * الموظف / المستعير — 11 صلاحية (ROLE-07، §2.3 + §2.5):
     * عرض الأصول «المسموح فقط»، تقديم طلب استعارة «نعم»، إلغاء طلبه
     * (FR-098 — تنبيه: PLAN.md نسب الإلغاء خطأً إلى FR-100)، تقارير طلباته،
     * لوحة تحكم، إشعاراته. إنشاء بلاغ صيانة:
     * المصفوفة تقول «حسب السياسة» لكن §2.3 يسمّي «الإبلاغ عن الأعطال»
     * من مسؤولياته الصريحة، فمُنح MAINTENANCE_CREATE + MAINTENANCE_VIEW —
     * الاستثناء الوحيد الذي استند إلى §2.3 لا إلى خلية المصفوفة، وهو
     * قابل للإلغاء من المدير (FR-019). لا HISTORY_VIEW افتراضياً: عرض
     * السجل بلا تقييد نطاق (FR-023 — لم يُبنَ بعد) كان سيكشف سجلات غيره.
     * الدفعة 2: + BORROWING_EXTEND — يطلب تمديد إعارته هو (FR-100).
     */
    public static final List<String> EMPLOYEE_PERMISSIONS = List.of(
            "ASSET_VIEW",
            "BORROWING_VIEW", "BORROWING_CREATE", "BORROWING_CANCEL", "BORROWING_EXTEND",
            "MAINTENANCE_VIEW", "MAINTENANCE_CREATE",
            "REPORTDASHBOARDVIEW", "REPORTBORROWINGVIEW",
            "NOTIFICATION_VIEW", "NOTIFICATIONMARKREAD"
    );

    /**
     * المراجع — 17 صلاحية (ROLE-08، §2.3 + §2.5):
     * عرض الأصول «نطاق المراجعة»، عرض التصنيفات/المواقع/QR، عرض سجل دورة
     * الحياة «نعم»، عرض سجل التدقيق «نعم»، تقارير المراجعة (عرض + تصدير +
     * توثيق ملاحظات — §2.3: «توثيق الملاحظات ونتائج التدقيق»)، ومراجعة
     * سجلات الاستعارة والصيانة والفحص (§2.3) — عرض فقط، بلا أي تعديل.
     */
    public static final List<String> AUDITOR_PERMISSIONS = List.of(
            "ASSET_VIEW",
            "CATEGORY_VIEW", "LOCATION_VIEW",
            "QR_VIEW",
            "BORROWING_VIEW",
            "INSPECTION_VIEW",
            "MAINTENANCE_VIEW",
            "HISTORY_VIEW", "HISTORY_EXPORT",
            "AUDITLOGVIEW", "AUDITREPORTVIEW", "AUDITREPORTEXPORT", "AUDITNOTECREATE",
            "REPORTDASHBOARDVIEW",
            "ASSET_EXPORT",
            "NOTIFICATION_VIEW", "NOTIFICATIONMARKREAD"
    );

    /** الصلاحيات الافتراضية لكل دور (عدا مدير النظام: الكل) — للبذرة والاختبارات. */
    public static final Map<String, List<String>> DEFAULT_ROLE_PERMISSIONS = Map.of(
            "مدير المؤسسة", ORG_MANAGER_PERMISSIONS,
            "مدير الأصول", ASSET_MANAGER_PERMISSIONS,
            "أمين المستودع", STOREKEEPER_PERMISSIONS,
            "مسؤول الاعتماد", APPROVER_PERMISSIONS,
            "فني الصيانة", TECHNICIAN_PERMISSIONS,
            "الموظف / المستعير", EMPLOYEE_PERMISSIONS,
            "المراجع", AUDITOR_PERMISSIONS
    );
}
