package com.oudda.repository;

import com.oudda.model.ActivityLog;
import com.oudda.model.AuditNote;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AuditNoteRepository extends JpaRepository<AuditNote, Long> {

    List<AuditNote> findByActivityLogOrderByCreatedAtDesc(ActivityLog activityLog);

    List<AuditNote> findByEntityTypeAndEntityIdOrderByCreatedAtDesc(String entityType, Long entityId);
}
