package com.edualto.certificate.service;

import com.edualto.certificate.domain.Certificate;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.springframework.stereotype.Component;

@Component
public class CertificatePdfGenerator {
    private static final ZoneId ISSUER_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter
            .ofPattern("d 'tháng' M, uuuu").withZone(ISSUER_ZONE);
    private static final DateTimeFormatter HASH_DATE_FORMATTER = DateTimeFormatter
            .ofPattern("dd/MM/yyyy").withZone(ISSUER_ZONE);

    // Match the paper, engraved frame, and serif hierarchy of CertificateSheet.
    private static final Color PAPER = new Color(250, 248, 238);
    private static final Color INK = new Color(16, 43, 36);
    private static final Color PINE = new Color(22, 78, 61);
    private static final Color MUTED = new Color(76, 93, 85);
    private static final Color BRASS = new Color(140, 101, 43);
    private static final Color GOLD_RULE = new Color(185, 173, 140);
    private static final Color FRAME = new Color(40, 87, 68);
    private static final Color ENGRAVING = new Color(212, 221, 205);
    private static final Color SEAL_PAPER = new Color(247, 240, 220);

    private final QrCodeGenerator qrCodeGenerator;

    public CertificatePdfGenerator(QrCodeGenerator qrCodeGenerator) {
        this.qrCodeGenerator = qrCodeGenerator;
    }

    public byte[] generate(Certificate certificate, String verificationUrl) {
        try (PDDocument document = new PDDocument()) {
            PDRectangle landscapeA4 = new PDRectangle(PDRectangle.A4.getHeight(), PDRectangle.A4.getWidth());
            document.addPage(new PDPage(landscapeA4));

            float width = landscapeA4.getWidth();
            float height = landscapeA4.getHeight();
            PDFont regular = loadFont(document, "/fonts/Roboto-Regular.ttf");
            PDFont bold = loadFont(document, "/fonts/Roboto-Bold.ttf");
            PDFont display = loadFont(document, "/fonts/LiberationSerif-Bold.ttf");

            try (PDPageContentStream stream = new PDPageContentStream(document, document.getPage(0))) {
                drawPaper(stream, document, width, height);
                drawBrand(stream, document, bold, width, height);

                float center = width / 2f;
                drawCentered(stream, display, 44f, "Chứng nhận hoàn thành", center, 435f, INK);
                drawCentered(stream, bold, 9f, "CERTIFICATE OF COMPLETION", center, 409f, PINE);

                TextBlock student = fitBlock(certificate.studentName(), display, 52f, 29f, width - 135f, 2);
                if (student.lines().size() > 1) {
                    student = fitBlock(certificate.studentName(), display, 33f, 24f, width - 135f, 2);
                }
                float nameBase = 300f;
                float firstNameLine = nameBase + (student.lines().size() - 1) * student.leading();
                drawCentered(stream, regular, 11.5f, "Chứng nhận rằng học viên",
                        center, firstNameLine + student.fontSize() + 4f, MUTED);
                drawTextBlock(stream, display, student, center, firstNameLine, PINE);

                drawRule(stream, center - 134f, 277f, center - 11f, 277f, BRASS, 0.7f);
                drawRule(stream, center + 11f, 277f, center + 134f, 277f, BRASS, 0.7f);
                drawDiamond(stream, center, 277f, 3.3f);

                drawCentered(stream, regular, 11.5f, "đã hoàn thành xuất sắc toàn bộ nội dung xuất bản của khóa học",
                        center, 248f, MUTED);
                TextBlock course = fitBlock(certificate.courseTitle(), display, 26f, 15f, width - 164f, 2);
                float courseBottom = drawTextBlock(stream, display, course, center, 215f, INK);
                String instructor = "Giảng viên hướng dẫn: " + certificate.instructorName();
                drawCentered(stream, regular, fittedSize(regular, 10.7f, instructor, width - 160f),
                        instructor, center, courseBottom - 23f, MUTED);

                drawRule(stream, 60f, 146f, width - 60f, 146f, GOLD_RULE, 0.7f);
                drawMetadata(stream, regular, bold, certificate);
                drawSignature(stream, regular, bold, 295f, 437f, true,
                        "Giảng viên phụ trách", certificate.instructorName());
                drawSignature(stream, regular, bold, 454f, 605f, false,
                        "Hội đồng Đào tạo EduAlto", "EduAlto Academic Board");
                drawVerification(stream, document, regular, bold, width, verificationUrl);
            }

            ByteArrayOutputStream output = new ByteArrayOutputStream();
            document.save(output);
            return output.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException("Không thể tạo file PDF chứng chỉ", exception);
        }
    }

