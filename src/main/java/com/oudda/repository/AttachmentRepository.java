package com.oudda.repository;

import com.oudda.model.Attachment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

/**
 * مستودع المرفقات (§3.20 — FR-222…228، الدفعة 3).
 * الحذف المنطقي مفروض من الكيان (@SQLDelete/@SQLRestriction) فلا
 * تظهر المرفقات المحذوفة في أي استعلام هنا.
 */
public interface AttachmentRepository extends JpaRepository<Attachment, Long> {

    /** مرفقات سجل واحد (أصل/طلب/فحص/صيانة) — الأحدث أولاً. */
    List<Attachment> findByAttachableTypeAndAttachableIdOrderByCreatedAtDesc(
            String attachableType, Long attachableId);
}
