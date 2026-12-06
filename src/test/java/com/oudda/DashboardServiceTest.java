package com.oudda;

import com.oudda.model.Asset;
import com.oudda.model.AssetCategory;
import com.oudda.repository.AssetCategoryRepository;
import com.oudda.repository.AssetRepository;
import com.oudda.service.DashboardService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * إحصائيات لوحة التحكم (§3.5) تعكس البيانات الفعلية — بلا أرقام وهمية.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class DashboardServiceTest {

    @Autowired
    private DashboardService dashboardService;

    @Autowired
    private AssetRepository assets;

    @Autowired
    private AssetCategoryRepository categories;

    @Test
    void statsReflectRealData() {
        DashboardService.DashboardStats empty = dashboardService.stats();
        assertEquals(0, empty.totalAssets());

        AssetCategory category = new AssetCategory();
        category.setName("أدوات");
        categories.save(category);

        Asset available = new Asset();
        available.setAssetTag("OUD-D-001");
        available.setName("مثقاب");
        available.setCategory(category);
        assets.save(available);

        Asset borrowed = new Asset();
        borrowed.setAssetTag("OUD-D-002");
        borrowed.setName("منشار");
        borrowed.setCategory(category);
        borrowed.setStatus(Asset.AssetStatus.BORROWED);
        assets.save(borrowed);

        DashboardService.DashboardStats stats = dashboardService.stats();
        assertEquals(2, stats.totalAssets());
        assertEquals(1, stats.availableAssets());
        assertEquals(1, stats.borrowedAssets());
        assertEquals(0, stats.damagedAssets());
    }
}
