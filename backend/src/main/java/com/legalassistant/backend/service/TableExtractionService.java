package com.legalassistant.backend.service;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import technology.tabula.*;
import technology.tabula.extractors.SpreadsheetExtractionAlgorithm;

import java.io.InputStream;
import java.util.List;

@Service
public class TableExtractionService {

    public String extractTablesAsMarkdown(MultipartFile file) {
        String filename = file.getOriginalFilename();
        if (filename == null) return "";

        long start = System.currentTimeMillis();
        String result = "";
        try (InputStream is = file.getInputStream()) {
            if (filename.endsWith(".docx")) {
                result = extractFromDocx(is);
            } else if (filename.endsWith(".pdf")) {
                result = extractFromPdf(is);
            }
        } catch (Exception e) {
            System.err.println("[TableExtraction] Failed: " + e.getMessage());
        }
        
        if (!result.isBlank()) {
            System.out.println("[TableExtraction] Completed for " + filename + " in " + (System.currentTimeMillis() - start) + "ms");
        }
        return result;
    }

    private String extractFromDocx(InputStream is) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (XWPFDocument doc = new XWPFDocument(is)) {
            List<XWPFTable> tables = doc.getTables();
            
            for (int i = 0; i < tables.size(); i++) {
                sb.append("\n### Table ").append(i + 1).append("\n");
                XWPFTable table = tables.get(i);
                for (XWPFTableRow row : table.getRows()) {
                    sb.append("| ");
                    for (XWPFTableCell cell : row.getTableCells()) {
                        sb.append(cell.getText().replace("|", "\\|")).append(" | ");
                    }
                    sb.append("\n");
                    // Add header separator if it's the first row
                    if (row == table.getRow(0)) {
                        sb.append("| ");
                        for (int j = 0; j < row.getTableCells().size(); j++) {
                            sb.append("--- | ");
                        }
                        sb.append("\n");
                    }
                }
            }
        }
        return sb.toString();
    }

    @SuppressWarnings("rawtypes")
    private String extractFromPdf(InputStream is) throws Exception {
        StringBuilder sb = new StringBuilder();
        byte[] bytes = is.readAllBytes();
        try (PDDocument document = Loader.loadPDF(bytes);
             ObjectExtractor oe = new ObjectExtractor(document)) {
            
            SpreadsheetExtractionAlgorithm sea = new SpreadsheetExtractionAlgorithm();
            
            PageIterator pi = oe.extract();
            int totalTableCount = 0;
            while (pi.hasNext()) {
                Page page = pi.next();
                List<Table> tables = sea.extract(page);
                for (Table table : tables) {
                    totalTableCount++;
                    sb.append("\n### Table ").append(totalTableCount).append("\n");
                    
                    List<List<RectangularTextContainer>> rows = table.getRows();
                    for (int i = 0; i < rows.size(); i++) {
                        List<RectangularTextContainer> row = rows.get(i);
                        sb.append("| ");
                        for (RectangularTextContainer cell : row) {
                            String text = cell.getText().replace("|", "\\|").replace("\r", " ").replace("\n", " ").trim();
                            sb.append(text).append(" | ");
                        }
                        sb.append("\n");
                        
                        // Header separator after the first row
                        if (i == 0) {
                            sb.append("| ");
                            for (int j = 0; j < row.size(); j++) {
                                sb.append("--- | ");
                            }
                            sb.append("\n");
                        }
                    }
                }
            }
        }
        return sb.toString();
    }
}
