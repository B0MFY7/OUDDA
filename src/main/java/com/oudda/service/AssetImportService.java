package com.oudda.service;

import com.oudda.model.Asset;
import com.oudda.model.AssetCategory;
import com.oudda.model.AssetLocation;
import com.oudda.model.User;
import com.oudda.repository.AssetCategoryRepository;
import com.oudda.repository.AssetLocationRepository;
import com.oudda.repository.AssetRepository;
import com.oudda.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * استيراد الأصول — DR-051…DR-053 (الدفعة 6): ملف CSV منظم، فحص كل
 * صف قبل الحفظ، وتقرير نتائج (ناجح/مرفوض/سبب) لكل صف.
 *
 * <p>صيغة الملف (سطر ترويسة إلزامي):
 * {@code assetTag,name,category,location,serialNumber,model,manufacturer,purchaseDate,cost}
 * التواريخ {@code yyyy-MM-dd}، والتكلفة عدد عشري. التصنيف يجب أن يوجد
 * مسبقاً بالاسم — لا يُنشأ تصنيف صامتاً من الاستيراد (قرار موثق: إنشاء
 * التصنيفات صلاحية إدارية منفصلة FR-064)؛ والموقع اختياري ويجب أن يوجد
 * بالاسم إن ذُكر. الصفوف الصالحة تُحفظ فقط؛ والمرفوضة تُسرد بأسبابها
 * في التقرير ولا يُحفظ منها شيء.
 *
 * <p>قرار موثق: الاستيراد CSV فقط في الإصدار الأول — DR-051 يقول
 * «ملفات منظمة» بلا صيغة ملزمة؛ استيراد Excel (XLSX) توسعة لاحقة
 * موثقة لا ادعاء بتنفيذها.
 */
@Service
@Transactional
public class AssetImportService {

    public record RowResult(int line, String assetTag, boolean ok, String message) {
    }

    public record ImportReport(int total, int imported, int rejected, List<RowResult> rows) {
    }

    private final AssetRepository assets;
    private final AssetCategoryRepository categories;
    private final AssetLocationRepository locations;
    private final UserRepository users;
    private final HistoryService history;
    private final AuditService audit;

    public AssetImportService(AssetRepository assets,
                              AssetCategoryRepository categories,
                              AssetLocationRepository locations,
                              UserRepository users,
                              HistoryService history,
                              AuditService audit) {
        this.assets = assets;
        this.categories = categories;
        this.locations = locations;
        this.users = users;
        this.history = history;
        this.audit = audit;
    }

    /** فحص الملف فقط (DR-052) — بلا حفظ إطلاقاً. */
    public ImportReport preview(MultipartFile file) throws IOException {
        return process(file, false, null);
    }

    /** استيراد الصفوف الصالحة فقط — كل صف صالح يُحفظ، وكل مرفوض يُسرد. */
    public ImportReport importFile(MultipartFile file, String actorEmail) throws IOException {
        User actor = users.findByEmail(actorEmail)
                .orElseThrow(() -> new IllegalArgumentException("المستخدم غير موجود"));
        return process(file, true, actor);
    }

