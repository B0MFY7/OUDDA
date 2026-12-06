package com.oudda.service;

import com.oudda.model.Asset;
import com.oudda.model.AssetHistory;
import com.oudda.model.BorrowingRecord;
import com.oudda.model.BorrowingRequest;
import com.oudda.model.MaintenanceRecord;
import com.oudda.model.MaintenanceRequest;
import com.oudda.repository.AssetHistoryRepository;
import com.oudda.repository.AssetRepository;
import com.oudda.repository.BorrowingRecordRepository;
import com.oudda.repository.BorrowingRequestRepository;
import com.oudda.repository.MaintenanceRecordRepository;
import com.oudda.repository.MaintenanceRequestRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * التقارير والإحصائيات — §3.17 (FR-194…FR-207)، الدفعة 4.
 * التقارير التسعة حرفياً من SRS: عام، حسب التصنيف، حسب الموقع، الحالة
 * التشغيلية، الاستعارة، التأخر، الصيانة، تكاليف الصيانة، دورة حياة أصل.
 *
 * <p>قرار موثق (تعارض ك-7): لا تقرير مالي مستقل بذاته في §3.17 — تقرير
 * تكاليف الصيانة (FR-201) هو «التقرير المالي» الأقرب، وصلاحية
 * {@code REPORTFINANCIALVIEW} تُفحص معه. إن أراد صاحب المشروع تقريراً
 * مالياً أوسع (مشتريات/ميزانية) فهو خارج §3.17 ويحتاج قراراً جديداً.
 *
 * <p>«متأخر» مشتقة دائماً (تجاوز موعد الإرجاع لإعارة نشطة) لا حالة
 * مخزنة — §1.6 في PLAN.md.
 */
@Service
@Transactional(readOnly = true)
public class ReportService {

    /** مفاتيح التقارير التسعة — تُستخدم في المسارات والـAPI والاختبارات. */
    public static final List<String> REPORT_KEYS = List.of(
            "assets", "by-category", "by-location", "by-status", "borrowing",
            "overdue", "maintenance", "maintenance-costs", "asset-lifecycle");

    public static final Map<String, String> REPORT_TITLES = Map.of(
            "assets", "تقرير الأصول العام",
            "by-category", "تقرير الأصول حسب التصنيف",
            "by-location", "تقرير الأصول حسب الموقع",
            "by-status", "تقرير الحالة التشغيلية للأصول",
            "borrowing", "تقرير الاستعارة والإرجاع",
            "overdue", "تقرير الأصول المتأخرة",
            "maintenance", "تقرير الصيانة والأعطال",
            "maintenance-costs", "تقرير تكاليف الصيانة",
            "asset-lifecycle", "تقرير دورة حياة الأصل");

    private final AssetRepository assets;
    private final BorrowingRequestRepository requests;
    private final BorrowingRecordRepository records;
    private final MaintenanceRequestRepository maintenanceRequests;
    private final MaintenanceRecordRepository maintenanceRecords;
    private final AssetHistoryRepository history;

    public ReportService(AssetRepository assets,
                         BorrowingRequestRepository requests,
                         BorrowingRecordRepository records,
                         MaintenanceRequestRepository maintenanceRequests,
                         MaintenanceRecordRepository maintenanceRecords,
                         AssetHistoryRepository history) {
        this.assets = assets;
        this.requests = requests;
        this.records = records;
        this.maintenanceRequests = maintenanceRequests;
        this.maintenanceRecords = maintenanceRecords;
        this.history = history;
    }

    public static String assetStatusLabel(Asset.AssetStatus status) {
        return switch (status) {
            case AVAILABLE -> "متاح";
            case BORROWED -> "مستعار";
            case MAINTENANCE -> "تحت الصيانة";
            case DAMAGED -> "تالف";
            case RETIRED -> "خارج الخدمة";
        };
    }

    public static String assetConditionLabel(Asset.ConditionStatus status) {
        if (status == null) {
            return "—";
        }
        return switch (status) {
            case EXCELLENT -> "ممتاز";
            case GOOD -> "جيد";
            case FAIR -> "مقبول";
            case POOR -> "ضعيف";
            case DAMAGED -> "تالف";
        };
    }

    private static String text(String value) {
        return value == null ? "—" : value;
    }

    private static String dateText(Object value) {
        return value == null ? "—" : String.valueOf(value);
    }

