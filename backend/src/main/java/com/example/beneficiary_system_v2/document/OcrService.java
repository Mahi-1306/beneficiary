package com.example.beneficiary_system_v2.document;

import net.sourceforge.tess4j.ITesseract;
import net.sourceforge.tess4j.Tesseract;
import net.sourceforge.tess4j.TesseractException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.beans.factory.annotation.Value;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;

@Service
public class OcrService {

    private static final Logger log = LoggerFactory.getLogger(OcrService.class);
    private final String tessdataPath;

    public OcrService(@Value("${app.ocr.tessdata-path}") String tessdataPath) {
        this.tessdataPath = tessdataPath;
    }

    public String extractText(Path filePath, String fileType) throws IOException, TesseractException {
        if ("application/pdf".equalsIgnoreCase(fileType)
                || filePath.getFileName().toString().toLowerCase().endsWith(".pdf")) {
            return extractPdfText(filePath);
        }

        BufferedImage image = ImageIO.read(filePath.toFile());
        if (image == null) {
            throw new IOException("The uploaded file is not a supported image or PDF.");
        }
        return createTesseract().doOCR(image).trim();
    }

    private String extractPdfText(Path filePath) throws IOException, TesseractException {
        try (PDDocument pdf = Loader.loadPDF(filePath.toFile())) {
            String embeddedText = new PDFTextStripper().getText(pdf);
            log.info("[OCR RAW TEXT] {}", embeddedText);
            if (hasSufficientEmbeddedText(embeddedText)) {
                return embeddedText.trim();
            }

            log.info("Embedded PDF text is insufficient; falling back to Tesseract.");
            StringBuilder extractedText = new StringBuilder();
            PDFRenderer renderer = new PDFRenderer(pdf);
            for (int page = 0; page < pdf.getNumberOfPages(); page++) {
                BufferedImage pageImage = renderer.renderImageWithDPI(page, 300, ImageType.RGB);
                String pageText = createTesseract().doOCR(pageImage).trim();
                if (!pageText.isEmpty()) {
                    if (!extractedText.isEmpty()) {
                        extractedText.append(System.lineSeparator());
                    }
                    extractedText.append(pageText);
                }
            }
            log.info("[OCR RAW TEXT] {}", extractedText);
            return extractedText.toString();
        }
    }

    private boolean hasSufficientEmbeddedText(String text) {
        String trimmed = text == null ? "" : text.trim();
        long alphanumericCharacters = trimmed.chars().filter(Character::isLetterOrDigit).count();
        return trimmed.length() >= 30 && alphanumericCharacters >= 15;
    }

    private ITesseract createTesseract() {
        ITesseract tesseract = new Tesseract();
        tesseract.setDatapath(tessdataPath);
        tesseract.setLanguage("eng");
        return tesseract;
    }
}