    private void drawPaper(PDPageContentStream stream, PDDocument document, float width, float height)
            throws IOException {
        stream.setNonStrokingColor(PAPER);
        stream.addRect(0, 0, width, height);
        stream.fill();

        drawEngravedFan(stream, 67f, height - 64f, false);
        drawEngravedFan(stream, width - 67f, 64f, true);

        // Use the same pre-composited artwork as the web and browser print.
        try (InputStream input = getClass().getResourceAsStream("/images/certificate-watermark.png")) {
            if (input == null) {
                throw new IOException("Missing EduAlto certificate watermark");
            }
            PDImageXObject watermark = PDImageXObject.createFromByteArray(
                    document, input.readAllBytes(), "edualto-watermark");
            float watermarkWidth = 238f;
            float watermarkHeight = watermarkWidth * watermark.getHeight() / watermark.getWidth();
            stream.drawImage(watermark, (width - watermarkWidth) / 2f, (height - watermarkHeight) / 2f,
                    watermarkWidth, watermarkHeight);
        }

        drawFrame(stream, 10.5f, width, height, FRAME, 1.6f);
        drawFrame(stream, 15.5f, width, height, BRASS, 0.6f);
        for (float inset : new float[] {18.5f, 20f}) {
            float end = inset + 21f;
            drawCorner(stream, inset, inset, end, end);
            drawCorner(stream, width - inset, inset, width - end, end);
            drawCorner(stream, inset, height - inset, end, height - end);
            drawCorner(stream, width - inset, height - inset, width - end, height - end);
        }
    }

    private void drawEngravedFan(PDPageContentStream stream, float cx, float cy, boolean reflected)
            throws IOException {
        stream.setStrokingColor(ENGRAVING);
        stream.setLineWidth(0.5f);
        float sign = reflected ? -1f : 1f;
        for (int index = 0; index < 16; index++) {
            double rotation = Math.toRadians(38 - index * 7);
            double cosine = Math.cos(rotation);
            double sine = Math.sin(rotation);
            float rx = 55f + index * 3.8f;
            float ry = 16f + index * 3.15f;
            for (int node = 0; node <= 72; node++) {
                double theta = Math.PI * 2 * node / 72;
                double x = rx * Math.cos(theta);
                double y = ry * Math.sin(theta);
                float px = cx + sign * (float) (x * cosine - y * sine);
                float py = cy + sign * (float) (x * sine + y * cosine);
                if (node == 0) {
                    stream.moveTo(px, py);
                } else {
                    stream.lineTo(px, py);
                }
            }
            stream.stroke();
        }
    }

    private void drawBrand(
            PDPageContentStream stream, PDDocument document, PDFont bold, float width, float height
    ) throws IOException {
        try (InputStream input = getClass().getResourceAsStream("/images/logo-with-text.png")) {
            if (input == null) {
                drawCentered(stream, bold, 16f, "EduAlto", width / 2f, height - 64f, PINE);
            } else {
                PDImageXObject logo = PDImageXObject.createFromByteArray(document, input.readAllBytes(), "edualto-logo");
                float logoHeight = 43f;
                float logoWidth = logoHeight * logo.getWidth() / logo.getHeight();
                stream.drawImage(logo, (width - logoWidth) / 2f, height - 93f, logoWidth, logoHeight);
            }
        }
        drawCentered(stream, bold, 8.6f, "NỀN TẢNG HỌC TẬP TRỰC TUYẾN • CHỨNG CHỈ ĐIỆN TỬ",
                width / 2f, height - 110f, BRASS);
    }

