package com.oudda.repository;

import com.oudda.model.Notification;
import com.oudda.model.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    List<Notification> findByUserOrderByCreatedAtDesc(User user);
    long countByUserAndReadAtIsNull(User user);
}
