package com.oudda.service;

import com.oudda.model.Asset;
import com.oudda.model.AssetHistory;
import com.oudda.model.User;
import com.oudda.repository.AssetHistoryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * سجل دورة حياة الأصل — DR-011 (§3.14، FR-155…168).
 * سجل إلحاقي: كل حدث تشغيلي مهم (استعارة/إرجاع/تمديد/فحص/صيانة)
 * يُسجَّل هنا مع منفذه ووقته ومرجع العملية — بلا حذف إطلاقاً
 * (حذف السجلات التاريخية ممنوع على الجميع، §2.5). يُستدعى من خدمات
 * الدفعة 2 (الإعارة والصيانة والفحص) لا من المتحكمات مباشرةً، حتى
 * لا يفوت أي حدث يمر عبر الخدمة. سجل التدقيق (AuditService) يسجَّل
 * بالتوازي: التاريخ يوثّق حياة الأصل، والتدقيق يوثّق فعل المستخدم.
 */
@Service
@Transactional
public class HistoryService {

    private final AssetHistoryRepository history;

    public HistoryService(AssetHistoryRepository history) {
        this.history = history;
    }

    public AssetHistory record(Asset asset, User actor, String eventType, String description,
                               String oldValues, String newValues,
                               String referenceType, Long referenceId) {
        AssetHistory event = new AssetHistory();
        event.setAsset(asset);
        event.setUser(actor);
        event.setEventType(eventType);
        event.setDescription(description);
        event.setOldValues(oldValues);
        event.setNewValues(newValues);
        event.setReferenceType(referenceType);
        event.setReferenceId(referenceId);
        event.setEventAt(LocalDateTime.now());
        return history.save(event);
    }

    public AssetHistory record(Asset asset, User actor, String eventType, String description,
                               String referenceType, Long referenceId) {
        return record(asset, actor, eventType, description, null, null, referenceType, referenceId);
    }

    @Transactional(readOnly = true)
    public List<AssetHistory> historyForAsset(Long assetId) {
        List<AssetHistory> events = history.findByAssetIdOrderByEventAtDesc(assetId);
        events.forEach(e -> {
            if (e.getUser() != null) {
                e.getUser().getName();
            }
        });
        return events;
    }
}
