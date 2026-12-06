package com.oudda.service;

import com.oudda.model.Notification;
import com.oudda.model.User;
import com.oudda.repository.NotificationRepository;
import com.oudda.repository.RoleRepository;
import com.oudda.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * الإشعارات والتنبيهات — §3.15 (FR-169…FR-181)، الدفعة 5.
 *
 * <p>الأحداث السبعة في SRS: طلب استعارة جديد (للمعتمِدين)، نتيجة طلب
 * (لمقدّمه)، قرب موعد إرجاع، تأخر، بلاغ عطل (لمن يملك الإسناد)، إسناد
 * صيانة (للفني)، تحديث صيانة (لمُبلِّغها). القناة في الإصدار الأول
 * داخل التطبيق فقط (قرار مثبّت بأمر «كملي الكل»: البريد/SMS مؤجلان
 * بقرار §5.12 — DR-068 يجعل البريد قابلاً للتكامل عند الاعتماد فقط).
 *
 * <p>إدارة الأنواع (FR-181): كل نوع قابل للإيقاف عموماً من الإعدادات
 * (المفتاح {@code notification.<type>.enabled})، وكل مستخدم يستطيع
 * كتم نوع لنفسه (المفتاح {@code user.<id>.notify.<type>}) — فشل إرسال
 * إشعار لا يلغي العملية الصحيحة أبداً (FR-235): الإشعار هنا أفضل جهد
 * داخل المعاملة نفسها، وإن تعطّل نوعه يُتخطى صامتاً مع بقاء العملية.
 */
@Service
@Transactional
public class NotificationService {

    /** أنواع الإشعارات السبعة — مفاتيحها مستقرة في الإعدادات والاختبارات. */
    public static final List<String> TYPES = List.of(
            "BORROWING_NEW", "BORROWING_RESULT", "RETURN_SOON", "OVERDUE",
            "MAINTENANCE_REPORT", "MAINTENANCE_ASSIGNED", "MAINTENANCE_UPDATE");

    public static final Map<String, String> TYPE_LABELS = Map.of(
            "BORROWING_NEW", "طلب استعارة جديد",
            "BORROWING_RESULT", "نتيجة طلب استعارة",
            "RETURN_SOON", "قرب موعد إرجاع",
            "OVERDUE", "تأخر إرجاع",
            "MAINTENANCE_REPORT", "بلاغ عطل جديد",
            "MAINTENANCE_ASSIGNED", "إسناد صيانة",
            "MAINTENANCE_UPDATE", "تحديث صيانة");

    private final NotificationRepository notifications;
    private final UserRepository users;
    private final RoleRepository roles;
    private final SettingsService settings;

    public NotificationService(NotificationRepository notifications,
                               UserRepository users,
                               RoleRepository roles,
                               SettingsService settings) {
        this.notifications = notifications;
        this.users = users;
        this.roles = roles;
        this.settings = settings;
    }

    /** هل النوع مفعّل عموماً؟ (FR-181 — إدارة الأنواع). */
    public boolean typeEnabled(String type) {
        return settings.getBoolean("notification." + type + ".enabled", true);
    }

    /** هل المستخدم كتم هذا النوع لنفسه؟ */
    public boolean userMuted(User user, String type) {
        return !settings.getBoolean("user." + user.getId() + ".notify." + type, true);
    }

    /** إنشاء إشعار واحد لمستخدم — يُتخطى إن كان النوع موقوفاً أو مكتوماً. */
    public Notification notify(User user, String type, String title, String message,
                               String relatedType, Long relatedId) {
        if (user == null || !TYPES.contains(type) || !typeEnabled(type) || userMuted(user, type)) {
            return null;
        }
        Notification notification = new Notification();
        notification.setUser(user);
        notification.setType(type);
        notification.setTitle(title);
        notification.setMessage(message);
        notification.setRelatedType(relatedType);
        notification.setRelatedId(relatedId);
        return notifications.save(notification);
    }

    /** إشعار لكل حاملي صلاحية معينة (المعتمِدون، من يملك الإسناد…). */
    public void notifyPermissionHolders(String permission, String type, String title,
                                        String message, String relatedType, Long relatedId) {
        for (User user : users.findAll()) {
            if (user.hasPermission(permission)) {
                notify(user, type, title, message, relatedType, relatedId);
            }
        }
    }

    /** إشعار لكل أعضاء دور مسمى. */
    public void notifyRole(String roleName, String type, String title, String message,
                           String relatedType, Long relatedId) {
        roles.findByName(roleName).ifPresent(role ->
                users.findByRolesContaining(role).forEach(user ->
                        notify(user, type, title, message, relatedType, relatedId)));
    }

    @Transactional(readOnly = true)
    public List<Notification> listFor(User user) {
        return notifications.findByUserOrderByCreatedAtDesc(user);
    }

    @Transactional(readOnly = true)
    public long unreadCount(User user) {
        return notifications.countByUserAndReadAtIsNull(user);
    }

    /** تعليم إشعار كمقروء (FR-176) — لصاحبه فقط. */
    public Notification markRead(User actor, Long notificationId) {
        Notification notification = notifications.findById(notificationId)
                .orElseThrow(() -> new IllegalArgumentException("الإشعار غير موجود"));
        if (!notification.getUser().getId().equals(actor.getId())) {
            throw new IllegalArgumentException("لا يمكنك تعليم إشعار غيرك كمقروء");
        }
        if (notification.getReadAt() == null) {
            notification.setReadAt(LocalDateTime.now());
            notification = notifications.save(notification);
        }
        return notification;
    }

    /** تعليم كل إشعارات المستخدم كمقروءة. */
    public int markAllRead(User actor) {
        int count = 0;
        for (Notification notification : notifications.findByUserOrderByCreatedAtDesc(actor)) {
            if (notification.getReadAt() == null) {
                notification.setReadAt(LocalDateTime.now());
                notifications.save(notification);
                count++;
            }
        }
        return count;
    }

    /** كتم/تفعيل نوع إشعار لمستخدم نفسه (FR-181 — إعدادات إشعارات المستخدم). */
    public void setUserPreference(User user, String type, boolean enabled) {
        if (!TYPES.contains(type)) {
            throw new IllegalArgumentException("نوع إشعار غير معروف: " + type);
        }
        settings.set("user." + user.getId() + ".notify." + type, String.valueOf(enabled),
                "تفضيل إشعار للمستخدم " + user.getEmail() + " — " + type);
    }

    /** تفعيل/إيقاف نوع إشعار عموماً (FR-181 — إدارة الأنواع، للمدير). */
    public void setTypeEnabled(String type, boolean enabled) {
        if (!TYPES.contains(type)) {
            throw new IllegalArgumentException("نوع إشعار غير معروف: " + type);
        }
        settings.set("notification." + type + ".enabled", String.valueOf(enabled),
                "تفعيل نوع الإشعار " + TYPE_LABELS.get(type));
    }
}
