package com.legalassistant.backend.service;

import net.sourceforge.tess4j.Tesseract;
import net.sourceforge.tess4j.TesseractException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;

@Service
public class OcrService {

    @Value("${ocr.tessdata.path:C:/Program Files/Tesseract-OCR/tessdata}")
    private String tessdataPath;

    public String extractText(MultipartFile file) {
        String filename = file.getOriginalFilename();
        if (filename == null) return "";

        try {
            Tesseract tesseract = new Tesseract();
            tesseract.setDatapath(tessdataPath);
            
            // Pakistani legal documents are usually in English, but might have Urdu.
            // Default to English for now.
            tesseract.setLanguage("eng");

            File tempFile = Files.createTempFile("ocr_", filename).toFile();
            try (FileOutputStream fos = new FileOutputStream(tempFile)) {
                fos.write(file.getBytes());
            }

            String result = tesseract.doOCR(tempFile);
            tempFile.delete();
            return result;
        } catch (Exception e) {
            System.err.println("[OCR] Failed for " + filename + ": " + e.getMessage());
            return "";
        }
    }
    
    public String extractTextFromImage(BufferedImage image) {
        try {
            Tesseract tesseract = new Tesseract();
            tesseract.setDatapath(tessdataPath);
            tesseract.setLanguage("eng");
            return tesseract.doOCR(image);
        } catch (TesseractException e) {
            System.err.println("[OCR] Image OCR Failed: " + e.getMessage());
            return "";
        }
    }
}
