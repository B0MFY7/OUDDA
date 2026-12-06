package com.oudda.service;

import com.oudda.model.ActivityLog;
import com.oudda.model.Asset;
import com.oudda.model.AssetHistory;
import com.oudda.model.BorrowingRequest;
import com.oudda.model.MaintenanceRequest;
import com.oudda.model.User;
import com.oudda.repository.ActivityLogRepository;
import com.oudda.repository.AssetHistoryRepository;
import com.oudda.repository.AssetRepository;
import com.oudda.repository.BorrowingRequestRepository;
import com.oudda.repository.MaintenanceRequestRepository;
import com.oudda.repository.UserRepository;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * البحث العام — §3.19 (FR-216…FR-221)، الدفعة 3.
 *
 * <p>بحث موحد في ست مجموعات (FR-217…220): الأصول (الاسم/المعرف/
 * التسلسلي)، المستخدمون (الاسم/اسم المستخدم/البريد)، طلبات الاستعارة
 * والصيانة (الرقم أو الخصائص)، السجل التاريخي وسجل الأنشطة.
 * <p>احترام الصلاحيات (FR-221) — لا تظهر مجموعة إطلاقاً لمن بلا
 * صلاحيتها، ونطاق طلبات الاستعارة والصيانة هو نطاق قوائمها نفسها
 * (يُعاد استخدام listRequests في الخدمتين، فلا منطق نطاق مكرر
 * يفترق): المعتمِد ومسؤول التسليم يريان كل الطلبات، والفني يرى
 * المسندة إليه والمفتوحة غير المسندة، وغيرهما طلباته/بلاغاته فقط.
 * <p>قواعد موثقة: الاستعلام أقل من حرفين يُعيد فراغاً مع تلميح
 * (لا بحث بحرف واحد)؛ كل مجموعة بحد أقصى 10 نتائج (ترقيم الإصدار
 * الأول، NFR-004)؛ الاستعلام الرقمي يطابق أيضاً رقم السجل مباشرةً.
 */
@Service
@Transactional(readOnly = true)
public class SearchService {

    /** أقل طول استعلام — حرف واحد يطابق كل شيء تقريباً فلا يُبحث به. */
    public static final int MIN_QUERY_LENGTH = 2;

    /** حد نتائج كل مجموعة — ترقيم الإصدار الأول (NFR-004). */
    public static final int MAX_PER_GROUP = 10;

    /** نتيجة واحدة — url قد يكون null (سجل الأنشطة بلا صفحة عرض حتى الدفعة 6). */
    public record SearchHit(String kind, Long id, String title, String subtitle, String url) {
    }

    /** نتائج البحث مجمّعة — مجموعة بلا صلاحية تُعاد فارغة وتُخفى في القالب. */
    public record SearchResults(String query,
                                List<SearchHit> assets,
                                List<SearchHit> users,
                                List<SearchHit> borrowingRequests,
                                List<SearchHit> maintenanceRequests,
                                List<SearchHit> history,
                                List<SearchHit> activity) {
        public int total() {
            return assets.size() + users.size() + borrowingRequests.size()
                    + maintenanceRequests.size() + history.size() + activity.size();
        }

        public boolean isEmpty() {
            return total() == 0;
        }
    }

    private final AssetRepository assets;
    private final UserRepository users;
    private final BorrowingRequestRepository borrowingRequests;
    private final MaintenanceRequestRepository maintenanceRequests;
    private final AssetHistoryRepository history;
    private final ActivityLogRepository activityLogs;
    private final BorrowingService borrowingService;
    private final MaintenanceService maintenanceService;

    public SearchService(AssetRepository assets,
                         UserRepository users,
                         BorrowingRequestRepository borrowingRequests,
                         MaintenanceRequestRepository maintenanceRequests,
                         AssetHistoryRepository history,
                         ActivityLogRepository activityLogs,
                         BorrowingService borrowingService,
                         MaintenanceService maintenanceService) {
        this.assets = assets;
        this.users = users;
        this.borrowingRequests = borrowingRequests;
        this.maintenanceRequests = maintenanceRequests;
        this.history = history;
        this.activityLogs = activityLogs;
        this.borrowingService = borrowingService;
        this.maintenanceService = maintenanceService;
    }