    /** التقرير العام للأصول (FR-194): كل الأصول ببياناتها الأساسية. */
    public ExportService.ReportTable assetsReport() {
        List<List<String>> rows = new ArrayList<>();
        for (Asset asset : assets.findAll()) {
            rows.add(List.of(
                    asset.getAssetTag(),
                    asset.getName(),
                    text(asset.getCategory() == null ? null : asset.getCategory().getName()),
                    text(asset.getLocation() == null ? null : asset.getLocation().getName()),
                    assetStatusLabel(asset.getStatus()),
                    assetConditionLabel(asset.getConditionStatus()),
                    text(asset.getSerialNumber()),
                    dateText(asset.getPurchaseDate()),
                    asset.getPurchaseCost() == null ? "—" : asset.getPurchaseCost().toPlainString()));
        }
        return new ExportService.ReportTable(REPORT_TITLES.get("assets"),
                List.of("المعرف", "الاسم", "التصنيف", "الموقع", "الحالة", "الحالة المادية",
                        "الرقم التسلسلي", "تاريخ الشراء", "القيمة"), rows);
    }

    /** حسب التصنيف (FR-195): عدد الأصول في كل تصنيف. */
    public ExportService.ReportTable byCategoryReport() {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (Asset asset : assets.findAll()) {
            String name = asset.getCategory() == null ? "بلا تصنيف" : asset.getCategory().getName();
            counts.merge(name, 1L, Long::sum);
        }
        List<List<String>> rows = new ArrayList<>();
        counts.forEach((name, count) -> rows.add(List.of(name, String.valueOf(count))));
        return new ExportService.ReportTable(REPORT_TITLES.get("by-category"),
                List.of("التصنيف", "عدد الأصول"), rows);
    }

    /** حسب الموقع (FR-196): عدد الأصول في كل موقع. */
    public ExportService.ReportTable byLocationReport() {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (Asset asset : assets.findAll()) {
            String name = asset.getLocation() == null ? "بلا موقع" : asset.getLocation().getName();
            counts.merge(name, 1L, Long::sum);
        }
        List<List<String>> rows = new ArrayList<>();
        counts.forEach((name, count) -> rows.add(List.of(name, String.valueOf(count))));
        return new ExportService.ReportTable(REPORT_TITLES.get("by-location"),
                List.of("الموقع", "عدد الأصول"), rows);
    }

    /** الحالة التشغيلية (FR-197): عدد الأصول في كل حالة من الحالات الخمس. */
    public ExportService.ReportTable byStatusReport() {
        List<List<String>> rows = new ArrayList<>();
        for (Asset.AssetStatus status : Asset.AssetStatus.values()) {
            rows.add(List.of(assetStatusLabel(status),
                    String.valueOf(assets.countByStatus(status))));
        }
        return new ExportService.ReportTable(REPORT_TITLES.get("by-status"),
                List.of("الحالة التشغيلية", "عدد الأصول"), rows);
    }

    /** الاستعارة والإرجاع (FR-198): كل طلبات الاستعارة بحالاتها. */
    public ExportService.ReportTable borrowingReport() {
        List<List<String>> rows = new ArrayList<>();
        for (BorrowingRequest request : requests.findAll()) {
            rows.add(List.of(
                    String.valueOf(request.getId()),
                    text(request.getAsset() == null ? null : request.getAsset().getAssetTag()),
                    text(request.getAsset() == null ? null : request.getAsset().getName()),
                    text(request.getRequester() == null ? null : request.getRequester().getName()),
                    requestStatusLabel(request.getStatus()),
                    dateText(request.getStartDate()),
                    dateText(request.getDueDate()),
                    text(request.getPurpose())));
        }
        return new ExportService.ReportTable(REPORT_TITLES.get("borrowing"),
                List.of("رقم الطلب", "معرف الأصل", "الأصل", "المستعير", "الحالة",
                        "تاريخ الاستلام", "موعد الإرجاع", "الغرض"), rows);
    }

    public static String requestStatusLabel(BorrowingRequest.RequestStatus status) {
        return switch (status) {
            case PENDING -> "معلّق";
            case APPROVED -> "معتمد";
            case REJECTED -> "مرفوض";
            case CANCELLED -> "ملغى";
        };
    }

    /** التأخر (FR-199): إعارات نشطة تجاوزت موعد الإرجاع — مشتقة لا مخزنة. */
    public ExportService.ReportTable overdueReport() {
        List<List<String>> rows = new ArrayList<>();
        LocalDateTime now = LocalDateTime.now();
        for (BorrowingRecord record : records.findAll()) {
            if (record.getStatus() == BorrowingRecord.RecordStatus.ACTIVE
                    && record.getDueAt() != null && record.getDueAt().isBefore(now)) {
                rows.add(List.of(
                        text(record.getAsset() == null ? null : record.getAsset().getAssetTag()),
                        text(record.getAsset() == null ? null : record.getAsset().getName()),
                        text(record.getBorrower() == null ? null : record.getBorrower().getName()),
                        dateText(record.getDueAt()),
                        String.valueOf(java.time.Duration.between(record.getDueAt(), now).toDays())));
            }
        }
        return new ExportService.ReportTable(REPORT_TITLES.get("overdue"),
                List.of("معرف الأصل", "الأصل", "المستعير", "موعد الإرجاع", "أيام التأخر"), rows);
    }

