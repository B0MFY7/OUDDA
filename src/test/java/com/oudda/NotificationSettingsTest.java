package com.oudda;

import com.oudda.model.Asset;
import com.oudda.model.AssetCategory;
import com.oudda.model.Notification;
import com.oudda.model.User;
import com.oudda.repository.AssetCategoryRepository;
import com.oudda.repository.AssetRepository;
import com.oudda.repository.RoleRepository;
import com.oudda.service.AdminService;
import com.oudda.service.BorrowingService;
import com.oudda.service.NotificationService;
import com.oudda.service.SettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * الدفعة 5 — الإشعارات (FR-169…FR-181) والإعدادات (FR-208…FR-215):
 * إشعار عند الأحداث السبعة، كتم المستخدم، إيقاف النوع عموماً،
 * تعليم كمقروء، وقيم المرفقات من الإعدادات (FR-213).
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class NotificationSettingsTest {

    @Autowired
    private NotificationService notifications;

    @Autowired
    private SettingsService settings;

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

    private User employee;
    private User approver;
    private Asset asset;

    @BeforeEach
    void setUp() {
        User bootstrap = admin.loadUserByEmail("admin@oudda.local");
        employee = makeUser(bootstrap, "موظف إشعار", "not-emp@oudda.local", "الموظف / المستعير");
        approver = makeUser(bootstrap, "معتمد إشعار", "not-appr@oudda.local", "مسؤول الاعتماد");
        AssetCategory category = new AssetCategory();
        category.setName("إشعارات");
        categories.save(category);
        asset = new Asset();
        asset.setAssetTag("OUD-NOT-001");
        asset.setName("حاسوب الإشعارات");
        asset.setCategory(category);
        assets.save(asset);
    }

    private User makeUser(User actor, String name, String email, String roleName) {
        User user = admin.createUser(name, email, null, "Password123",
                User.AccountStatus.ACTIVE, actor);
        admin.assignRole(user.getId(), roles.findByName(roleName).orElseThrow().getId(), actor);
        return user;
    }

    @Test
    void newBorrowingRequestNotifiesApprovers() {
        borrowing.createRequest(employee.getEmail(), asset.getId(),
                LocalDate.now(), LocalDate.now().plusDays(3), "تدريب", null);
        List<Notification> approverNotes = notifications.listFor(approver);
        assertEquals(1, approverNotes.size());
        assertEquals("BORROWING_NEW", approverNotes.get(0).getType());
        assertEquals(1, notifications.unreadCount(approver));
        // مقدّم الطلب نفسه لا يصله إشعار طلبه.
        assertEquals(0, notifications.listFor(employee).size());
    }

    @Test
    void approveNotifiesRequester() {
        var request = borrowing.createRequest(employee.getEmail(), asset.getId(),
                LocalDate.now(), LocalDate.now().plusDays(3), "تدريب", null);
        borrowing.approve(approver.getEmail(), request.getId());
        List<Notification> notes = notifications.listFor(employee);
        assertEquals(1, notes.size());
        assertEquals("BORROWING_RESULT", notes.get(0).getType());
        assertTrue(notes.get(0).getTitle().contains("اعتُمد"));
    }

    @Test
    void userMuteSuppressesNotification() {
        notifications.setUserPreference(approver, "BORROWING_NEW", false);
        borrowing.createRequest(employee.getEmail(), asset.getId(),
                LocalDate.now(), LocalDate.now().plusDays(3), "تدريب", null);
        assertEquals(0, notifications.listFor(approver).size());
    }

    @Test
    void typeDisabledGloballySuppressesNotification() {
        notifications.setTypeEnabled("BORROWING_NEW", false);
        borrowing.createRequest(employee.getEmail(), asset.getId(),
                LocalDate.now(), LocalDate.now().plusDays(3), "تدريب", null);
        assertEquals(0, notifications.listFor(approver).size());
        notifications.setTypeEnabled("BORROWING_NEW", true);
    }

    @Test
    void markReadAndMarkAllRead() {
        Notification note = notifications.notify(employee, "OVERDUE", "متأخر",
                "أصل متأخر", "ASSET", asset.getId());
        assertNotNull(note);
        assertEquals(1, notifications.unreadCount(employee));
        notifications.markRead(employee, note.getId());
        assertEquals(0, notifications.unreadCount(employee));
        notifications.notify(employee, "OVERDUE", "متأخر 2", "أصل متأخر", "ASSET", asset.getId());
        notifications.notify(employee, "RETURN_SOON", "قريب", "موعد قريب", "ASSET", asset.getId());
        assertEquals(2, notifications.markAllRead(employee));
        assertEquals(0, notifications.unreadCount(employee));
    }

    @Test
    void unknownNotificationTypeRejected() {
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> notifications.setUserPreference(employee, "NOPE", false));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> notifications.setTypeEnabled("NOPE", false));
    }

    @Test
    void notificationForOtherUserCannotBeMarkedRead() {
        Notification note = notifications.notify(employee, "OVERDUE", "متأخر",
                "أصل متأخر", "ASSET", asset.getId());
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> notifications.markRead(approver, note.getId()));
    }

    @Test
    void settingsDefaultsSeededAndAttachmentValuesFromSettings() {
        assertEquals("عُدّة (OUDDA)", settings.get("system.name"));
        assertEquals(10, settings.getInt("attachment.maxSizeMb", 0));
        assertTrue(settings.attachmentAllowedExtensions().contains("pdf"));
        assertEquals(10L * 1024 * 1024, settings.attachmentMaxSizeBytes());
        settings.set("attachment.maxSizeMb", "5", "اختبار");
        assertEquals(5L * 1024 * 1024, settings.attachmentMaxSizeBytes());
        settings.set("attachment.allowedExtensions", "png,pdf", "اختبار");
        assertEquals(List.of("png", "pdf"), settings.attachmentAllowedExtensions());
    }

    @Test
    void settingsBooleanParsing() {
        assertTrue(settings.getBoolean("notification.BORROWING_NEW.enabled", false));
        settings.set("notification.BORROWING_NEW.enabled", "false", "اختبار");
        assertTrue(!settings.getBoolean("notification.BORROWING_NEW.enabled", true));
    }
}
