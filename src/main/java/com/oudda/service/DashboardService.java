package com.oudda.service;

import com.oudda.model.ActivityLog;
import com.oudda.model.Asset;
import com.oudda.model.BorrowingRecord;
import com.oudda.model.BorrowingRequest;
import com.oudda.model.MaintenanceRequest;
import com.oudda.model.User;
import com.oudda.repository.ActivityLogRepository;
import com.oudda.repository.AssetCategoryRepository;
import com.oudda.repository.AssetLocationRepository;
import com.oudda.repository.AssetRepository;
import com.oudda.repository.BorrowingRecordRepository;
import com.oudda.repository.BorrowingRequestRepository;
import com.oudda.repository.MaintenanceRequestRepository;
import com.oudda.repository.NotificationRepository;
import com.oudda.repository.RoleRepository;
import com.oudda.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * لوحة التحكم — §3.5 (FR-028…FR-042).
 * لوحة حسب الدور والصلاحية (FR-028): كل دور يرى عدّادات وقوائم تخصه فعلاً
 * وكلها من قاعدة البيانات — بلا أرقام وهمية. إحصائيات الحالة: الإجمالي،
 * المتاحة، المستعارة، المتأخرة (مشتقة من تجاوز موعد الإرجاع — §1.6)،
 * تحت الصيانة، التالفة، الخارجة من الخدمة، وملخص طلبات الاستعارة
 * والصيانة (FR-029…FR-037)، وأحدث الأنشطة ضمن نطاق صلاحيات المستخدم
 * (FR-038). كل روابط البطاقات والصفوف تشير إلى صفحات مبنية فعلاً
 * (الأصول، إدارة المستخدمين/الأدوار) — لا روابط ميتة (FR-042).
 *
 * <p>نطاق العرض: كل قائمة تُبنى من استعلام مقيّد بالمستخدم نفسه حيث ينص
 * SRS على ذلك (طلباتي، إعاراتي، صيانتي المسندة). التقييد الكامل بالنطاق
 * المؤسسي/الموقعي (FR-023، §2.7) لم يُبنَ بعد — اللوحة تعرض الإحصائيات
 * العامة فقط للأدوار التي تملك صلاحية تقارير الأصول (REPORTASSETVIEW).
 */
@Service
@Transactional(readOnly = true)
public class DashboardService {

    public record DashboardStats(
            long totalAssets,
            long availableAssets,
            long borrowedAssets,
            long maintenanceAssets,
            long damagedAssets,
            long retiredAssets,
            long pendingRequests,
            long openMaintenance,
            long activeBorrowings
    ) {
    }

    /** صف طلب استعارة في اللوحة — بيانات منسوخة داخل المعاملة (بلا كيانات كسولة). */
    public record RequestRow(Long id, Long assetId, String assetTag, String assetName, String requesterName,
                             LocalDate dueDate, String status, LocalDateTime createdAt) {
    }

    /** صف إعارة نشطة في اللوحة. */
    public record BorrowingRow(Long id, Long assetId, String assetTag, String assetName,
                               LocalDateTime dueAt, boolean overdue) {
    }

    /** صف صيانة مسندة في اللوحة. */
    public record MaintenanceRow(Long id, Long assetId, String title, String assetTag, String assetName,
                                 String status, String priority, LocalDateTime reportedAt) {
    }

    /** صف نشاط حديث في اللوحة (FR-038). */
    public record ActivityRow(String actorName, String action, String description, LocalDateTime createdAt) {
    }

    /**
     * لوحة دور معينة: عدّادات وقوائم وأعلام إظهار. الأعلام تحددها صلاحيات
     * المستخدم الفعلية — لا دوره الاسمي وحده — لأن الصلاحيات قد تُعدَّل
     * من واجهة إدارة الأدوار (FR-019).
     */
    public record RoleDashboard(
            String userName,
            List<String> roleNames,
            DashboardStats stats,
            boolean showAssetStats,
            boolean showAdminCounts,
            long userCount,
            long roleCount,
            long categoryCount,
            long locationCount,
            boolean showPendingRequests,
            long pendingRequestCount,
            List<RequestRow> pendingRequests,
            boolean showApprovedAwaitingIssue,
            List<RequestRow> approvedRequests,
            boolean showMyRequests,
            List<RequestRow> myRequests,
            boolean showMyBorrowings,
            List<BorrowingRow> myBorrowings,
            long myOverdueCount,
            boolean showAssignedMaintenance,
            List<MaintenanceRow> assignedMaintenance,
            boolean showOpenMaintenance,
            long openMaintenanceCount,
            boolean showRecentActivity,
            List<ActivityRow> recentActivity,
            boolean showOverdue,
            long overdueCount,
            long unreadNotifications
    ) {
    }

    private final AssetRepository assets;
    private final BorrowingRequestRepository requests;
    private final BorrowingRecordRepository records;
    private final MaintenanceRequestRepository maintenance;
    private final UserRepository users;
    private final RoleRepository roles;
    private final AssetCategoryRepository categories;
    private final AssetLocationRepository locations;
    private final NotificationRepository notifications;
    private final ActivityLogRepository activityLogs;

    public DashboardService(AssetRepository assets,
                            BorrowingRequestRepository requests,
                            BorrowingRecordRepository records,
                            MaintenanceRequestRepository maintenance,
                            UserRepository users,
                            RoleRepository roles,
                            AssetCategoryRepository categories,
                            AssetLocationRepository locations,
                            NotificationRepository notifications,
                            ActivityLogRepository activityLogs) {
        this.assets = assets;
        this.requests = requests;
        this.records = records;
        this.maintenance = maintenance;
        this.users = users;
        this.roles = roles;
        this.categories = categories;
        this.locations = locations;
        this.notifications = notifications;
        this.activityLogs = activityLogs;
    }