    private void drawMetadata(PDPageContentStream stream, PDFont regular, PDFont bold, Certificate certificate)
            throws IOException {
        String displayDate = DATE_FORMATTER.format(certificate.issuedAt());
        String hashDate = HASH_DATE_FORMATTER.format(certificate.issuedAt());
        String hash = computeSecurityHash(
                certificate.certificateNumber(), certificate.studentName(), certificate.courseTitle(), hashDate);

        drawText(stream, bold, 8f, "NGÀY CẤP CHỨNG NHẬN", 60f, 124f, BRASS);
        drawText(stream, bold, 10.5f, displayDate, 60f, 111f, INK);
        drawText(stream, bold, 8f, "MÃ CHỨNG NHẬN", 60f, 94f, BRASS);
        drawText(stream, bold, fittedSize(bold, 9.5f, certificate.certificateNumber(), 215f),
                certificate.certificateNumber(), 60f, 81f, PINE);
        drawText(stream, bold, 7.8f, "MÃ BĂM BẢO MẬT (SEC-HASH)", 60f, 64f, BRASS);
        drawText(stream, regular, 8.7f, hash, 60f, 51.5f, MUTED);
    }

    private void drawSignature(
            PDPageContentStream stream, PDFont regular, PDFont bold, float left, float right, boolean instructor,
            String label, String caption
    ) throws IOException {
        float center = (left + right) / 2f;
        stream.setStrokingColor(PINE);
        stream.setLineWidth(1.5f);

        if (instructor) {
            stream.moveTo(center - 46f, 95f);
            stream.curveTo(center - 26f, 121f, center - 21f, 108f, center - 9f, 107f);
            stream.curveTo(center + 10f, 106f, center + 11f, 118f, center + 26f, 111f);
            stream.curveTo(center + 38f, 106f, center + 44f, 115f, center + 46f, 103f);
            stream.moveTo(center - 34f, 100f);
            stream.curveTo(center - 24f, 90f, center - 2f, 91f, center + 9f, 94f);
        } else {
            stream.moveTo(center - 47f, 97f);
            stream.curveTo(center - 19f, 121f, center - 20f, 92f, center + 1f, 103f);
            stream.curveTo(center + 5f, 119f, center + 22f, 98f, center + 47f, 113f);
        }
        stream.stroke();

        drawRule(stream, left, 86f, right, 86f, GOLD_RULE, 0.55f);
        drawCentered(stream, bold, 9f, label, center, 72f, INK);
        drawCentered(stream, regular, fittedSize(regular, 8.5f, caption, right - left),
                caption, center, 59f, MUTED);
    }

    private void drawVerification(
            PDPageContentStream stream, PDDocument document, PDFont regular, PDFont bold, float width,
            String verificationUrl
    ) throws IOException {
        float cx = width - 168f;
        float cy = 86f;
        stream.setNonStrokingColor(SEAL_PAPER);
        circlePath(stream, cx, cy, 34f);
        stream.fill();
        drawCircle(stream, cx, cy, 34f, BRASS, 1.15f);
        drawCircle(stream, cx, cy, 31.9f, BRASS, 0.55f);
        drawCentered(stream, bold, 7.2f, "TEM BẢO MẬT", cx, cy + 9f, PINE);
        drawCentered(stream, bold, 6.0f, "CHỐNG LÀM GIẢ", cx, cy + 0.5f, PINE);
        for (int star = -2; star <= 2; star++) {
            drawStar(stream, cx + star * 5.2f, cy - 6.5f);
        }
        drawCentered(stream, bold, 5.8f, "EDUALTO VERIFIED", cx, cy - 16f, PINE);

        byte[] qrBytes = qrCodeGenerator.generatePng(verificationUrl, 200, 200);
        PDImageXObject qr = PDImageXObject.createFromByteArray(document, qrBytes, "certificate-qr");
        float qrX = width - 122f;
        float qrY = 61f;
        stream.setNonStrokingColor(Color.WHITE);
        stream.setStrokingColor(GOLD_RULE);
        stream.setLineWidth(0.65f);
        stream.addRect(qrX - 4f, qrY - 4f, 63f, 63f);
        stream.fillAndStroke();
        stream.drawImage(qr, qrX, qrY, 55f, 55f);
        drawCentered(stream, regular, 8.1f, "Quét xác thực", qrX + 27.5f, 45f, PINE);
    }

