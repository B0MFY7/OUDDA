package com.oudda;

import com.oudda.model.Asset;
import com.oudda.model.AssetCategory;
import com.oudda.repository.AssetCategoryRepository;
import com.oudda.repository.AssetRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * ربط الكيانات: إنشاء أصل وحفظه، ومنع تكرار المعرف الفريد (FR-048)،
 * والحذف المنطقي — الحذف يعلّم deleted_at ولا يمحو الصف (DR-039).
 */
@DataJpaTest
@ActiveProfiles("test")
class AssetMappingTest {

    @Autowired
    private TestEntityManager em;

    @Autowired
    private AssetRepository assets;

    @Autowired
    private AssetCategoryRepository categories;

    @Autowired
    private JdbcTemplate jdbc;

    private AssetCategory category() {
        AssetCategory c = new AssetCategory();
        c.setName("حواسيب");
        return categories.save(c);
    }

    private Asset asset(String tag) {
        Asset a = new Asset();
        a.setAssetTag(tag);
        a.setName("حاسوب محمول");
        a.setCategory(category());
        return a;
    }

    @Test
    void savesAndFindsAssetByTag() {
        Asset saved = assets.save(asset("OUD-TEST-001"));
        assertTrue(assets.findByAssetTag("OUD-TEST-001").isPresent());
        assertEquals(Asset.AssetStatus.AVAILABLE, saved.getStatus());
    }

    @Test
    void duplicateAssetTagIsRejected() {
        AssetCategory category = category();
        Asset first = new Asset();
        first.setAssetTag("OUD-TEST-002");
        first.setName("حاسوب محمول");
        first.setCategory(category);
        assets.saveAndFlush(first);

        Asset duplicate = new Asset();
        duplicate.setAssetTag("OUD-TEST-002");
        duplicate.setName("حاسوب آخر");
        duplicate.setCategory(category);
        assertThrows(DataIntegrityViolationException.class, () -> {
            assets.saveAndFlush(duplicate);
            em.flush();
        });
    }

    @Test
    void deleteIsLogicalNotPhysical() {
        Asset saved = assets.save(asset("OUD-TEST-003"));
        Long id = saved.getId();
        assets.deleteById(id);
        em.flush();
        em.clear();
        // عبر المستودع: مختفٍ (SQLRestriction)
        assertFalse(assets.findById(id).isPresent());
        // في الجدول مباشرة: الصف موجود وعليه deleted_at
        java.sql.Timestamp deletedAt = jdbc.queryForObject(
                "SELECT deleted_at FROM assets WHERE id = ?", java.sql.Timestamp.class, id);
        assertTrue(deletedAt != null, "الحذف المنطقي يجب أن يعلّم deleted_at");
    }
}
