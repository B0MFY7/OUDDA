package com.oudda;

import com.oudda.model.Asset;
import com.oudda.model.AssetCategory;
import com.oudda.model.BorrowingExtension;
import com.oudda.model.BorrowingRecord;
import com.oudda.model.BorrowingRequest;
import com.oudda.model.User;
import com.oudda.repository.ActivityLogRepository;
import com.oudda.repository.AssetCategoryRepository;
import com.oudda.repository.AssetRepository;
import com.oudda.repository.BorrowingRecordRepository;
import com.oudda.repository.RoleRepository;
import com.oudda.service.AdminService;
import com.oudda.service.BorrowingService;
import com.oudda.service.HistoryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * تدفقات الاستعارة خدمياً (FR-086…FR-124، الدفعة 2 — AT-047…AT-060):
 * طلب ← اعتماد/رفض ← إلغاء ← تسليم ← تمديد ← إرجاع، مع سجل دورة
 * الحياة وسجل التدقيق في كل خطوة. تنبيه الأرقام: FR-098 إلغاء و
 * FR-100 تمديد في نص SRS (PLAN.md بدّلهما).
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class BorrowingServiceTest {

    @Autowired
    private BorrowingService borrowing;

    @Autowired
    private AdminService admin;

    @Autowired
    private RoleRepository roles;

    @Autowired
    private AssetRepository assets;

    @Autowired
    private AssetCategoryRepository categories;

    @Autowired
    private BorrowingRecordRepository records;

    @Autowired
    private HistoryService history;

    @Autowired
    private ActivityLogRepository activityLogs;

    private User employee;
    private User otherEmployee;
    private User approver;
    private User storekeeper;
    private Asset asset;

    @BeforeEach
    void setUp() {
        User bootstrap = admin.loadUserByEmail("admin@oudda.local");
        employee = makeUser(bootstrap, "موظف مستعير", "bor-emp@oudda.local", "الموظف / المستعير");
        otherEmployee = makeUser(bootstrap, "موظف آخر", "bor-emp2@oudda.local", "الموظف / المستعير");
        approver = makeUser(bootstrap, "معتمد", "bor-appr@oudda.local", "مسؤول الاعتماد");
        storekeeper = makeUser(bootstrap, "أمين مستودع", "bor-store@oudda.local", "أمين المستودع");

        AssetCategory category = new AssetCategory();
        category.setName("حواسيب");
        categories.save(category);
        asset = new Asset();
        asset.setAssetTag("OUD-BOR-001");
        asset.setName("حاسوب محمول");
        asset.setCategory(category);
        assets.save(asset);
    }

    private User makeUser(User actor, String name, String email, String roleName) {
        User user = admin.createUser(name, email, null, "Password123",
                User.AccountStatus.ACTIVE, actor);
        admin.assignRole(user.getId(), roles.findByName(roleName).orElseThrow().getId(), actor);
        return user;
    }

    private BorrowingRequest pendingRequest() {
        return borrowing.createRequest(employee.getEmail(), asset.getId(),
                LocalDate.now(), LocalDate.now().plusDays(7), "تدريب", null);
    }

    private BorrowingRecord activeRecord() {
        BorrowingRequest request = pendingRequest();
        borrowing.approve(approver.getEmail(), request.getId());
        return borrowing.issue(storekeeper.getEmail(), request.getId(), "GOOD", null);
    }

    @Test
    void fullFlow_createApproveIssueExtendReturn() {
        BorrowingRequest request = pendingRequest();
        assertEquals(BorrowingRequest.RequestStatus.PENDING, request.getStatus());

        borrowing.approve(approver.getEmail(), request.getId());
        assertEquals(BorrowingRequest.RequestStatus.APPROVED,
                borrowing.getRequest(request.getId()).getStatus());
        assertEquals(Asset.AssetStatus.AVAILABLE,
                assets.findById(asset.getId()).orElseThrow().getStatus());

        BorrowingRecord record = borrowing.issue(storekeeper.getEmail(), request.getId(), "GOOD", null);
        assertEquals(BorrowingRecord.RecordStatus.ACTIVE, record.getStatus());
        assertEquals(Asset.AssetStatus.BORROWED,
                assets.findById(asset.getId()).orElseThrow().getStatus());

        BorrowingExtension extension = borrowing.requestExtension(employee.getEmail(), record.getId(),
                LocalDate.now().plusDays(14), "أحتاجه أسبوعاً إضافياً");
        assertEquals(BorrowingExtension.ExtensionStatus.PENDING, extension.getStatus());
        borrowing.decideExtension(approver.getEmail(), extension.getId(), true, null);
        BorrowingRecord extended = records.findById(record.getId()).orElseThrow();
        assertEquals(LocalDate.now().plusDays(14), extended.getDueAt().toLocalDate());

        BorrowingRecord returned = borrowing.returnAsset(storekeeper.getEmail(), record.getId(),
                "GOOD", null);
        assertEquals(BorrowingRecord.RecordStatus.RETURNED, returned.getStatus());
        assertEquals(Asset.AssetStatus.AVAILABLE,
                assets.findById(asset.getId()).orElseThrow().getStatus());

        List<String> events = history.historyForAsset(asset.getId()).stream()
                .map(e -> e.getEventType()).toList();
        assertTrue(events.contains("BORROWING_REQUEST_CREATED"));
        assertTrue(events.contains("BORROWING_REQUEST_APPROVED"));
        assertTrue(events.contains("BORROWING_ISSUED"));
        assertTrue(events.contains("BORROWING_EXTENSION_REQUESTED"));
        assertTrue(events.contains("BORROWING_EXTENSION_APPROVED"));
        assertTrue(events.contains("BORROWING_RETURNED"));
        assertTrue(activityLogs.findAll().stream()
                .anyMatch(a -> a.getAction().equals("BORROWING_APPROVE")));
    }

    @Test
    void createOnUnavailableAssetRejected() {
        asset.setStatus(Asset.AssetStatus.MAINTENANCE);
        assets.save(asset);
        assertThrows(IllegalStateException.class, () -> borrowing.createRequest(
                employee.getEmail(), asset.getId(), LocalDate.now(),
                LocalDate.now().plusDays(3), "تدريب", null));
    }

    @Test
    void conflictingApprovedRequestBlocked() {
        BorrowingRequest first = pendingRequest();
        borrowing.approve(approver.getEmail(), first.getId());
        assertThrows(IllegalStateException.class, () -> borrowing.createRequest(
                otherEmployee.getEmail(), asset.getId(), LocalDate.now(),
                LocalDate.now().plusDays(3), "تدريب", null));
        // بعد تسليم الطلب المعتمد وإرجاع الأصل يزول التعارض
        borrowing.issue(storekeeper.getEmail(), first.getId(), "GOOD", null);
        BorrowingRecord record = records.findAll().stream()
                .filter(r -> r.getAsset().getId().equals(asset.getId()))
                .findFirst().orElseThrow();
        borrowing.returnAsset(storekeeper.getEmail(), record.getId(), "GOOD", null);
        BorrowingRequest second = borrowing.createRequest(otherEmployee.getEmail(), asset.getId(),
                LocalDate.now(), LocalDate.now().plusDays(3), "تدريب", null);
        assertEquals(BorrowingRequest.RequestStatus.PENDING, second.getStatus());
    }

    @Test
    void approveSecondPendingWhileFirstApprovedUnissuedBlocked() {
        BorrowingRequest first = pendingRequest();
        BorrowingRequest second = borrowing.createRequest(otherEmployee.getEmail(), asset.getId(),
                LocalDate.now(), LocalDate.now().plusDays(3), "تدريب", null);
        borrowing.approve(approver.getEmail(), first.getId());
        assertThrows(IllegalStateException.class,
                () -> borrowing.approve(approver.getEmail(), second.getId()));
    }

    @Test
    void createWithInvalidDatesRejected() {
        assertThrows(IllegalArgumentException.class, () -> borrowing.createRequest(
                employee.getEmail(), asset.getId(), LocalDate.now().plusDays(5),
                LocalDate.now().plusDays(3), "تدريب", null));
        assertThrows(IllegalArgumentException.class, () -> borrowing.createRequest(
                employee.getEmail(), asset.getId(), LocalDate.now().minusDays(1),
                LocalDate.now().plusDays(3), "تدريب", null));
    }

    @Test
    void rejectRequiresReasonAndApproveOnlyPending() {
        BorrowingRequest request = pendingRequest();
        assertThrows(IllegalArgumentException.class,
                () -> borrowing.reject(approver.getEmail(), request.getId(), "  "));
        borrowing.reject(approver.getEmail(), request.getId(), "الأصل محجوز لنشاط آخر");
        assertEquals(BorrowingRequest.RequestStatus.REJECTED,
                borrowing.getRequest(request.getId()).getStatus());
        assertThrows(IllegalStateException.class,
                () -> borrowing.approve(approver.getEmail(), request.getId()));
    }

    @Test
    void cancelByOwnerAndApproverButNotStranger() {
        BorrowingRequest mine = pendingRequest();
        assertThrows(IllegalStateException.class,
                () -> borrowing.cancel(otherEmployee.getEmail(), mine.getId()));
        borrowing.cancel(employee.getEmail(), mine.getId());
        assertEquals(BorrowingRequest.RequestStatus.CANCELLED,
                borrowing.getRequest(mine.getId()).getStatus());

        BorrowingRequest approved = pendingRequest();
        borrowing.approve(approver.getEmail(), approved.getId());
        borrowing.cancel(approver.getEmail(), approved.getId());
        assertEquals(BorrowingRequest.RequestStatus.CANCELLED,
                borrowing.getRequest(approved.getId()).getStatus());
    }

    @Test
    void issueRequiresApprovedAndNoDoubleIssue() {
        BorrowingRequest request = pendingRequest();
        assertThrows(IllegalStateException.class,
                () -> borrowing.issue(storekeeper.getEmail(), request.getId(), "GOOD", null));
        borrowing.approve(approver.getEmail(), request.getId());
        borrowing.issue(storekeeper.getEmail(), request.getId(), "GOOD", null);
        assertThrows(IllegalStateException.class,
                () -> borrowing.issue(storekeeper.getEmail(), request.getId(), "GOOD", null));
    }

    @Test
    void returnDamagedSetsDamagedAndNeedsInspectionParksInMaintenance() {
        BorrowingRecord damaged = activeRecord();
        borrowing.returnAsset(storekeeper.getEmail(), damaged.getId(), "DAMAGED", "شاشة مكسورة");
        Asset afterDamage = assets.findById(asset.getId()).orElseThrow();
        assertEquals(Asset.AssetStatus.DAMAGED, afterDamage.getStatus());
        assertEquals(Asset.ConditionStatus.DAMAGED, afterDamage.getConditionStatus());

        BorrowingRecord second = null;
        asset.setStatus(Asset.AssetStatus.AVAILABLE);
        asset.setConditionStatus(Asset.ConditionStatus.GOOD);
        assets.save(asset);
        second = activeRecord();
        borrowing.returnAsset(storekeeper.getEmail(), second.getId(), "NEEDS_INSPECTION", null);
        assertEquals(Asset.AssetStatus.MAINTENANCE,
                assets.findById(asset.getId()).orElseThrow().getStatus());
    }

    @Test
    void returnOverdueRecordedInHistory() {
        BorrowingRecord record = activeRecord();
        record.setDueAt(LocalDateTime.now().minusDays(1));
        records.save(record);
        borrowing.returnAsset(storekeeper.getEmail(), record.getId(), "GOOD", null);
        assertTrue(history.historyForAsset(asset.getId()).stream()
                .filter(e -> e.getEventType().equals("BORROWING_RETURNED"))
                .anyMatch(e -> e.getDescription().contains("متأخر")));
    }

    @Test
    void extensionRules() {
        BorrowingRecord record = activeRecord();
        // موعد ليس بعد الحالي
        assertThrows(IllegalArgumentException.class, () -> borrowing.requestExtension(
                employee.getEmail(), record.getId(), LocalDate.now().plusDays(7), null));
        // غير المستعير لا يطلب
        assertThrows(IllegalStateException.class, () -> borrowing.requestExtension(
                otherEmployee.getEmail(), record.getId(), LocalDate.now().plusDays(14), null));
        // طلب معلّق واحد فقط
        borrowing.requestExtension(employee.getEmail(), record.getId(),
                LocalDate.now().plusDays(14), null);
        assertThrows(IllegalStateException.class, () -> borrowing.requestExtension(
                employee.getEmail(), record.getId(), LocalDate.now().plusDays(21), null));
        // الرفض يُبقي الموعد الحالي
        BorrowingExtension pending = borrowing.extensionsForRecord(record).get(0);
        borrowing.decideExtension(approver.getEmail(), pending.getId(), false, "لا تمديد");
        assertEquals(LocalDate.now().plusDays(7),
                records.findById(record.getId()).orElseThrow().getDueAt().toLocalDate());
        assertNotNull(borrowing.extensionsForRecord(record).get(0).getRejectionReason());
    }

    @Test
    void updateOnlyWhilePending() {
        BorrowingRequest request = pendingRequest();
        borrowing.updateRequest(employee.getEmail(), request.getId(),
                LocalDate.now(), LocalDate.now().plusDays(10), "تدريب موسع", null);
        assertEquals(LocalDate.now().plusDays(10),
                borrowing.getRequest(request.getId()).getDueDate());
        borrowing.approve(approver.getEmail(), request.getId());
        assertThrows(IllegalStateException.class, () -> borrowing.updateRequest(
                employee.getEmail(), request.getId(), LocalDate.now(),
                LocalDate.now().plusDays(12), "تدريب", null));
    }
}
