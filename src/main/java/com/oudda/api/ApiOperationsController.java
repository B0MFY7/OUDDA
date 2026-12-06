package com.oudda.api;

import com.oudda.model.BorrowingRecord;
import com.oudda.model.BorrowingRequest;
import com.oudda.model.MaintenanceRequest;
import com.oudda.model.Notification;
import com.oudda.model.User;
import com.oudda.repository.UserRepository;
import com.oudda.service.BorrowingService;
import com.oudda.service.MaintenanceService;
import com.oudda.service.NotificationService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * API الاستعارة والصيانة والإشعارات — DR-077…DR-083 (الدفعة 7).
 * نفس قواعد العمل ونفس الصلاحيات في خدمات الويب — لا منطق مكرر:
 * كل عملية تمر عبر BorrowingService/MaintenanceService/NotificationService.
 */
@RestController
@RequestMapping("/api/v1")
public class ApiOperationsController {

    public record BorrowingCreateRequest(Long assetId, String startDate, String dueDate,
                                         String purpose, String notes) {
    }

    public record BorrowingRequestDto(Long id, String assetTag, String assetName,
                                      String requester, String status, String startDate,
                                      String dueDate, String purpose) {
    }

    public record MaintenanceCreateRequest(Long assetId, String title, String description,
                                           String issueType, String priority) {
    }

    public record MaintenanceDto(Long id, String assetTag, String title, String status,
                                 String priority, String reportedBy, String assignedTo) {
    }

    public record NotificationDto(Long id, String title, String message, String type,
                                  boolean read, String createdAt) {
    }

    private final BorrowingService borrowing;
    private final MaintenanceService maintenance;
    private final NotificationService notifications;
    private final UserRepository users;

    public ApiOperationsController(BorrowingService borrowing, MaintenanceService maintenance,
                                   NotificationService notifications, UserRepository users) {
        this.borrowing = borrowing;
        this.maintenance = maintenance;
        this.notifications = notifications;
        this.users = users;
    }

    private User actor(Principal principal) {
        return users.findByEmail(principal.getName())
                .orElseThrow(() -> new IllegalArgumentException("المستخدم غير موجود"));
    }

    static BorrowingRequestDto toDto(BorrowingRequest request) {
        return new BorrowingRequestDto(request.getId(),
                request.getAsset() == null ? null : request.getAsset().getAssetTag(),
                request.getAsset() == null ? null : request.getAsset().getName(),
                request.getRequester() == null ? null : request.getRequester().getName(),
                request.getStatus().name(),
                request.getStartDate() == null ? null : request.getStartDate().toString(),
                request.getDueDate() == null ? null : request.getDueDate().toString(),
                request.getPurpose());
    }

    static MaintenanceDto toDto(MaintenanceRequest request) {
        return new MaintenanceDto(request.getId(),
                request.getAsset() == null ? null : request.getAsset().getAssetTag(),
                request.getTitle(), request.getStatus().name(),
                request.getPriority() == null ? null : request.getPriority().name(),
                request.getReportedBy() == null ? null : request.getReportedBy().getName(),
                request.getAssignedTo() == null ? null : request.getAssignedTo().getName());
    }

    // ---------- الاستعارة ----------

    @GetMapping("/borrowings")
    @PreAuthorize("hasAuthority('BORROWING_VIEW')")
    public Map<String, Object> listBorrowings(@RequestParam(required = false) String status,
                                              Principal principal) {
        User user = actor(principal);
        BorrowingRequest.RequestStatus filter = null;
        if (status != null && !status.isBlank()) {
            filter = BorrowingRequest.RequestStatus.valueOf(status.toUpperCase());
        }
        List<BorrowingRequestDto> data = borrowing.listRequests(user, filter).stream()
                .map(ApiOperationsController::toDto).toList();
        return Map.of("data", data, "total", data.size());
    }

    @GetMapping("/borrowings/{id}")
    @PreAuthorize("hasAuthority('BORROWING_VIEW')")
    public BorrowingRequestDto getBorrowing(@PathVariable Long id, Principal principal) {
        User user = actor(principal);
        BorrowingRequest request = borrowing.getRequest(id);
        borrowing.requireCanViewRequest(user, request);
        return toDto(request);
    }

    @PostMapping("/borrowings")
    @PreAuthorize("hasAuthority('BORROWING_CREATE')")
    public ResponseEntity<BorrowingRequestDto> createBorrowing(
            @RequestBody BorrowingCreateRequest body, Principal principal) {
        if (body.assetId() == null || body.purpose() == null || body.purpose().isBlank()
                || body.startDate() == null || body.dueDate() == null) {
            throw new IllegalArgumentException("الأصل والغرض وتاريخا الاستلام والإرجاع إلزامية");
        }
        BorrowingRequest request = borrowing.createRequest(principal.getName(), body.assetId(),
                LocalDate.parse(body.startDate()), LocalDate.parse(body.dueDate()),
                body.purpose(), body.notes());
        return ResponseEntity.status(HttpStatus.CREATED).body(toDto(request));
    }

