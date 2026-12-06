package com.oudda.service;

import com.oudda.model.ActivityLog;
import com.oudda.model.AuditNote;
import com.oudda.model.User;
import com.oudda.repository.ActivityLogRepository;
import com.oudda.repository.AuditNoteRepository;
import com.oudda.repository.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * التدقيق — §3.16 (FR-182…FR-193)، الدفعة 6: عرض سجل الأنشطة
 * والتدقيق للمخولين حسب النطاق (FR-185)، بحث (مستخدم/نوع/فترة/عنصر —
 * FR-186)، عرض تفاصيل التغيير (سابق/جديد — FR-187)، ملاحظات تدقيق
 * إلحاقية (AUDITNOTECREATE)، وتقرير تدقيق (AUDITREPORTVIEW/EXPORT).
 * السجل نفسه إلحاقي بلا تعديل ولا حذف إطلاقاً (FR-190/§2.5) — لا
 * توجد أي عملية حذف أو تعديل هنا عمداً.
 */
@Service
@Transactional
public class AuditQueryService {

    private final ActivityLogRepository logs;
    private final AuditNoteRepository notes;
    private final UserRepository users;

    public AuditQueryService(ActivityLogRepository logs, AuditNoteRepository notes,
                             UserRepository users) {
        this.logs = logs;
        this.notes = notes;
        this.users = users;
    }

    public User loadUser(String email) {
        return users.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("المستخدم غير موجود"));
    }

    /** قائمة التدقيق ببحث نصي (FR-186) — فارغ يعيد الكل. */
    @Transactional(readOnly = true)
    public Page<ActivityLog> search(String query, int page) {
        Pageable pageable = PageRequest.of(page, 50);
        if (query == null || query.isBlank()) {
            return logs.findAllByOrderByCreatedAtDesc(pageable);
        }
        String term = query.trim();
        return logs.findByActionContainingIgnoreCaseOrDescriptionContainingIgnoreCaseOrEntityTypeContainingIgnoreCase(
                term, term, term, pageable);
    }

    @Transactional(readOnly = true)
    public ActivityLog getLog(Long id) {
        return logs.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("سجل التدقيق غير موجود"));
    }

    @Transactional(readOnly = true)
    public List<AuditNote> notesForLog(ActivityLog log) {
        return notes.findByActivityLogOrderByCreatedAtDesc(log);
    }

    @Transactional(readOnly = true)
    public List<AuditNote> notesForEntity(String entityType, Long entityId) {
        return notes.findByEntityTypeAndEntityIdOrderByCreatedAtDesc(entityType, entityId);
    }

    /** إضافة ملاحظة تدقيق (AUDITNOTECREATE) — إلحاقية فقط، بلا تعديل للسجل. */
    public AuditNote addNote(User author, Long activityLogId, String entityType,
                             Long entityId, String noteText) {
        if (noteText == null || noteText.isBlank()) {
            throw new IllegalArgumentException("نص الملاحظة إلزامي");
        }
        AuditNote note = new AuditNote();
        if (activityLogId != null) {
            note.setActivityLog(getLog(activityLogId));
        }
        note.setEntityType(entityType);
        note.setEntityId(entityId);
        note.setAuthor(author);
        note.setNote(noteText.trim());
        return notes.save(note);
    }

    /** تقرير التدقيق: عدد العمليات لكل إجراء (AUDITREPORTVIEW). */
    @Transactional(readOnly = true)
    public Map<String, Long> actionCounts() {
        Map<String, Long> counts = new LinkedHashMap<>();
        for (ActivityLog log : logs.findAll()) {
            counts.merge(log.getAction(), 1L, Long::sum);
        }
        return counts;
    }

    /** جدول تقرير التدقيق للتصدير (AUDITREPORTEXPORT) — أحدث 500 سجل. */
    @Transactional(readOnly = true)
    public ExportService.ReportTable auditReportTable() {
        List<ActivityLog> recent = logs.findAllByOrderByCreatedAtDesc(PageRequest.of(0, 500)).getContent();
        List<List<String>> rows = new java.util.ArrayList<>();
        for (ActivityLog log : recent) {
            rows.add(List.of(
                    String.valueOf(log.getId()),
                    log.getCreatedAt() == null ? "—" : log.getCreatedAt().toString(),
                    log.getUser() == null ? "—" : log.getUser().getName(),
                    log.getAction(),
                    log.getEntityType() == null ? "—" : log.getEntityType(),
                    log.getEntityId() == null ? "—" : String.valueOf(log.getEntityId()),
                    log.getDescription() == null ? "" : log.getDescription(),
                    log.getResult() == null ? "—" : log.getResult()));
        }
        return new ExportService.ReportTable("تقرير التدقيق",
                List.of("رقم السجل", "التاريخ", "المنفذ", "الإجراء", "نوع الكيان",
                        "معرف الكيان", "الوصف", "النتيجة"), rows);
    }
}