    public User loadUser(String email) {
        User user = users.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("المستخدم غير موجود"));
        user.getRoles().size();
        user.getRoles().forEach(r -> r.getPermissions().size());
        return user;
    }

    public SearchResults search(User actor, String rawQuery) {
        String q = rawQuery == null ? "" : rawQuery.trim();
        if (q.length() < MIN_QUERY_LENGTH) {
            return new SearchResults(q, List.of(), List.of(), List.of(),
                    List.of(), List.of(), List.of());
        }
        Optional<Long> numericId = parseNumericId(q);
        return new SearchResults(q,
                searchAssets(actor, q),
                searchUsers(actor, q),
                searchBorrowingRequests(actor, q, numericId),
                searchMaintenanceRequests(actor, q, numericId),
                searchHistory(actor, q),
                searchActivity(actor, q));
    }

    // ---------- الأصول (FR-217) ----------

    private List<SearchHit> searchAssets(User actor, String q) {
        if (!actor.hasPermission("ASSET_VIEW")) {
            return List.of();
        }
        return assets.findByNameContainingIgnoreCaseOrAssetTagContainingIgnoreCaseOrSerialNumberContainingIgnoreCase(
                        q, q, q, PageRequest.of(0, MAX_PER_GROUP)).getContent().stream()
                .map(a -> new SearchHit("ASSET", a.getId(), a.getName(),
                        a.getAssetTag()
                                + (a.getSerialNumber() != null && !a.getSerialNumber().isBlank()
                                ? " — تسلسلي: " + a.getSerialNumber() : ""),
                        "/assets/" + a.getId()))
                .toList();
    }

    // ---------- المستخدمون (FR-218) ----------

    private List<SearchHit> searchUsers(User actor, String q) {
        if (!actor.hasPermission("ACCOUNT_VIEW")) {
            return List.of();
        }
        return users.findByNameContainingIgnoreCaseOrUsernameContainingIgnoreCaseOrEmailContainingIgnoreCase(
                        q, q, q, PageRequest.of(0, MAX_PER_GROUP)).getContent().stream()
                .map(u -> new SearchHit("USER", u.getId(), u.getName(),
                        (u.getUsername() != null ? u.getUsername() + " — " : "") + u.getEmail(),
                        "/admin/users/" + u.getId()))
                .toList();
    }

    // ---------- طلبات الاستعارة (FR-219) ----------

    private List<SearchHit> searchBorrowingRequests(User actor, String q, Optional<Long> numericId) {
        if (!actor.hasPermission("BORROWING_VIEW")) {
            return List.of();
        }
        List<BorrowingRequest> candidates;
        boolean seesAll = actor.hasPermission("BORROWING_APPROVE")
                || actor.hasPermission("BORROWING_ISSUE");
        if (seesAll) {
            candidates = new ArrayList<>(borrowingRequests
                    .findByPurposeContainingIgnoreCaseOrAsset_NameContainingIgnoreCaseOrAsset_AssetTagContainingIgnoreCase(
                            q, q, q, PageRequest.of(0, MAX_PER_GROUP)).getContent());
            numericId.flatMap(borrowingRequests::findById)
                    .ifPresent(r -> {
                        if (candidates.stream().noneMatch(x -> x.getId().equals(r.getId()))) {
                            candidates.add(r);
                        }
                    });
        } else {
            candidates = borrowingService.listRequests(actor, null);
        }
        return candidates.stream()
                .filter(r -> matchesBorrowing(r, q, numericId))
                .limit(MAX_PER_GROUP)
                .map(r -> new SearchHit("BORROWING_REQUEST", r.getId(),
                        "طلب استعارة #" + r.getId() + " — " + r.getAsset().getName(),
                        (r.getPurpose() != null ? r.getPurpose() : "") + " — " + r.getStatusLabel(),
                        "/borrowings/" + r.getId()))
                .toList();
    }

    private boolean matchesBorrowing(BorrowingRequest r, String q, Optional<Long> numericId) {
        if (numericId.isPresent() && r.getId().equals(numericId.get())) {
            return true;
        }
        return containsIgnoreCase(r.getPurpose(), q)
                || containsIgnoreCase(r.getAsset().getName(), q)
                || containsIgnoreCase(r.getAsset().getAssetTag(), q);
    }

    // ---------- طلبات الصيانة (FR-219) ----------

    private List<SearchHit> searchMaintenanceRequests(User actor, String q, Optional<Long> numericId) {
        if (!actor.hasPermission("MAINTENANCE_VIEW")) {
            return List.of();
        }
        List<MaintenanceRequest> candidates;
        boolean seesAll = actor.hasPermission("MAINTENANCE_ASSIGN")
                || actor.hasPermission("AUDITLOGVIEW");
        if (seesAll) {
            candidates = new ArrayList<>(maintenanceRequests
                    .findByTitleContainingIgnoreCaseOrDescriptionContainingIgnoreCaseOrAsset_NameContainingIgnoreCaseOrAsset_AssetTagContainingIgnoreCase(
                            q, q, q, q, PageRequest.of(0, MAX_PER_GROUP)).getContent());
            numericId.flatMap(maintenanceRequests::findById)
                    .ifPresent(r -> {
                        if (candidates.stream().noneMatch(x -> x.getId().equals(r.getId()))) {
                            candidates.add(r);
                        }
                    });
        } else {
            // النطاق نفسه كالقائمة: الفني مسنداته + المفتوحة غير المسندة، وغيرهما بلاغاته.
            candidates = maintenanceService.listRequests(actor, null);
        }
        return candidates.stream()
                .filter(r -> matchesMaintenance(r, q, numericId))
                .limit(MAX_PER_GROUP)
                .map(r -> new SearchHit("MAINTENANCE_REQUEST", r.getId(),
                        r.getTitle(),
                        r.getAsset().getAssetTag() + " — " + r.getStatusLabel(),
                        "/maintenance/" + r.getId()))
                .toList();
    }

    private boolean matchesMaintenance(MaintenanceRequest r, String q, Optional<Long> numericId) {
        if (numericId.isPresent() && r.getId().equals(numericId.get())) {
            return true;
        }
        return containsIgnoreCase(r.getTitle(), q)
                || containsIgnoreCase(r.getDescription(), q)
                || containsIgnoreCase(r.getAsset().getName(), q)
                || containsIgnoreCase(r.getAsset().getAssetTag(), q);
    }

    // ---------- السجلات (FR-220) ----------

    private List<SearchHit> searchHistory(User actor, String q) {
        if (!actor.hasPermission("HISTORY_VIEW")) {
            return List.of();
        }
        return history.findByDescriptionContainingIgnoreCaseOrEventTypeContainingIgnoreCase(
                        q, q, PageRequest.of(0, MAX_PER_GROUP)).getContent().stream()
                .map(e -> new SearchHit("HISTORY", e.getId(), e.getEventType(),
                        e.getDescription(),
                        e.getAsset() != null ? "/assets/" + e.getAsset().getId() : null))
                .toList();
    }

    private List<SearchHit> searchActivity(User actor, String q) {
        if (!actor.hasPermission("AUDITLOGVIEW")) {
            return List.of();
        }
        return activityLogs.findByActionContainingIgnoreCaseOrDescriptionContainingIgnoreCaseOrEntityTypeContainingIgnoreCase(
                        q, q, q, PageRequest.of(0, MAX_PER_GROUP)).getContent().stream()
                .map(a -> new SearchHit("ACTIVITY", a.getId(), a.getAction(),
                        a.getDescription(),
                        null))
                .toList();
    }

    // ---------- مساعدات ----------

    private static Optional<Long> parseNumericId(String q) {
        if (q == null || q.isBlank() || !q.chars().allMatch(Character::isDigit)) {
            return Optional.empty();
        }
        try {
            return Optional.of(Long.parseLong(q));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    private static boolean containsIgnoreCase(String haystack, String needle) {
        return haystack != null && needle != null
                && haystack.toLowerCase().contains(needle.toLowerCase());
    }
}