    /** الصيانة والأعطال (FR-200): كل بلاغات الصيانة بحالاتها وأولوياتها. */
    public ExportService.ReportTable maintenanceReport() {
        List<List<String>> rows = new ArrayList<>();
        for (MaintenanceRequest request : maintenanceRequests.findAll()) {
            rows.add(List.of(
                    String.valueOf(request.getId()),
                    text(request.getAsset() == null ? null : request.getAsset().getAssetTag()),
                    text(request.getTitle()),
                    maintenanceStatusLabel(request.getStatus()),
                    request.getPriority() == null ? "—" : request.getPriority().name(),
                    text(request.getReportedBy() == null ? null : request.getReportedBy().getName()),
                    text(request.getAssignedTo() == null ? null : request.getAssignedTo().getName()),
                    dateText(request.getReportedAt())));
        }
        return new ExportService.ReportTable(REPORT_TITLES.get("maintenance"),
                List.of("رقم البلاغ", "معرف الأصل", "العنوان", "الحالة", "الأولوية",
                        "المُبلِّغ", "الفني", "تاريخ البلاغ"), rows);
    }

    public static String maintenanceStatusLabel(MaintenanceRequest.MaintenanceStatus status) {
        return switch (status) {
            case OPEN -> "مفتوح";
            case ASSIGNED -> "مسند";
            case IN_PROGRESS -> "قيد التنفيذ";
            case COMPLETED -> "مكتمل";
            case REJECTED -> "مرفوض";
        };
    }

    /** تكاليف الصيانة (FR-201): سجلات الإصلاح بتكاليفها + إجمالي. */
    public ExportService.ReportTable maintenanceCostsReport() {
        List<List<String>> rows = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (MaintenanceRecord record : maintenanceRecords.findAll()) {
            BigDecimal cost = record.getCost() == null ? BigDecimal.ZERO : record.getCost();
            total = total.add(cost);
            rows.add(List.of(
                    text(record.getAsset() == null ? null : record.getAsset().getAssetTag()),
                    text(record.getTechnician() == null ? null : record.getTechnician().getName()),
                    text(record.getActionTaken()),
                    text(record.getPartsUsed()),
                    cost.toPlainString(),
                    text(record.getCurrency()),
                    dateText(record.getStartedAt()),
                    dateText(record.getCompletedAt())));
        }
        rows.add(List.of("الإجمالي", "", "", "", total.toPlainString(), "", "", ""));
        return new ExportService.ReportTable(REPORT_TITLES.get("maintenance-costs"),
                List.of("معرف الأصل", "الفني", "الإجراء المتخذ", "قطع الغيار", "التكلفة",
                        "العملة", "بدء الإصلاح", "انتهاء الإصلاح"), rows);
    }

    /** دورة حياة أصل (FR-202): سجل أحداث أصل واحد زمنياً. */
    public ExportService.ReportTable assetLifecycleReport(Long assetId) {
        Asset asset = assets.findById(assetId)
                .orElseThrow(() -> new IllegalArgumentException("الأصل غير موجود"));
        List<List<String>> rows = new ArrayList<>();
        List<AssetHistory> events = history.findByAssetIdOrderByEventAtDesc(assetId);
        for (AssetHistory event : events) {
            rows.add(List.of(
                    dateText(event.getEventAt()),
                    text(event.getEventType()),
                    text(event.getUser() == null ? null : event.getUser().getName()),
                    text(event.getDescription())));
        }
        return new ExportService.ReportTable(
                REPORT_TITLES.get("asset-lifecycle") + " — " + asset.getAssetTag() + " (" + asset.getName() + ")",
                List.of("التاريخ", "نوع الحدث", "المنفذ", "الوصف"), rows);
    }

    /** موزّع التقارير التسعة — مفتاح غير معروف يرفض برسالة واضحة. */
    public ExportService.ReportTable report(String key, Long assetId) {
        return switch (key) {
            case "assets" -> assetsReport();
            case "by-category" -> byCategoryReport();
            case "by-location" -> byLocationReport();
            case "by-status" -> byStatusReport();
            case "borrowing" -> borrowingReport();
            case "overdue" -> overdueReport();
            case "maintenance" -> maintenanceReport();
            case "maintenance-costs" -> maintenanceCostsReport();
            case "asset-lifecycle" -> {
                if (assetId == null) {
                    throw new IllegalArgumentException("تقرير دورة الحياة يتطلب تحديد الأصل");
                }
                yield assetLifecycleReport(assetId);
            }
            default -> throw new IllegalArgumentException("تقرير غير معروف: " + key);
        };
    }
}
