package com.oudda.service;

import com.oudda.model.Asset;
import com.oudda.model.Inventory;
import com.oudda.model.InventoryItem;
import com.oudda.model.User;
import com.oudda.repository.AssetLocationRepository;
import com.oudda.repository.AssetRepository;
import com.oudda.repository.InventoryItemRepository;
import com.oudda.repository.InventoryRepository;
import com.oudda.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * الجرد — DR-015 وDR-028 وDR-066 وAT-082…AT-087 (الدفعة 4).
 *
 * <p>فجوة SRS الداخلية (ف-1): الجرد بلا وحدة FR مستقلة في §3 — البناء
 * هنا يتبع الكيان (DR-015) واختبارات القبول (AT-082…087) ومرجع Laravel
 * (إنشاء/بنود موجود-مفقود-مكتشف/إكمال)، مع إضافة خطوة الاعتماد الرسمي
 * المنفصلة (AT-087) التي كانت ناقصة في المرجع.
 *
 * <p>التدفق: مسودة ← بدء (قيد التنفيذ) ← مسح QR/إدخال يدوي لكل أصل
 * (موجود/مكتشف) أو تعليم مفقود ← إكمال (يُعلَّم كل متوقَّع لم يُسجَّل
 * مفقوداً تلقائياً ويُحفظ ملخص الفروقات) ← اعتماد رسمي يثبّت النتائج.
 *
 * <p>قرار موثق — لا رمز صلاحية للجرد في الـ81 (§2.6 بلا INVENTORY_*):
 * التنفيذ (إنشاء/بدء/مسح/تعليم/إكمال) يتطلب ASSET_TRANSFER أو
 * ASSET_UPDATE — أي أمين المستودع (ينفذ الجرد ميدانياً §2.3 ROLE-04)
 * أو مدير الأصول/مدير المؤسسة؛ والاعتماد الرسمي يتطلب ASSET_UPDATE
 * وحده (مدير الأصول يتابع الجرد §2.3 ROLE-03)؛ والمراجع يراجع عبر
 * العرض وملاحظات التدقيق (الدفعة 6) لا بالاعتماد — لأنه «لا يعدّل ما
 * يراجعه» (§2.10). «المتوقَّع» = الأصول غير المتقاعدة في موقع الجرد
 * (أو كل المواقع إن لم يُحدَّد موقع)؛ والأصل المتقاعد لا يُجرد.
 */
@Service
@Transactional
public class InventoryService {

    private final InventoryRepository inventories;
    private final InventoryItemRepository items;
    private final AssetRepository assets;
    private final AssetLocationRepository locations;
    private final UserRepository users;
    private final QrService qr;
    private final HistoryService history;
    private final AuditService audit;

    public InventoryService(InventoryRepository inventories,
                            InventoryItemRepository items,
                            AssetRepository assets,
                            AssetLocationRepository locations,
                            UserRepository users,
                            QrService qr,
                            HistoryService history,
                            AuditService audit) {
        this.inventories = inventories;
        this.items = items;
        this.assets = assets;
        this.locations = locations;
        this.users = users;
        this.qr = qr;
        this.history = history;
        this.audit = audit;
    }

