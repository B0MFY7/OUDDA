package com.oudda.controller;

import com.oudda.model.Asset;
import com.oudda.model.User;
import com.oudda.repository.AssetRepository;
import com.oudda.service.AdminService;
import com.oudda.service.QrService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.security.Principal;

/**
 * رموز QR — §3.8 (FR-075…FR-085)، الدفعة 4: توليد الصورة من الخادم،
 * صفحة الملصق للطباعة، مسح الرمز (مع بديل الإدخال اليدوي NFR-041)،
 * إعادة إنشاء وإلغاء. كل مسار محكوم برمزه في §2.6 على مستوى الخادم.
 */
@Controller
public class QrController {

    private final AssetRepository assets;
    private final QrService qr;
    private final AdminService admin;

    public QrController(AssetRepository assets, QrService qr, AdminService admin) {
        this.assets = assets;
        this.qr = qr;
        this.admin = admin;
    }

    /** صورة PNG لرمز QR الخاص بأصل (FR-076). */
    @GetMapping("/assets/{id}/qr.png")
    @PreAuthorize("hasAuthority('QR_VIEW')")
    public ResponseEntity<byte[]> qrPng(@PathVariable Long id) {
        Asset asset = assets.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("الأصل غير موجود"));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "inline; filename=\"qr-" + asset.getAssetTag() + ".png\"")
                .contentType(MediaType.IMAGE_PNG)
                .body(qr.pngForAsset(asset));
    }

    /** صفحة ملصق قابلة للطباعة (FR-078) — ملصق واحد لكل أصل لا الصفحة كاملة. */
    @GetMapping("/assets/{id}/qr-label")
    @PreAuthorize("hasAuthority('QR_PRINT')")
    public String qrLabel(@PathVariable Long id, Model model) {
        Asset asset = assets.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("الأصل غير موجود"));
        qr.ensureQrCode(asset);
        model.addAttribute("asset", asset);
        return "assets/qr-label";
    }

    /** صفحة المسح — كاميرا/قارئ خارجي يملأ الحقل، أو إدخال يدوي (NFR-041). */
    @GetMapping("/qr/scan")
    @PreAuthorize("hasAuthority('QR_SCAN')")
    public String scanForm() {
        return "qr/scan";
    }

    /** حلّ رمز ممسوح أو مكتوب ثم التوجيه لصفحة الأصل بعد التحقق (FR-082). */
    @PostMapping("/qr/scan")
    @PreAuthorize("hasAuthority('QR_SCAN')")
    public String scan(@RequestParam String code, Model model) {
        return qr.resolve(code)
                .map(asset -> "redirect:/assets/" + asset.getId())
                .orElseGet(() -> {
                    model.addAttribute("error", "الرمز لا يطابق أي أصل مسجّل — تحقق من الرمز وأعد المحاولة");
                    return "qr/scan";
                });
    }

    @PostMapping("/assets/{id}/qr/regenerate")
    @PreAuthorize("hasAuthority('QR_REGENERATE')")
    public String regenerate(@PathVariable Long id, Principal principal, Model model) {
        User actor = admin.loadUserByEmail(principal.getName());
        qr.regenerate(id, actor);
        model.addAttribute("notice", "أُعيد إنشاء رمز QR للأصل");
        return "redirect:/assets/" + id;
    }

    @PostMapping("/assets/{id}/qr/revoke")
    @PreAuthorize("hasAuthority('QR_REVOKE')")
    public String revoke(@PathVariable Long id, Principal principal, Model model) {
        User actor = admin.loadUserByEmail(principal.getName());
        qr.revoke(id, actor);
        model.addAttribute("notice", "أُلغي رمز QR للأصل — المسح عنه لن يفتح الأصل بعد الآن");
        return "redirect:/assets/" + id;
    }
}