    private PDFont loadFont(PDDocument document, String resourcePath) throws IOException {
        try (InputStream input = getClass().getResourceAsStream(resourcePath)) {
            if (input == null) {
                throw new IOException("Missing certificate font: " + resourcePath);
            }
            return PDType0Font.load(document, input, true);
        }
    }

    private TextBlock fitBlock(String raw, PDFont font, float size, float minSize, float maxWidth, int maxLines)
            throws IOException {
        String text = supportedText(raw, font);
        for (float candidate = size; candidate >= minSize; candidate -= 1f) {
            List<String> lines = wrap(text, font, candidate, maxWidth);
            if (!lines.isEmpty() && lines.size() <= maxLines) {
                return new TextBlock(lines, candidate);
            }
        }
        List<String> lines = wrap(text, font, minSize, maxWidth);
        if (!lines.isEmpty() && lines.size() <= maxLines) {
            return new TextBlock(lines, minSize);
        }
        // Prefer shrinking the complete field to truncating a legitimate name or course title.
        return new TextBlock(List.of(text), fittedSize(font, minSize, text, maxWidth));
    }

    private List<String> wrap(String text, PDFont font, float size, float maxWidth) throws IOException {
        List<String> lines = new ArrayList<>();
        String line = "";
        for (String word : text.split("\\s+")) {
            String combined = line.isEmpty() ? word : line + " " + word;
            if (!line.isEmpty() && textWidth(font, size, combined) > maxWidth) {
                lines.add(line);
                line = word;
            } else {
                line = combined;
            }
            if (textWidth(font, size, line) > maxWidth) {
                return List.of();
            }
        }
        lines.add(line);
        return lines;
    }

    private float drawTextBlock(
            PDPageContentStream stream, PDFont font, TextBlock block, float center, float baseline, Color color
    ) throws IOException {
        for (int index = 0; index < block.lines().size(); index++) {
            drawCentered(stream, font, block.fontSize(), block.lines().get(index),
                    center, baseline - index * block.leading(), color);
        }
        return baseline - (block.lines().size() - 1) * block.leading();
    }

    private float fittedSize(PDFont font, float size, String text, float maxWidth) throws IOException {
        float width = textWidth(font, size, supportedText(text, font));
        return width > maxWidth ? size * maxWidth / width : size;
    }

    private float textWidth(PDFont font, float size, String supportedText) throws IOException {
        return font.getStringWidth(supportedText) * size / 1000f;
    }

    private String supportedText(String text, PDFont font) throws IOException {
        if (text == null) {
            return "";
        }
        String normalized = Normalizer.normalize(text, Normalizer.Form.NFC).replaceAll("[\\p{Cntrl}]", " ");
        try {
            font.encode(normalized);
            return normalized;
        } catch (IllegalArgumentException missingGlyph) {
            // Preserve supported Vietnamese letters when just one exotic glyph is unavailable.
            StringBuilder result = new StringBuilder();
            for (int offset = 0; offset < normalized.length();) {
                int point = normalized.codePointAt(offset);
                String glyph = new String(Character.toChars(point));
                offset += Character.charCount(point);
                try {
                    font.encode(glyph);
                    result.append(glyph);
                } catch (IllegalArgumentException unavailable) {
                    result.append('?');
                }
            }
            return result.toString();
        }
    }

