package com.oudda.config;

import com.oudda.model.ActivityLog;
import com.oudda.repository.ActivityLogRepository;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.event.AuthenticationFailureBadCredentialsEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.stereotype.Component;

/**
 * مستمع أحداث الأمان — NFR-019 (تسجيل الأحداث الأمنية)، الدفعة 5:
 * كل محاولة دخول فاشلة تُسجَّل في سجل التدقيق (بلا كلمة مرور ولا أي
 * بيانات حساسة — الاسم/البريد فقط)، وكل دخول ناجح يُسجَّل كذلك.
 * القفل بعد حد المحاولات (NFR-018) مؤجل حتى اعتماد سياسة كلمات المرور
 * والجلسات (§4.16 — القيمة غير معتمدة)؛ العدّ والتسجيل هنا هما الأساس
 * الذي يُبنى عليه القفل لاحقاً بلا تغيير في هذا المستمع.
 */
@Component
public class SecurityEventListener {

    private final ActivityLogRepository logs;

    public SecurityEventListener(ActivityLogRepository logs) {
        this.logs = logs;
    }

    @EventListener
    public void onAuthenticationFailure(AuthenticationFailureBadCredentialsEvent event) {
        ActivityLog entry = new ActivityLog();
        entry.setAction("LOGIN_FAILED");
        entry.setEntityType("User");
        entry.setDescription("محاولة دخول فاشلة للحساب: " + event.getAuthentication().getName());
        entry.setResult("FAILURE");
        logs.save(entry);
    }

    @EventListener
    public void onAuthenticationSuccess(AuthenticationSuccessEvent event) {
        ActivityLog entry = new ActivityLog();
        entry.setAction("LOGIN_SUCCESS");
        entry.setEntityType("User");
        entry.setDescription("دخول ناجح للحساب: " + event.getAuthentication().getName());
        entry.setResult("SUCCESS");
        logs.save(entry);
    }
}