    private ImportReport process(MultipartFile file, boolean save, User actor) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("اختر ملف CSV للاستيراد");
        }
        String fileName = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase();
        if (!fileName.endsWith(".csv")) {
            throw new IllegalArgumentException("صيغة الملف يجب أن تكون CSV");
        }
        List<RowResult> results = new ArrayList<>();
        Set<String> seenTags = new HashSet<>();
        int imported = 0;
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(file.getInputStream(), StandardCharsets.UTF_8))) {
            String header = reader.readLine();
            if (header == null || !header.trim().toLowerCase().startsWith("assettag")) {
                throw new IllegalArgumentException(
                        "سطر الترويسة غير صحيح — يجب أن يبدأ بـ assetTag,name,category,location,serialNumber,model,manufacturer,purchaseDate,cost");
            }
            String line;
            int lineNumber = 1;
            while ((line = reader.readLine()) != null) {
                lineNumber++;
                if (line.isBlank()) {
                    continue;
                }
                RowResult result = processRow(line, lineNumber, seenTags, save, actor);
                results.add(result);
                if (result.ok()) {
                    imported++;
                }
            }
        }
        int rejected = (int) results.stream().filter(r -> !r.ok()).count();
        if (save && actor != null) {
            audit.log(actor, "ASSET_IMPORT", "Asset", null,
                    "استيراد أصول من ملف: " + imported + " ناجح، " + rejected + " مرفوض");
        }
        return new ImportReport(results.size(), imported, rejected, results);
    }

    private RowResult processRow(String line, int lineNumber, Set<String> seenTags,
                                 boolean save, User actor) {
        List<String> cells = splitCsv(line);
        String tag = cell(cells, 0);
        String name = cell(cells, 1);
        String categoryName = cell(cells, 2);
        String locationName = cell(cells, 3);
        if (tag.isBlank()) {
            return new RowResult(lineNumber, tag, false, "المعرف الفريد (assetTag) إلزامي");
        }
        if (!seenTags.add(tag)) {
            return new RowResult(lineNumber, tag, false, "معرف مكرر داخل الملف نفسه");
        }
        if (assets.existsByAssetTag(tag)) {
            return new RowResult(lineNumber, tag, false, "المعرف موجود مسبقاً في النظام");
        }
        if (name.isBlank()) {
            return new RowResult(lineNumber, tag, false, "اسم الأصل إلزامي");
        }
        if (categoryName.isBlank()) {
            return new RowResult(lineNumber, tag, false, "التصنيف إلزامي");
        }
        AssetCategory category = categories.findByName(categoryName).orElse(null);
        if (category == null) {
            return new RowResult(lineNumber, tag, false, "التصنيف غير موجود: " + categoryName);
        }
        AssetLocation location = null;
        if (!locationName.isBlank()) {
            location = locations.findAll().stream()
                    .filter(l -> l.getName().equals(locationName)).findFirst().orElse(null);
            if (location == null) {
                return new RowResult(lineNumber, tag, false, "الموقع غير موجود: " + locationName);
            }
        }
        LocalDate purchaseDate = null;
        String purchaseDateRaw = cell(cells, 7);
        if (!purchaseDateRaw.isBlank()) {
            try {
                purchaseDate = LocalDate.parse(purchaseDateRaw);
            } catch (Exception e) {
                return new RowResult(lineNumber, tag, false, "تاريخ الشراء غير صحيح (الصيغة yyyy-MM-dd)");
            }
        }
        BigDecimal cost = null;
        String costRaw = cell(cells, 8);
        if (!costRaw.isBlank()) {
            try {
                cost = new BigDecimal(costRaw);
                if (cost.signum() < 0) {
                    return new RowResult(lineNumber, tag, false, "القيمة لا تكون سالبة");
                }
            } catch (NumberFormatException e) {
                return new RowResult(lineNumber, tag, false, "القيمة غير رقمية: " + costRaw);
            }
        }
        if (save) {
            Asset asset = new Asset();
            asset.setAssetTag(tag);
            asset.setName(name);
            asset.setCategory(category);
            asset.setLocation(location);
            asset.setSerialNumber(cell(cells, 4).isBlank() ? null : cell(cells, 4));
            asset.setModel(cell(cells, 5).isBlank() ? null : cell(cells, 5));
            asset.setManufacturer(cell(cells, 6).isBlank() ? null : cell(cells, 6));
            asset.setPurchaseDate(purchaseDate);
            asset.setPurchaseCost(cost);
            asset.setCreatedBy(actor);
            asset.setStatus(Asset.AssetStatus.AVAILABLE);
            asset.setConditionStatus(Asset.ConditionStatus.GOOD);
            asset = assets.save(asset);
            history.record(asset, actor, "ASSET_CREATED",
                    "أُضيف الأصل بالاستيراد من ملف CSV", "ASSET", asset.getId());
        }
        return new RowResult(lineNumber, tag, true, save ? "استُورد" : "صالح للاستيراد");
    }

    private static String cell(List<String> cells, int index) {
        return index < cells.size() ? cells.get(index).trim() : "";
    }

    /** تقسيم سطر CSV مع دعم الحقول المقتبسة وعلامات الاقتباس المضاعفة. */
    static List<String> splitCsv(String line) {
        List<String> cells = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        current.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    current.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',') {
                cells.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        cells.add(current.toString());
        return cells;
    }
}
