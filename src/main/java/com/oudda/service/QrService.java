package com.oudda.service;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.WriterException;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.oudda.model.Asset;
import com.oudda.repository.AssetRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * رموز QR من الخادم — §3.8 (FR-075…FR-085)، الدفعة 4.
 *
 * <p>قرار موثق (PLAN.md سؤال 8 — بلا جواب في SRS): رمز QR هو ترميز
 * لمعرّف الأصل الفريد {@code asset_tag} بصيغة {@code OUDDA:<assetTag>}،
 * لا رمزاً عشوائياً مستقلاً — فلا هوية متعارضة مع المعرف (DR-031، §3.21)،
 * والرمز المطبوع يبقى صالحاً ما دام الأصل موجوداً. إعادة الإنشاء فقط
 * (FR-083) تنتج رمزاً عشوائياً جديداً عند الاشتباه بتسربه؛ والإلغاء
 * (FR-084) يمسح الرمز فيمسح المسح عنه.
 *
 * <p>المسح: كاميرا من المتصفحات المدعومة مع بديل إدخال الرمز يدوياً
 * (NFR-041) — المسار {@code /qr/scan} يقبل الرمز الممسوح أو المكتوب
 * (qr_code أو asset_tag) ويوجّه لصفحة الأصل بعد التحقق (FR-082).
 * الوصول لصفحة الأصل عبر QR لا يمنح أي صلاحية تعديل (NFR-016).
 */
@Service
@Transactional
public class QrService {

    private final AssetRepository assets;
    private final HistoryService history;
    private final AuditService audit;

    public QrService(AssetRepository assets, HistoryService history, AuditService audit) {
        this.assets = assets;
        this.history = history;
        this.audit = audit;
    }

    /** حمولة QR الحتمية لأصل — ترميز معرّفه الفريد. */
    public static String payloadFor(Asset asset) {
        return "OUDDA:" + asset.getAssetTag();
    }

    /** يضمن وجود رمز QR للأصل (FR-075): ينشئ الحمولة الحتمية إن غابت. */
    public Asset ensureQrCode(Asset asset) {
        if (asset.getQrCode() == null || asset.getQrCode().isBlank()) {
            asset.setQrCode(payloadFor(asset));
            asset = assets.save(asset);
        }
        return asset;
    }

    /** توليد صورة PNG لرمز QR (FR-076/078) — 300×300 افتراضياً. */
    public byte[] pngFor(String payload, int size) {
        try {
            QRCodeWriter writer = new QRCodeWriter();
            BitMatrix matrix = writer.encode(payload, BarcodeFormat.QR_CODE, size, size,
                    Map.of(EncodeHintType.CHARACTER_SET, "UTF-8",
                            EncodeHintType.MARGIN, 1));
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(matrix, "PNG", out);
            return out.toByteArray();
        } catch (WriterException | IOException e) {
            throw new IllegalStateException("تعذّر توليد رمز QR", e);
        }
    }

    public byte[] pngForAsset(Asset asset) {
        return pngFor(ensureQrCode(asset).getQrCode(), 300);
    }

    /**
     * حلّ رمز ممسوح أو مكتوب (FR-082): يطابق qr_code أولاً ثم asset_tag
     * (البديل اليدوي NFR-041). يعيد فارغاً إن لم يطابق أصلاً موجوداً
     * غير ملغى — والأصل الملغى (محذوف منطقياً) لا يظهر أصلاً بفعل
     * {@code @SQLRestriction} على الكيان.
     */
    @Transactional(readOnly = true)
    public Optional<Asset> resolve(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        String trimmed = code.trim();
        Optional<Asset> byQr = assets.findByQrCode(trimmed);
        if (byQr.isPresent()) {
            return byQr;
        }
        if (trimmed.startsWith("OUDDA:")) {
            String tag = trimmed.substring("OUDDA:".length());
            int colon = tag.indexOf(':');
            if (colon >= 0) {
                tag = tag.substring(0, colon);
            }
            return assets.findByAssetTag(tag);
        }
        return assets.findByAssetTag(trimmed);
    }

    /** إعادة إنشاء الرمز (FR-083) — رمز عشوائي جديد مع سلامة الربط بالمعرف الأصلي. */
    public Asset regenerate(Long assetId, com.oudda.model.User actor) {
        Asset asset = assets.findById(assetId)
                .orElseThrow(() -> new IllegalArgumentException("الأصل غير موجود"));
        String oldCode = asset.getQrCode();
        asset.setQrCode("OUDDA:" + asset.getAssetTag() + ":"
                + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        asset = assets.save(asset);
        history.record(asset, actor, "QR_REGENERATED", "أُعيد إنشاء رمز QR للأصل", oldCode,
                asset.getQrCode(), "ASSET", asset.getId());
        audit.log(actor, "QR_REGENERATE", "ASSET", asset.getId(), "أُعيد إنشاء رمز QR للأصل " + asset.getAssetTag());
        return asset;
    }

    /** إلغاء الرمز (FR-084) — عند الفقدان أو إساءة الاستخدام؛ المسح عنه يفشل بعدها. */
    public Asset revoke(Long assetId, com.oudda.model.User actor) {
        Asset asset = assets.findById(assetId)
                .orElseThrow(() -> new IllegalArgumentException("الأصل غير موجود"));
        String oldCode = asset.getQrCode();
        asset.setQrCode(null);
        asset = assets.save(asset);
        history.record(asset, actor, "QR_REVOKED", "أُلغي رمز QR للأصل", oldCode, null, "ASSET", asset.getId());
        audit.log(actor, "QR_REVOKE", "ASSET", asset.getId(), "أُلغي رمز QR للأصل " + asset.getAssetTag());
        return asset;
    }
}
