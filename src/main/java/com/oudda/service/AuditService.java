package com.oudda.service;

import com.oudda.model.ActivityLog;
import com.oudda.model.User;
import com.oudda.repository.ActivityLogRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * تسجيل العمليات الإدارية الحساسة في سجل التدقيق (§2.11، FR-025، UR-009/010):
 * إنشاء/تعديل/إسناد/إلغاء الأدوار والصلاحيات، وإدارة الحسابات، وإعادة تعيين
 * كلمات المرور. السجل إلحاقي بلا حذف (FR-182…193 — الدفعة 6 تعرضه).
 * كلمة المرور المؤقتة نفسها لا تُسجَّل أبداً — يُسجَّل الفعل فقط.
 */
@Service
public class AuditService {

    private final ActivityLogRepository logs;

    public AuditService(ActivityLogRepository logs) {
        this.logs = logs;
    }

    @Transactional
    public void log(User actor, String action, String entityType, Long entityId, String description) {
        log(actor, action, entityType, entityId, description, "SUCCESS");
    }

    @Transactional
    public void log(User actor, String action, String entityType, Long entityId,
                    String description, String result) {
        ActivityLog entry = new ActivityLog();
        entry.setUser(actor);
        entry.setAction(action);
        entry.setEntityType(entityType);
        entry.setEntityId(entityId);
        entry.setDescription(description);
        entry.setResult(result);
        logs.save(entry);
    }
}
