package com.oudda;

import com.oudda.model.Asset;
import com.oudda.model.AssetCategory;
import com.oudda.model.AssetLocation;
import com.oudda.model.Inventory;
import com.oudda.model.InventoryItem;
import com.oudda.model.User;
import com.oudda.repository.AssetCategoryRepository;
import com.oudda.repository.AssetLocationRepository;
import com.oudda.repository.AssetRepository;
import com.oudda.repository.RoleRepository;
import com.oudda.service.AdminService;
import com.oudda.service.InventoryService;
import com.oudda.service.QrService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * الدفعة 4 — QR من الخادم (FR-075…085) والجرد (AT-082…087):
 * حمولة QR ترميز للمعرف، توليد PNG، حلّ الرمز، إعادة إنشاء/إلغاء،
 * وتدفق الجرد كاملاً: إنشاء ← بدء ← مسح (موجود/مكتشف) ← إكمال
 * (المفقود التلقائي) ← اعتماد رسمي.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class QrInventoryTest {

    @Autowired
    private QrService qr;

    @Autowired
    private InventoryService inventories;

    @Autowired
    private AdminService admin;

    @Autowired
    private RoleRepository roles;

    @Autowired
    private AssetRepository assets;

    @Autowired
    private AssetCategoryRepository categories;

    @Autowired
    private AssetLocationRepository locations;

    private User storekeeper;
    private User assetManager;
    private User auditor;
    private Asset asset;
    private Asset otherAsset;

    @BeforeEach
    void setUp() {
        User bootstrap = admin.loadUserByEmail("admin@oudda.local");
        storekeeper = makeUser(bootstrap, "أمين", "qr-store@oudda.local", "أمين المستودع");
        assetManager = makeUser(bootstrap, "مدير أصول", "qr-am@oudda.local", "مدير الأصول");
        auditor = makeUser(bootstrap, "مراجع", "qr-aud@oudda.local", "المراجع");
        AssetCategory category = new AssetCategory();
        category.setName("حواسيب-qr");
        categories.save(category);
        AssetLocation location = new AssetLocation();
        location.setName("مخزن-qr");
        locations.save(location);
        asset = new Asset();
        asset.setAssetTag("OUD-QR-001");
        asset.setName("حاسوب الجرد");
        asset.setCategory(category);
        asset.setLocation(location);
        assets.save(asset);
        otherAsset = new Asset();
        otherAsset.setAssetTag("OUD-QR-002");
        otherAsset.setName("حاسوب آخر");
        otherAsset.setCategory(category);
        otherAsset.setLocation(location);
        assets.save(otherAsset);
    }

    private User makeUser(User actor, String name, String email, String roleName) {
        User user = admin.createUser(name, email, null, "Password123",
                User.AccountStatus.ACTIVE, actor);
        admin.assignRole(user.getId(), roles.findByName(roleName).orElseThrow().getId(), actor);
        return user;
    }

    @Test
    void qrPayloadIsAssetTagEncoding() {
        Asset ensured = qr.ensureQrCode(asset);
        assertEquals("OUDDA:OUD-QR-001", ensured.getQrCode());
        assertEquals("OUDDA:OUD-QR-001", QrService.payloadFor(asset));
    }

    @Test
    void qrPngIsValidPng() {
        byte[] png = qr.pngForAsset(asset);
        assertTrue(png.length > 100);
        // توقيع PNG السحري.
        assertEquals((byte) 0x89, png[0]);
        assertEquals((byte) 'P', png[1]);
        assertEquals((byte) 'N', png[2]);
        assertEquals((byte) 'G', png[3]);
    }

    @Test
    void qrResolveByCodeAndByTag() {
        qr.ensureQrCode(asset);
        assertEquals(asset.getId(), qr.resolve("OUDDA:OUD-QR-001").orElseThrow().getId());
        assertEquals(asset.getId(), qr.resolve("OUD-QR-001").orElseThrow().getId());
        assertTrue(qr.resolve("OUDDA:NONEXISTENT").isEmpty());
    }

    @Test
    void qrRegenerateAndRevoke() {
        qr.ensureQrCode(asset);
        Asset regenerated = qr.regenerate(asset.getId(), assetManager);
        assertNotNull(regenerated.getQrCode());
        assertTrue(regenerated.getQrCode().startsWith("OUDDA:OUD-QR-001:"));
        assertTrue(qr.resolve(regenerated.getQrCode()).isPresent());
        Asset revoked = qr.revoke(asset.getId(), assetManager);
        assertNull(revoked.getQrCode());
        assertTrue(qr.resolve("OUDDA:OUD-QR-001").isPresent()); // المعرف نفسه ما زال يُحل يدوياً
    }

    @Test
    void inventoryFullFlow() {
        Inventory inventory = inventories.create(storekeeper.getEmail(), "جرد اختبار",
                null, null, null, null);
        assertEquals(Inventory.InventoryStatus.DRAFT, inventory.getStatus());
        inventories.start(storekeeper.getEmail(), inventory.getId());
        InventoryItem found = inventories.scan(storekeeper.getEmail(), inventory.getId(), "OUD-QR-001");
        assertEquals(InventoryItem.InventoryResult.FOUND, found.getResult());
        // مسح مكرر لا ينشئ بنداً ثانياً.
        inventories.scan(storekeeper.getEmail(), inventory.getId(), "OUDDA:OUD-QR-001");
        assertEquals(1, inventories.itemsFor(inventory).size());
        // إكمال: الأصل الثاني المتوقَّع لم يُسجَّل فيُعلَّم مفقوداً تلقائياً.
        Inventory completed = inventories.complete(storekeeper.getEmail(), inventory.getId());
        assertEquals(Inventory.InventoryStatus.COMPLETED, completed.getStatus());
        InventoryService.InventorySummary summary = inventories.summary(completed);
        assertEquals(2, summary.expected());
        assertEquals(1, summary.found());
        assertEquals(1, summary.missing());
        assertEquals(0, summary.discovered());
        assertTrue(completed.getResults().contains("مفقود: 1"));
    }

    @Test
    void inventoryDiscoveredAssetOutsideScope() {
        AssetLocation otherLocation = new AssetLocation();
        otherLocation.setName("مخزن آخر-qr");
        locations.save(otherLocation);
        Inventory inventory = inventories.create(storekeeper.getEmail(), "جرد موقع واحد",
                otherLocation.getId(), null, null, null);
        inventories.start(storekeeper.getEmail(), inventory.getId());
        InventoryItem item = inventories.scan(storekeeper.getEmail(), inventory.getId(), "OUD-QR-001");
        assertEquals(InventoryItem.InventoryResult.DISCOVERED, item.getResult());
        assertEquals(0, inventories.summary(inventory).expected());
        assertEquals(1, inventories.summary(inventory).discovered());
    }

    @Test
    void inventoryApproveRequiresCompletionAndPermission() {
        Inventory inventory = inventories.create(storekeeper.getEmail(), "جرد الاعتماد",
                null, null, null, null);
        // اعتماد قبل الإكمال مرفوض.
        assertThrows(IllegalArgumentException.class,
                () -> inventories.approve(assetManager.getEmail(), inventory.getId()));
        inventories.start(storekeeper.getEmail(), inventory.getId());
        inventories.complete(storekeeper.getEmail(), inventory.getId());
        // المراجع لا يعتمد (بلا ASSET_UPDATE) — يراجع عبر الملاحظات فقط.
        assertThrows(IllegalArgumentException.class,
                () -> inventories.approve(auditor.getEmail(), inventory.getId()));
        Inventory approved = inventories.approve(assetManager.getEmail(), inventory.getId());
        assertEquals(Inventory.InventoryStatus.APPROVED, approved.getStatus());
    }

    @Test
    void inventoryScanUnknownCodeFails() {
        Inventory inventory = inventories.create(storekeeper.getEmail(), "جرد رمز خاطئ",
                null, null, null, null);
        inventories.start(storekeeper.getEmail(), inventory.getId());
        assertThrows(IllegalArgumentException.class,
                () -> inventories.scan(storekeeper.getEmail(), inventory.getId(), "OUDDA:NOPE"));
    }

    @Test
    void inventoryScanBeforeStartFails() {
        Inventory inventory = inventories.create(storekeeper.getEmail(), "جرد لم يبدأ",
                null, null, null, null);
        assertThrows(IllegalArgumentException.class,
                () -> inventories.scan(storekeeper.getEmail(), inventory.getId(), "OUD-QR-001"));
    }
}
