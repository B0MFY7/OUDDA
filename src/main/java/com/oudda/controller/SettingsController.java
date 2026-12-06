package com.oudda.controller;

import com.oudda.model.User;
import com.oudda.repository.ActivityLogRepository;
import com.oudda.repository.UserRepository;
import com.oudda.service.AuditService;
import com.oudda.service.BackupService;
import com.oudda.service.SettingsService;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.Principal;
import java.util.Map;

/**
 * وحدة الإعدادات — §3.18 (FR-208…FR-215) + النسخ الاحتياطي (NFR-026…029)
 * + سجلات النظام (SYSTEMLOGVIEW)، الدفعة 5.
 * كل تغيير إعداد يُسجَّل في سجل التدقيق (FR-215)؛ والاستعادة تتطلب
 * تأكيداً صريحاً لأنها تستبدل البيانات — ولا تُنفَّذ صامتةً أبداً.
 */
@Controller
@RequestMapping("/admin")
public class SettingsController {

    private final SettingsService settings;
    private final BackupService backups;
    private final ActivityLogRepository logs;
    private final AuditService audit;
    private final UserRepository users;

    public SettingsController(SettingsService settings, BackupService backups,
                              ActivityLogRepository logs, AuditService audit,
                              UserRepository users) {
        this.settings = settings;
        this.backups = backups;
        this.logs = logs;
        this.audit = audit;
        this.users = users;
    }

    private User actor(Principal principal) {
        return users.findByEmail(principal.getName())
                .orElseThrow(() -> new IllegalArgumentException("المستخدم غير موجود"));
    }

    @GetMapping("/settings")
    @PreAuthorize("hasAuthority('SYSTEMSETTINGSVIEW')")
    public String showSettings(Model model) {
        model.addAttribute("sections", SettingsService.SECTIONS);
        model.addAttribute("labels", SettingsService.LABELS);
        model.addAttribute("values", settings.allKnown());
        return "admin/settings";
    }

    @PostMapping("/settings")
    @PreAuthorize("hasAuthority('SYSTEMSETTINGSUPDATE')")
    public String updateSettings(@RequestParam Map<String, String> params,
                                 Principal principal, Model model) {
        User user = actor(principal);
        int changed = 0;
        for (String key : SettingsService.DEFAULTS.keySet()) {
            String raw = params.get(key);
            if (raw == null) {
                continue;
            }
            String value = raw.trim();
            if (key.endsWith("MaxDays") || key.endsWith("DaysBefore") || key.endsWith("maxSizeMb")
                    || key.endsWith("MinLength") || key.endsWith("maxLoginAttempts")
                    || key.endsWith("retentionDays")) {
                try {
                    int number = Integer.parseInt(value);
                    if (number < 0) {
                        throw new NumberFormatException();
                    }
                    value = String.valueOf(number);
                } catch (NumberFormatException e) {
                    model.addAttribute("error", "قيمة غير صحيحة للإعداد: " + SettingsService.LABELS.get(key));
                    return showSettings(model);
                }
            }
            String oldValue = settings.get(key);
            if (!value.equals(oldValue)) {
                settings.set(key, value, SettingsService.LABELS.get(key));
                audit.log(user, "SYSTEM_SETTINGS_UPDATE", "SystemSetting", null,
                        "تغيير الإعداد " + key + " من «" + oldValue + "» إلى «" + value + "»");
                changed++;
            }
        }
        model.addAttribute("notice", changed == 0
                ? "لا تغييرات — القيم كما هي" : "حُفظت " + changed + " إعدادات");
        return showSettings(model);
    }

    @GetMapping("/backup")
    @PreAuthorize("hasAuthority('SYSTEMBACKUPMANAGE')")
    public String showBackup(Model model) throws java.io.IOException {
        model.addAttribute("backups", backups.listBackups());
        model.addAttribute("retentionDays", settings.getInt("backup.retentionDays", 30));
        return "admin/backup";
    }

    @PostMapping("/backup")
    @PreAuthorize("hasAuthority('SYSTEMBACKUPMANAGE')")
    public String createBackup(Principal principal, Model model) throws java.io.IOException {
        BackupService.BackupInfo info = backups.createBackup();
        audit.log(actor(principal), "SYSTEM_BACKUP_CREATE", "SystemSetting", null,
                "أُنشئت نسخة احتياطية: " + info.fileName());
        model.addAttribute("notice", "أُنشئت النسخة الاحتياطية: " + info.fileName());
        return showBackup(model);
    }

    @GetMapping("/backup/download")
    @PreAuthorize("hasAuthority('SYSTEMBACKUPMANAGE')")
    public ResponseEntity<byte[]> downloadBackup(@RequestParam String file) throws java.io.IOException {
        Path path = backups.backupDir().resolve(file).normalize();
        if (!path.startsWith(backups.backupDir()) || !Files.isRegularFile(path)
                || !file.startsWith("oudda-backup-")) {
            throw new IllegalArgumentException("ملف النسخة الاحتياطية غير موجود");
        }
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file + "\"")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Files.readAllBytes(path));
    }

    @PostMapping("/backup/restore")
    @PreAuthorize("hasAuthority('SYSTEMBACKUPMANAGE')")
    public String restoreBackup(@RequestParam String file,
                                @RequestParam(defaultValue = "") String confirm,
                                Principal principal, Model model) throws java.io.IOException {
        if (!"استعادة".equals(confirm.trim())) {
            model.addAttribute("error", "الاستعادة تستبدل البيانات الحالية — اكتب كلمة «استعادة» للتأكيد");
            return showBackup(model);
        }
        Path path = backups.backupDir().resolve(file).normalize();
        if (!path.startsWith(backups.backupDir()) || !Files.isRegularFile(path)) {
            model.addAttribute("error", "ملف النسخة الاحتياطية غير موجود");
            return showBackup(model);
        }
        Map<String, Integer> counts = backups.restoreBackup(path);
        audit.log(actor(principal), "SYSTEM_BACKUP_RESTORE", "SystemSetting", null,
                "استُعيدت نسخة احتياطية: " + file + " — " + counts);
        model.addAttribute("notice", "استُعيدت النسخة الاحتياطية بنجاح: " + file);
        return showBackup(model);
    }

    /** سجلات النظام — الأحداث الأمنية والتشغيلية (SYSTEMLOGVIEW، NFR-063…067). */
    @GetMapping("/system-logs")
    @PreAuthorize("hasAuthority('SYSTEMLOGVIEW')")
    public String systemLogs(@RequestParam(defaultValue = "0") int page,
                             @RequestParam(defaultValue = "all") String filter,
                             Model model) {
        if ("security".equals(filter)) {
            model.addAttribute("logs", logs.findByActionStartingWithOrderByCreatedAtDesc(
                    "LOGIN", PageRequest.of(page, 50)));
        } else {
            model.addAttribute("logs", logs.findAllByOrderByCreatedAtDesc(PageRequest.of(page, 50)));
        }
        model.addAttribute("filter", filter);
        return "admin/system-logs";
    }
}