    private void drawText(PDPageContentStream stream, PDFont font, float size, String text, float x, float y,
            Color color) throws IOException {
        stream.setNonStrokingColor(color);
        stream.beginText();
        stream.setFont(font, size);
        stream.newLineAtOffset(x, y);
        stream.showText(supportedText(text, font));
        stream.endText();
    }

    private void drawCentered(PDPageContentStream stream, PDFont font, float size, String text, float center, float y,
            Color color) throws IOException {
        float textWidth = textWidth(font, size, supportedText(text, font));
        drawText(stream, font, size, text, center - textWidth / 2f, y, color);
    }

    private void drawFrame(PDPageContentStream stream, float inset, float width, float height, Color color,
            float lineWidth) throws IOException {
        stream.setStrokingColor(color);
        stream.setLineWidth(lineWidth);
        stream.addRect(inset, inset, width - 2 * inset, height - 2 * inset);
        stream.stroke();
    }

    private void drawCorner(PDPageContentStream stream, float x, float y, float endX, float endY) throws IOException {
        stream.setStrokingColor(BRASS);
        stream.setLineWidth(0.55f);
        stream.moveTo(endX, y);
        stream.lineTo(x, y);
        stream.lineTo(x, endY);
        stream.stroke();
    }

    private void drawRule(PDPageContentStream stream, float x1, float y1, float x2, float y2, Color color,
            float lineWidth) throws IOException {
        stream.setStrokingColor(color);
        stream.setLineWidth(lineWidth);
        stream.moveTo(x1, y1);
        stream.lineTo(x2, y2);
        stream.stroke();
    }

    private void drawCircle(PDPageContentStream stream, float cx, float cy, float radius, Color color, float lineWidth)
            throws IOException {
        stream.setStrokingColor(color);
        stream.setLineWidth(lineWidth);
        circlePath(stream, cx, cy, radius);
        stream.stroke();
    }

    private void circlePath(PDPageContentStream stream, float cx, float cy, float r) throws IOException {
        float k = 0.55228475f * r;
        stream.moveTo(cx - r, cy);
        stream.curveTo(cx - r, cy + k, cx - k, cy + r, cx, cy + r);
        stream.curveTo(cx + k, cy + r, cx + r, cy + k, cx + r, cy);
        stream.curveTo(cx + r, cy - k, cx + k, cy - r, cx, cy - r);
        stream.curveTo(cx - k, cy - r, cx - r, cy - k, cx - r, cy);
        stream.closePath();
    }

    private void drawStar(PDPageContentStream stream, float cx, float cy) throws IOException {
        stream.setNonStrokingColor(BRASS);
        for (int point = 0; point < 10; point++) {
            double angle = point * Math.PI / 5 + Math.PI / 2;
            float radius = point % 2 == 0 ? 2.05f : 0.9f;
            float x = cx + (float) (radius * Math.cos(angle));
            float y = cy + (float) (radius * Math.sin(angle));
            if (point == 0) {
                stream.moveTo(x, y);
            } else {
                stream.lineTo(x, y);
            }
        }
        stream.closePath();
        stream.fill();
    }

    private void drawDiamond(PDPageContentStream stream, float cx, float cy, float size) throws IOException {
        stream.setNonStrokingColor(BRASS);
        stream.moveTo(cx, cy + size);
        stream.lineTo(cx + size, cy);
        stream.lineTo(cx, cy - size);
        stream.lineTo(cx - size, cy);
        stream.closePath();
        stream.fill();
    }

    private String computeSecurityHash(String certNumber, String studentName, String courseTitle, String date) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            String raw = certNumber + "|" + studentName + "|" + courseTitle + "|" + date;
            byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                hex.append(String.format("%02X", hash[i]));
            }
            return "SEC-" + hex.substring(0, 4) + "-" + hex.substring(4, 8) + "-" + hex.substring(8, 12) + "-" + hex.substring(12, 16);
        } catch (NoSuchAlgorithmException exception) {
            return "SEC-AUTHENTIC-VALID";
        }
    }

    private record TextBlock(List<String> lines, float fontSize) {
        private float leading() {
            return fontSize * 1.12f;
        }
    }
}