    public DashboardStats stats() {
        return new DashboardStats(
                assets.count(),
                assets.countByStatus(Asset.AssetStatus.AVAILABLE),
                assets.countByStatus(Asset.AssetStatus.BORROWED),
                assets.countByStatus(Asset.AssetStatus.MAINTENANCE),
                assets.countByStatus(Asset.AssetStatus.DAMAGED),
                assets.countByStatus(Asset.AssetStatus.RETIRED),
                requests.countByStatus(BorrowingRequest.RequestStatus.PENDING),
                maintenance.countByStatus(MaintenanceRequest.MaintenanceStatus.OPEN),
                records.countByStatus(BorrowingRecord.RecordStatus.ACTIVE)
        );
    }

    /** لوحة المستخدم الحالي — كل الأقسام مبنية من استعلامات حقيقية مقيدة بصلاحياته. */
    public RoleDashboard dashboardFor(String email) {
        User user = users.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("المستخدم غير موجود"));
        Set<String> perms = user.permissionNames();
        DashboardStats stats = stats();
        LocalDateTime now = LocalDateTime.now();

        List<String> roleNames = user.getRoles().stream()
                .map(r -> r.getName()).sorted().toList();

        boolean showAssetStats = perms.contains("REPORTASSETVIEW");
        boolean showAdminCounts = perms.contains("ACCOUNT_VIEW");
        boolean showPending = perms.contains("BORROWING_APPROVE");
        boolean showApproved = perms.contains("BORROWING_ISSUE");
        boolean showMyRequests = perms.contains("BORROWING_CREATE");
        boolean showMyBorrowings = perms.contains("BORROWING_CREATE");
        boolean showAssigned = perms.contains("MAINTENANCE_START");
        boolean showOpenMaintenance = perms.contains("MAINTENANCE_VIEW");
        boolean showRecentActivity = perms.contains("AUDITLOGVIEW");
        boolean showOverdue = perms.contains("BORROWINGOVERDUEVIEW");

        List<RequestRow> pending = showPending
                ? requests.findTop10ByStatusOrderByCreatedAtDesc(BorrowingRequest.RequestStatus.PENDING)
                        .stream().map(this::toRequestRow).toList()
                : List.of();
        List<RequestRow> approved = showApproved
                ? requests.findTop10ByStatusOrderByCreatedAtDesc(BorrowingRequest.RequestStatus.APPROVED)
                        .stream().map(this::toRequestRow).toList()
                : List.of();
        List<RequestRow> mine = showMyRequests
                ? requests.findTop10ByRequesterOrderByCreatedAtDesc(user)
                        .stream().map(this::toRequestRow).toList()
                : List.of();
        List<BorrowingRow> myBorrowings = showMyBorrowings
                ? records.findTop10ByBorrowerAndStatusOrderByDueAtAsc(user, BorrowingRecord.RecordStatus.ACTIVE)
                        .stream().map(r -> new BorrowingRow(r.getId(), r.getAsset().getId(),
                                r.getAsset().getAssetTag(), r.getAsset().getName(),
                                r.getDueAt(), r.isOverdue())).toList()
                : List.of();
        List<MaintenanceRow> assigned = showAssigned
                ? maintenance.findTop10ByAssignedToAndStatusInOrderByReportedAtDesc(user,
                                List.of(MaintenanceRequest.MaintenanceStatus.OPEN,
                                        MaintenanceRequest.MaintenanceStatus.ASSIGNED,
                                        MaintenanceRequest.MaintenanceStatus.IN_PROGRESS))
                        .stream().map(m -> new MaintenanceRow(m.getId(), m.getAsset().getId(), m.getTitle(),
                                m.getAsset().getAssetTag(), m.getAsset().getName(),
                                m.getStatus().name(), m.getPriority().name(), m.getReportedAt())).toList()
                : List.of();
        List<ActivityRow> recent = showRecentActivity
                ? activityLogs.findTop10ByOrderByCreatedAtDesc().stream()
                        .map(a -> new ActivityRow(
                                a.getUser() == null ? "النظام" : a.getUser().getName(),
                                a.getAction(), a.getDescription(), a.getCreatedAt())).toList()
                : List.of();

        return new RoleDashboard(
                user.getName(),
                roleNames,
                stats,
                showAssetStats,
                showAdminCounts,
                showAdminCounts ? users.count() : 0,
                showAdminCounts ? roles.count() : 0,
                showAssetStats ? categories.count() : 0,
                showAssetStats ? locations.count() : 0,
                showPending,
                showPending ? requests.countByStatus(BorrowingRequest.RequestStatus.PENDING) : 0,
                pending,
                showApproved,
                approved,
                showMyRequests,
                mine,
                showMyBorrowings,
                myBorrowings,
                records.countByBorrowerAndStatusAndDueAtBefore(user, BorrowingRecord.RecordStatus.ACTIVE, now),
                showAssigned,
                assigned,
                showOpenMaintenance,
                showOpenMaintenance ? maintenance.countByStatus(MaintenanceRequest.MaintenanceStatus.OPEN) : 0,
                showRecentActivity,
                recent,
                showOverdue,
                showOverdue ? records.countByStatusAndDueAtBefore(BorrowingRecord.RecordStatus.ACTIVE, now) : 0,
                notifications.countByUserAndReadAtIsNull(user)
        );
    }

    private RequestRow toRequestRow(BorrowingRequest r) {
        return new RequestRow(r.getId(), r.getAsset().getId(),
                r.getAsset().getAssetTag(), r.getAsset().getName(),
                r.getRequester().getName(), r.getDueDate(),
                r.getStatus().name(), r.getCreatedAt());
    }
}