    @PostMapping("/borrowings/{id}/approve")
    @PreAuthorize("hasAuthority('BORROWING_APPROVE')")
    public BorrowingRequestDto approveBorrowing(@PathVariable Long id, Principal principal) {
        return toDto(borrowing.approve(principal.getName(), id));
    }

    @PostMapping("/borrowings/{id}/reject")
    @PreAuthorize("hasAuthority('BORROWING_REJECT')")
    public BorrowingRequestDto rejectBorrowing(@PathVariable Long id,
                                               @RequestBody Map<String, String> body,
                                               Principal principal) {
        return toDto(borrowing.reject(principal.getName(), id, body.get("reason")));
    }

    @PostMapping("/borrowings/{id}/cancel")
    @PreAuthorize("hasAuthority('BORROWING_CANCEL')")
    public BorrowingRequestDto cancelBorrowing(@PathVariable Long id, Principal principal) {
        return toDto(borrowing.cancel(principal.getName(), id));
    }

    @PostMapping("/borrowings/records/{id}/return")
    @PreAuthorize("hasAuthority('BORROWING_RETURN')")
    public Map<String, Object> returnBorrowing(@PathVariable Long id,
                                               @RequestBody Map<String, String> body,
                                               Principal principal) {
        BorrowingRecord record = borrowing.returnAsset(principal.getName(), id,
                body.get("returnCondition"), body.get("notes"));
        return Map.of("id", record.getId(), "status", record.getStatus().name(),
                "assetTag", record.getAsset() == null ? null : record.getAsset().getAssetTag());
    }

    // ---------- الصيانة ----------

    @GetMapping("/maintenance")
    @PreAuthorize("hasAuthority('MAINTENANCE_VIEW')")
    public Map<String, Object> listMaintenance(@RequestParam(required = false) String status,
                                               Principal principal) {
        User user = actor(principal);
        MaintenanceRequest.MaintenanceStatus filter = null;
        if (status != null && !status.isBlank()) {
            filter = MaintenanceRequest.MaintenanceStatus.valueOf(status.toUpperCase());
        }
        List<MaintenanceDto> data = maintenance.listRequests(user, filter).stream()
                .map(ApiOperationsController::toDto).toList();
        return Map.of("data", data, "total", data.size());
    }

    @GetMapping("/maintenance/{id}")
    @PreAuthorize("hasAuthority('MAINTENANCE_VIEW')")
    public MaintenanceDto getMaintenance(@PathVariable Long id, Principal principal) {
        User user = actor(principal);
        MaintenanceRequest request = maintenance.getRequest(id);
        maintenance.requireCanViewRequest(user, request);
        return toDto(request);
    }

    @PostMapping("/maintenance")
    @PreAuthorize("hasAuthority('MAINTENANCE_CREATE')")
    public ResponseEntity<MaintenanceDto> createMaintenance(
            @RequestBody MaintenanceCreateRequest body, Principal principal) {
        if (body.assetId() == null || body.title() == null || body.title().isBlank()
                || body.description() == null || body.description().isBlank()) {
            throw new IllegalArgumentException("الأصل وعنوان البلاغ ووصفه إلزامية");
        }
        MaintenanceRequest.Priority priority = body.priority() == null ? null
                : MaintenanceRequest.Priority.valueOf(body.priority().toUpperCase());
        MaintenanceRequest request = maintenance.createReport(principal.getName(), body.assetId(),
                body.title(), body.description(), body.issueType(), priority);
        return ResponseEntity.status(HttpStatus.CREATED).body(toDto(request));
    }

    @PostMapping("/maintenance/{id}/assign")
    @PreAuthorize("hasAuthority('MAINTENANCE_ASSIGN')")
    public MaintenanceDto assignMaintenance(@PathVariable Long id,
                                            @RequestBody Map<String, Long> body,
                                            Principal principal) {
        Long technicianId = body.get("technicianId");
        if (technicianId == null) {
            throw new IllegalArgumentException("معرف الفني (technicianId) إلزامي");
        }
        return toDto(maintenance.assign(principal.getName(), id, technicianId));
    }

    // ---------- الإشعارات ----------

    @GetMapping("/notifications")
    @PreAuthorize("hasAuthority('NOTIFICATION_VIEW')")
    public Map<String, Object> listNotifications(Principal principal) {
        User user = actor(principal);
        List<NotificationDto> data = notifications.listFor(user).stream()
                .map(n -> new NotificationDto(n.getId(), n.getTitle(), n.getMessage(),
                        n.getType(), n.isRead(),
                        n.getCreatedAt() == null ? null : n.getCreatedAt().toString()))
                .toList();
        return Map.of("data", data, "unread", notifications.unreadCount(user));
    }

    @PostMapping("/notifications/{id}/read")
    @PreAuthorize("hasAuthority('NOTIFICATIONMARKREAD')")
    public Map<String, Object> readNotification(@PathVariable Long id, Principal principal) {
        Notification notification = notifications.markRead(actor(principal), id);
        return Map.of("id", notification.getId(), "read", true);
    }
}