    public User loadUser(String email) {
        User user = users.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("المستخدم غير موجود"));
        user.getRoles().size();
        user.getRoles().forEach(r -> r.getPermissions().size());
        return user;
    }

    /** تنفيذ الجرد: أمين مستودع أو مدير أصول/مؤسسة (انظر ترويسة الصنف). */
    public static boolean canExecute(User actor) {
        return actor.hasPermission("ASSET_TRANSFER") || actor.hasPermission("ASSET_UPDATE");
    }

    /** الاعتماد الرسمي: مدير أصول/مؤسسة فقط (ASSET_UPDATE). */
    public static boolean canApprove(User actor) {
        return actor.hasPermission("ASSET_UPDATE");
    }

    public static String statusLabel(Inventory.InventoryStatus status) {
        return switch (status) {
            case DRAFT -> "مسودة";
            case IN_PROGRESS -> "قيد التنفيذ";
            case COMPLETED -> "مكتمل — بانتظار الاعتماد";
            case APPROVED -> "معتمد";
        };
    }

    public static String resultLabel(InventoryItem.InventoryResult result) {
        return switch (result) {
            case FOUND -> "موجود";
            case MISSING -> "مفقود";
            case DISCOVERED -> "مكتشف غير مسجّل";
        };
    }

    @Transactional(readOnly = true)
    public List<Inventory> listAll() {
        return inventories.findAll();
    }

    @Transactional(readOnly = true)
    public Inventory get(Long id) {
        return inventories.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("عملية الجرد غير موجودة"));
    }

    /** الأصول المتوقَّع وجودها في الجرد — غير المتقاعدة في نطاقه. */
    @Transactional(readOnly = true)
    public List<Asset> expectedAssets(Inventory inventory) {
        List<Asset> expected = new ArrayList<>();
        for (Asset asset : assets.findAll()) {
            if (asset.getStatus() == Asset.AssetStatus.RETIRED) {
                continue;
            }
            if (inventory.getLocation() == null
                    || (asset.getLocation() != null
                    && asset.getLocation().getId().equals(inventory.getLocation().getId()))) {
                expected.add(asset);
            }
        }
        return expected;
    }

    @Transactional(readOnly = true)
    public List<InventoryItem> itemsFor(Inventory inventory) {
        return items.findByInventoryOrderByCreatedAtAsc(inventory);
    }

    @Transactional(readOnly = true)
    public InventorySummary summary(Inventory inventory) {
        long expected = expectedAssets(inventory).size();
        long found = items.countByInventoryAndResult(inventory, InventoryItem.InventoryResult.FOUND);
        long missing = items.countByInventoryAndResult(inventory, InventoryItem.InventoryResult.MISSING);
        long discovered = items.countByInventoryAndResult(inventory, InventoryItem.InventoryResult.DISCOVERED);
        return new InventorySummary(expected, found, missing, discovered);
    }

    public record InventorySummary(long expected, long found, long missing, long discovered) {
    }

    public Inventory create(String actorEmail, String name, Long locationId,
                            LocalDate startDate, LocalDate endDate, String notes) {
        User actor = loadUser(actorEmail);
        if (!canExecute(actor)) {
            throw new IllegalArgumentException("لا تملك صلاحية تنفيذ الجرد");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("اسم عملية الجرد إلزامي");
        }
        Inventory inventory = new Inventory();
        inventory.setName(name.trim());
        if (locationId != null) {
            inventory.setLocation(locations.findById(locationId)
                    .orElseThrow(() -> new IllegalArgumentException("الموقع غير موجود")));
        }
        inventory.setStartDate(startDate);
        inventory.setEndDate(endDate);
        inventory.setNotes(notes);
        inventory.setResponsible(actor);
        inventory.setStatus(Inventory.InventoryStatus.DRAFT);
        inventory = inventories.save(inventory);
        audit.log(actor, "INVENTORY_CREATE", "INVENTORY", inventory.getId(),
                "أُنشئت عملية جرد: " + inventory.getName());
        return inventory;
    }

    public Inventory start(String actorEmail, Long id) {
        User actor = loadUser(actorEmail);
        Inventory inventory = get(id);
        requireCanExecute(actor);
        if (inventory.getStatus() != Inventory.InventoryStatus.DRAFT) {
            throw new IllegalArgumentException("لا يمكن بدء جرد ليس في حالة مسودة");
        }
        inventory.setStatus(Inventory.InventoryStatus.IN_PROGRESS);
        inventory = inventories.save(inventory);
        audit.log(actor, "INVENTORY_START", "INVENTORY", inventory.getId(),
                "بدأت عملية الجرد: " + inventory.getName());
        return inventory;
    }

    /**
     * مسح QR داخل شاشة الجرد (FR-082 + NFR-041): الرمز الممسوح أو
     * المكتوب يدوياً. الأصل المتوقَّع ← موجود؛ وغير المتوقَّع ← مكتشف
     * غير مسجَّل للمراجعة (AT-085). المسح المكرر للأصل نفسه لا ينشئ
     * بنداً ثانياً.
     */
    public InventoryItem scan(String actorEmail, Long id, String code) {
        User actor = loadUser(actorEmail);
        Inventory inventory = get(id);
        requireCanExecute(actor);
        if (inventory.getStatus() != Inventory.InventoryStatus.IN_PROGRESS) {
            throw new IllegalArgumentException("الجرد ليس قيد التنفيذ — لا يمكن تسجيل نتائج الآن");
        }
        Asset asset = qr.resolve(code)
                .orElseThrow(() -> new IllegalArgumentException("الرمز لا يطابق أي أصل مسجّل"));
        boolean expected = expectedAssets(inventory).stream()
                .anyMatch(a -> a.getId().equals(asset.getId()));
        InventoryItem.InventoryResult result =
                expected ? InventoryItem.InventoryResult.FOUND : InventoryItem.InventoryResult.DISCOVERED;
        Optional<InventoryItem> existing = items.findByInventoryAndAsset(inventory, asset);
        InventoryItem item;
        if (existing.isPresent()) {
            item = existing.get();
            item.setResult(result);
        } else {
            item = new InventoryItem();
            item.setInventory(inventory);
            item.setAsset(asset);
            item.setResult(result);
        }
        item = items.save(item);
        history.record(asset, actor,
                expected ? "INVENTORY_FOUND" : "INVENTORY_DISCOVERED",
                expected ? "وُجد الأصل في الجرد: " + inventory.getName()
                        : "اكتُشف الأصل في الجرد (غير مسجّل في نطاقه): " + inventory.getName(),
                "INVENTORY", inventory.getId());
        audit.log(actor, "INVENTORY_SCAN", "INVENTORY", inventory.getId(),
                (expected ? "موجود: " : "مكتشف: ") + asset.getAssetTag());
        return item;
    }

    /** تعليم أصل متوقَّع مفقوداً (AT-084). */
    public InventoryItem markMissing(String actorEmail, Long id, Long assetId, String notes) {
        User actor = loadUser(actorEmail);
        Inventory inventory = get(id);
        requireCanExecute(actor);
        if (inventory.getStatus() != Inventory.InventoryStatus.IN_PROGRESS) {
            throw new IllegalArgumentException("الجرد ليس قيد التنفيذ — لا يمكن تسجيل نتائج الآن");
        }
        Asset asset = assets.findById(assetId)
                .orElseThrow(() -> new IllegalArgumentException("الأصل غير موجود"));
        if (expectedAssets(inventory).stream().noneMatch(a -> a.getId().equals(asset.getId()))) {
            throw new IllegalArgumentException("الأصل ليس من المتوقَّع وجوده في هذا الجرد");
        }
        InventoryItem item = items.findByInventoryAndAsset(inventory, asset)
                .orElseGet(() -> {
                    InventoryItem created = new InventoryItem();
                    created.setInventory(inventory);
                    created.setAsset(asset);
                    return created;
                });
        item.setResult(InventoryItem.InventoryResult.MISSING);
        item.setNotes(notes);
        item = items.save(item);
        history.record(asset, actor, "INVENTORY_MISSING",
                "الأصل مفقود في الجرد: " + inventory.getName(), "INVENTORY", inventory.getId());
        audit.log(actor, "INVENTORY_MARK_MISSING", "INVENTORY", inventory.getId(),
                "مفقود: " + asset.getAssetTag());
        return item;
    }

    /**
     * إكمال الجرد (AT-086): كل متوقَّع لم يُسجَّل يُعلَّم مفقوداً تلقائياً،
     * ويُحفظ ملخص الفروقات في حقل النتائج (DR-066).
     */
    public Inventory complete(String actorEmail, Long id) {
        User actor = loadUser(actorEmail);
        Inventory inventory = get(id);
        requireCanExecute(actor);
        if (inventory.getStatus() != Inventory.InventoryStatus.IN_PROGRESS) {
            throw new IllegalArgumentException("لا يمكن إكمال جرد ليس قيد التنفيذ");
        }
        for (Asset asset : expectedAssets(inventory)) {
            if (items.findByInventoryAndAsset(inventory, asset).isEmpty()) {
                InventoryItem item = new InventoryItem();
                item.setInventory(inventory);
                item.setAsset(asset);
                item.setResult(InventoryItem.InventoryResult.MISSING);
                items.save(item);
            }
        }
        InventorySummary summary = summary(inventory);
        inventory.setResults("المتوقع: " + summary.expected() + " — موجود: " + summary.found()
                + " — مفقود: " + summary.missing() + " — مكتشف غير مسجّل: " + summary.discovered());
        inventory.setStatus(Inventory.InventoryStatus.COMPLETED);
        inventory = inventories.save(inventory);
        audit.log(actor, "INVENTORY_COMPLETE", "INVENTORY", inventory.getId(),
                "اكتمل الجرد: " + inventory.getName() + " — " + inventory.getResults());
        return inventory;
    }

    /**
     * الاعتماد الرسمي لنتائج الجرد (AT-087): خطوة منفصلة بصلاحيات
     * اعتماد قبل تثبيت النتائج النهائية. بلا اعتماد تبقى النتائج
     * غير مثبّتة — ولا يُغيَّر أي أصل تلقائياً (الأصول المفقودة تُعالج
     * بإجراءات لاحقة موثقة، لا بحذف أو تغيير حالة صامت).
     */
    public Inventory approve(String actorEmail, Long id) {
        User actor = loadUser(actorEmail);
        Inventory inventory = get(id);
        if (!canApprove(actor)) {
            throw new IllegalArgumentException("اعتماد نتائج الجرد يتطلب صلاحية إدارة الأصول");
        }
        if (inventory.getStatus() != Inventory.InventoryStatus.COMPLETED) {
            throw new IllegalArgumentException("لا يمكن اعتماد جرد لم يكتمل بعد");
        }
        inventory.setStatus(Inventory.InventoryStatus.APPROVED);
        inventory = inventories.save(inventory);
        audit.log(actor, "INVENTORY_APPROVE", "INVENTORY", inventory.getId(),
                "اعتُمدت نتائج الجرد: " + inventory.getName() + " — " + inventory.getResults());
        return inventory;
    }

    private void requireCanExecute(User actor) {
        if (!canExecute(actor)) {
            throw new IllegalArgumentException("لا تملك صلاحية تنفيذ الجرد");
        }
    }
}
