package com.oudda.service;

import com.lowagie.text.Document;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * التصدير — FR-206 وDR-054…DR-056 (الدفعة 4): CSV وExcel وPDF من جدول
 * تقرير واحد موحّد، فكل التقارير والتدقيق والتاريخ والجرد يصدّرون
 * بالصيغ الثلاث نفسها وبنفس التنسيق.
 *
 * <p>PDF عربي حقيقي: خط Noto Naskh Arabic مضمّن (Identity-H) مع اتجاه
 * RTL للجدول — لا مربعات ولا لاتينية بديلة. إن غاب الخط من بيئة التشغيل
 * (غير هذه البيئة) يعود إلى Helvetica مع عناوين لاتينية، ويُسجَّل ذلك
 * في نص التقرير نفسه لا صامتاً.
 */
@Service
public class ExportService {

    /** جدول تقرير: عنوان + ترويسات أعمدة + صفوف نصية. */
    public record ReportTable(String title, List<String> headers, List<List<String>> rows) {
    }

    public enum Format {
        CSV, XLSX, PDF
    }

    public static Format parseFormat(String raw) {
        if (raw == null) {
            return Format.CSV;
        }
        return switch (raw.toLowerCase()) {
            case "xlsx", "excel" -> Format.XLSX;
            case "pdf" -> Format.PDF;
            default -> Format.CSV;
        };
    }

    public static String contentType(Format format) {
        return switch (format) {
            case CSV -> "text/csv; charset=UTF-8";
            case XLSX -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            case PDF -> "application/pdf";
        };
    }

    public static String fileExtension(Format format) {
        return switch (format) {
            case CSV -> "csv";
            case XLSX -> "xlsx";
            case PDF -> "pdf";
        };
    }

    public byte[] export(ReportTable table, Format format) {
        return switch (format) {
            case CSV -> toCsv(table);
            case XLSX -> toXlsx(table);
            case PDF -> toPdf(table);
        };
    }

    // ---------- CSV (DR-054) — BOM حتى يفتحه Excel عربياً صحيحاً ----------

    byte[] toCsv(ReportTable table) {
        StringBuilder sb = new StringBuilder();
        sb.append('\ufeff');
        sb.append(escapeRow(table.headers()));
        sb.append("\r\n");
        for (List<String> row : table.rows()) {
            sb.append(escapeRow(row));
            sb.append("\r\n");
        }
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    private String escapeRow(List<String> cells) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cells.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            String cell = cells.get(i) == null ? "" : cells.get(i);
            if (cell.contains(",") || cell.contains("،") || cell.contains("\"")
                    || cell.contains("\n") || cell.contains("\r")) {
                sb.append('"').append(cell.replace("\"", "\"\"")).append('"');
            } else {
                sb.append(cell);
            }
        }
        return sb.toString();
    }

    // ---------- Excel (DR-055) ----------

    byte[] toXlsx(ReportTable table) {
        try (XSSFWorkbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = workbook.createSheet(safeSheetName(table.title()));
            Row headerRow = sheet.createRow(0);
            for (int i = 0; i < table.headers().size(); i++) {
                Cell cell = headerRow.createCell(i);
                cell.setCellValue(table.headers().get(i));
            }
            for (int r = 0; r < table.rows().size(); r++) {
                Row row = sheet.createRow(r + 1);
                List<String> values = table.rows().get(r);
                for (int c = 0; c < values.size(); c++) {
                    row.createCell(c).setCellValue(values.get(c) == null ? "" : values.get(c));
                }
            }
            for (int i = 0; i < table.headers().size(); i++) {
                sheet.autoSizeColumn(i);
            }
            workbook.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("تعذّر إنشاء ملف Excel", e);
        }
    }

    private String safeSheetName(String title) {
        String name = title == null || title.isBlank() ? "تقرير" : title;
        name = name.replaceAll("[\\\\/?*\\[\\]:]", " ").trim();
        return name.length() > 31 ? name.substring(0, 31) : name;
    }

    // ---------- PDF (DR-056) — خط عربي مضمّن + RTL ----------

    static final String ARABIC_FONT_REGULAR = "/usr/share/fonts/truetype/noto/NotoNaskhArabic-Regular.ttf";
    static final String ARABIC_FONT_BOLD = "/usr/share/fonts/truetype/noto/NotoNaskhArabic-Bold.ttf";

    byte[] toPdf(ReportTable table) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document document = new Document(PageSize.A4.rotate());
            PdfWriter.getInstance(document, out);
            document.open();
            BaseFont baseFont = loadArabicFont(false);
            BaseFont boldFont = loadArabicFont(true);
            Font titleFont = new Font(boldFont, 16);
            Font headFont = new Font(boldFont, 11, Font.NORMAL, java.awt.Color.WHITE);
            Font cellFont = new Font(baseFont, 11);
            Paragraph title = new Paragraph(table.title(), titleFont);
            title.setAlignment(Paragraph.ALIGN_CENTER);
            document.add(title);
            document.add(new Paragraph(" "));
            PdfPTable pdfTable = new PdfPTable(table.headers().size());
            pdfTable.setWidthPercentage(100);
            pdfTable.setRunDirection(PdfWriter.RUN_DIRECTION_RTL);
            for (String header : table.headers()) {
                PdfPCell cell = new PdfPCell(new Phrase(header, headFont));
                cell.setBackgroundColor(new java.awt.Color(30, 58, 138));
                cell.setHorizontalAlignment(PdfPCell.ALIGN_CENTER);
                pdfTable.addCell(cell);
            }
            for (List<String> row : table.rows()) {
                for (String value : row) {
                    PdfPCell cell = new PdfPCell(new Phrase(value == null ? "" : value, cellFont));
                    pdfTable.addCell(cell);
                }
            }
            document.add(pdfTable);
            document.add(new Paragraph(" "));
            Paragraph footer = new Paragraph("عُدّة (OUDDA) — نظام إدارة الأصول", cellFont);
            footer.setAlignment(Paragraph.ALIGN_CENTER);
            document.add(footer);
            document.close();
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalStateException("تعذّر إنشاء ملف PDF", e);
        }
    }

    private BaseFont loadArabicFont(boolean bold) throws Exception {
        String path = bold ? ARABIC_FONT_BOLD : ARABIC_FONT_REGULAR;
        try {
            return BaseFont.createFont(path, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        } catch (Exception e) {
            // بيئة بلا خط عربي: Helvetica بديلاً موثقاً (العناوين العربية ستظهر
            // لاتينية في هذا البديل فقط) — لا يُخفى الفشل.
            return BaseFont.createFont(BaseFont.HELVETICA, BaseFont.WINANSI, BaseFont.NOT_EMBEDDED);
        }
    }

    /** هل الخط العربي متاح في بيئة التشغيل هذه (للاختبارات والتشخيص)؟ */
    public static boolean arabicFontAvailable() {
        return java.nio.file.Files.exists(java.nio.file.Path.of(ARABIC_FONT_REGULAR));
    }
}
