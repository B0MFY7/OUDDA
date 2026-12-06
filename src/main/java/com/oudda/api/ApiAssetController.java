package com.oudda.api;

import com.oudda.model.Asset;
import com.oudda.model.User;
import com.oudda.repository.AssetCategoryRepository;
import com.oudda.repository.AssetLocationRepository;
import com.oudda.repository.AssetRepository;
import com.oudda.repository.UserRepository;
import com.oudda.service.AuditService;
import com.oudda.service.HistoryService;
import com.oudda.service.QrService;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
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

import java.math.BigDecimal;
import java.security.Principal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * API الأصول — DR-077…DR-083 (الدفعة 7): JSON موحد، مصادقة Basic
 * بحساب مستخدم، وتفويض بنفس رموز الصلاحيات الـ81 على مستوى الخادم
 * (NFR-011). الإصدار في المسار ({@code /api/v1}) — DR-083.
 */
@RestController
@RequestMapping("/api/v1/assets")
public class ApiAssetController {

    public record AssetDto(Long id, String assetTag, String name, String description,
                           String serialNumber, String model, String manufacturer,
                           String purchaseDate, String purchaseCost, String status,
                           String conditionStatus, String category, String location,
                           String qrCode) {
    }

    public record AssetCreateRequest(String assetTag, String name, String description,
                                     String serialNumber, String model, String manufacturer,
                                     String purchaseDate, String purchaseCost,
                                     Long categoryId, Long locationId) {
    }

    private final AssetRepository assets;
    private final AssetCategoryRepository categories;
    private final AssetLocationRepository locations;
    private final UserRepository users;
    private final QrService qr;
    private final HistoryService history;
    private final AuditService audit;

    public ApiAssetController(AssetRepository assets, AssetCategoryRepository categories,
                              AssetLocationRepository locations, UserRepository users,
                              QrService qr, HistoryService history, AuditService audit) {
        this.assets = assets;
        this.categories = categories;
        this.locations = locations;
        this.users = users;
        this.qr = qr;
        this.history = history;
        this.audit = audit;
    }

    static AssetDto toDto(Asset asset) {
        return new AssetDto(asset.getId(), asset.getAssetTag(), asset.getName(),
                asset.getDescription(), asset.getSerialNumber(), asset.getModel(),
                asset.getManufacturer(),
                asset.getPurchaseDate() == null ? null : asset.getPurchaseDate().toString(),
                asset.getPurchaseCost() == null ? null : asset.getPurchaseCost().toPlainString(),
                asset.getStatus().name(),
                asset.getConditionStatus() == null ? null : asset.getConditionStatus().name(),
                asset.getCategory() == null ? null : asset.getCategory().getName(),
                asset.getLocation() == null ? null : asset.getLocation().getName(),
                asset.getQrCode());
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ASSET_VIEW')")
    public Map<String, Object> list(@RequestParam(defaultValue = "0") int page,
                                    @RequestParam(defaultValue = "20") int size) {
        var result = assets.findAll(PageRequest.of(page, Math.min(size, 100),
                Sort.by(Sort.Direction.DESC, "createdAt")));
        return Map.of(
                "data", result.getContent().stream().map(ApiAssetController::toDto).toList(),
                "page", result.getNumber(),
                "size", result.getSize(),
                "total", result.getTotalElements());
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('ASSET_VIEW')")
    public AssetDto get(@PathVariable Long id) {
        return toDto(assets.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("الأصل غير موجود")));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('ASSET_CREATE')")
    public ResponseEntity<AssetDto> create(@RequestBody AssetCreateRequest body, Principal principal) {
        if (body.assetTag() == null || body.assetTag().isBlank()) {
            throw new IllegalArgumentException("المعرف الفريد (assetTag) إلزامي");
        }
        if (assets.existsByAssetTag(body.assetTag().trim())) {
            throw new IllegalArgumentException("المعرف موجود مسبقاً: " + body.assetTag());
        }
        if (body.name() == null || body.name().isBlank()) {
            throw new IllegalArgumentException("اسم الأصل إلزامي");
        }
        if (body.categoryId() == null) {
            throw new IllegalArgumentException("التصنيف إلزامي");
        }
        User actor = users.findByEmail(principal.getName())
                .orElseThrow(() -> new IllegalArgumentException("المستخدم غير موجود"));
        Asset asset = new Asset();
        asset.setAssetTag(body.assetTag().trim());
        asset.setName(body.name().trim());
        asset.setDescription(body.description());
        asset.setSerialNumber(body.serialNumber());
        asset.setModel(body.model());
        asset.setManufacturer(body.manufacturer());
        if (body.purchaseDate() != null && !body.purchaseDate().isBlank()) {
            asset.setPurchaseDate(LocalDate.parse(body.purchaseDate()));
        }
        if (body.purchaseCost() != null && !body.purchaseCost().isBlank()) {
            asset.setPurchaseCost(new BigDecimal(body.purchaseCost()));
        }
        asset.setCategory(categories.findById(body.categoryId())
                .orElseThrow(() -> new IllegalArgumentException("التصنيف غير موجود")));
        if (body.locationId() != null) {
            asset.setLocation(locations.findById(body.locationId())
                    .orElseThrow(() -> new IllegalArgumentException("الموقع غير موجود")));
        }
        asset.setCreatedBy(actor);
        asset.setStatus(Asset.AssetStatus.AVAILABLE);
        asset.setConditionStatus(Asset.ConditionStatus.GOOD);
        asset = assets.save(asset);
        qr.ensureQrCode(asset);
        history.record(asset, actor, "ASSET_CREATED", "أُضيف الأصل عبر API", "ASSET", asset.getId());
        audit.log(actor, "ASSET_CREATE_API", "Asset", asset.getId(),
                "إنشاء أصل عبر API: " + asset.getAssetTag());
        return ResponseEntity.status(HttpStatus.CREATED).body(toDto(asset));
    }

    /** رمز QR للأصل عبر API (FR-076) — الحمولة ورابط الصورة. */
    @GetMapping("/{id}/qr")
    @PreAuthorize("hasAuthority('QR_VIEW')")
    public Map<String, Object> qrCode(@PathVariable Long id) {
        Asset asset = assets.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("الأصل غير موجود"));
        asset = qr.ensureQrCode(asset);
        return Map.of("assetTag", asset.getAssetTag(), "qrCode", asset.getQrCode(),
                "pngUrl", "/assets/" + asset.getId() + "/qr.png");
    }
}
