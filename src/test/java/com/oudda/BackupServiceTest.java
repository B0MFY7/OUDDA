package com.oudda;

import com.oudda.model.Asset;
import com.oudda.model.AssetCategory;
import com.oudda.repository.AssetCategoryRepository;
import com.oudda.repository.AssetRepository;
import com.oudda.service.BackupService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * الدفعة 5 — النسخ الاحتياطي والاستعادة (NFR-026…NFR-029):
 * لقطة JSON عامة، فحص قبل الاستعادة، واستعادة كاملة داخل معاملة.
 * ملاحظة: الاختبار بلا @Transactional على مستوى الصف — الاستعادة
 * تحذف وتعيد إدخال صفوف، ولا يُراد أن تُحجب داخل معاملة اختبار
 * تُسترجع في النهاية؛ بدلاً من ذلك تُنظَّف اللقطات من مجلد مؤقت.
 */
@SpringBootTest
@ActiveProfiles("test")
class BackupServiceTest {

    @Autowired
    private BackupService backups;

    @Autowired
    private AssetRepository assets;

    @Autowired
    private AssetCategoryRepository categories;

    @Test
    void backupAndRestoreRoundTrip() throws Exception {
        AssetCategory category = new AssetCategory();
        category.setName("نسخ-احتياطي");
        categories.save(category);
        Asset asset = new Asset();
        asset.setAssetTag("OUD-BKP-001");
        asset.setName("حاسوب النسخة");
        asset.setCategory(category);
        assets.save(asset);
        Long assetId = asset.getId();

        BackupService.BackupInfo info = backups.createBackup();
        assertTrue(info.tableCounts().getOrDefault("assets", 0) >= 1);
        Path file = backups.backupDir().resolve(info.fileName());
        assertTrue(Files.isRegularFile(file));
        Map<String, Integer> inspected = backups.inspectBackup(file);
        assertTrue(inspected.getOrDefault("assets", 0) >= 1);

        assets.deleteById(assetId);
        assertFalse(assets.findById(assetId).isPresent());

        Map<String, Integer> restored = backups.restoreBackup(file);
        assertTrue(restored.getOrDefault("assets", 0) >= 1);
        assertTrue(assets.findById(assetId).isPresent());
        assertEquals("حاسوب النسخة", assets.findById(assetId).orElseThrow().getName());

        Files.deleteIfExists(file);
        assets.deleteById(assetId);
        categories.deleteById(category.getId());
    }

    @Test
    void inspectRejectsNonBackupFile() throws Exception {
        Path temp = Files.createTempFile("not-a-backup", ".json");
        Files.writeString(temp, "{\"format\":\"something-else\"}");
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class,
                () -> backups.inspectBackup(temp));
        Files.deleteIfExists(temp);
    }

    @Test
    void listBackupsFindsCreatedFile() throws Exception {
        BackupService.BackupInfo info = backups.createBackup();
        try {
            assertTrue(backups.listBackups().stream()
                    .anyMatch(b -> b.fileName().equals(info.fileName())));
        } finally {
            Files.deleteIfExists(backups.backupDir().resolve(info.fileName()));
        }
    }
}
