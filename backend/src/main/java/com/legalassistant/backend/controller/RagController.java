package com.legalassistant.backend.controller;

import com.legalassistant.backend.service.RagService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * REST controller for the RAG document management API.
 *
 *  POST   /api/rag/upload              – Upload and ingest a document (PDF/DOCX/TXT)
 *  GET    /api/rag/documents           – List all ingested document filenames
 *  DELETE /api/rag/documents/{filename} – Delete all chunks of a specific document
 */
@RestController
@RequestMapping("/api/rag")
public class RagController {

    @Autowired
    private RagService ragService;

    @Autowired
    private com.legalassistant.backend.service.SummaryService summaryService;

    /**
     * Upload and ingest a legal document into the vector store.
     * Accepts PDF, DOCX, or TXT files via multipart/form-data.
     */
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> uploadDocument(@RequestParam("file") MultipartFile file) {
        if (file.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "File is empty"));
        }

        String rawFilename = file.getOriginalFilename();
        
        // Sanitize filename: Strip path and handle nulls
        String filename = "unknown_document";
        if (rawFilename != null && !rawFilename.isEmpty()) {
            // Get the last part of the path (handles both / and \)
            filename = rawFilename.substring(Math.max(rawFilename.lastIndexOf('/'), rawFilename.lastIndexOf('\\')) + 1);
        }

        System.out.println("[RagController] Received upload for: " + filename +
                " (" + file.getSize() + " bytes)");

        try {
            int chunks = ragService.ingestDocument(file);
            Map<String, Object> response = new HashMap<>();
            response.put("message", "Document ingested successfully");
            response.put("filename", filename);
            response.put("chunks", chunks);
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            System.err.println("[RagController] Ingestion failed: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Ingestion failed: " + e.getMessage()));
        }
    }

    /**
     * Returns a list of all document filenames that have been ingested.
     */
    @GetMapping("/documents")
    public ResponseEntity<?> listDocuments() {
        try {
            List<String> filenames = ragService.listDocuments();
            return ResponseEntity.ok(filenames);
        } catch (Exception e) {
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Failed to list documents: " + e.getMessage()));
        }
    }

    /**
     * Get the real-time AI embedding processing progress of a document.
     */
    @GetMapping("/progress")
    public ResponseEntity<?> getProgress(@RequestParam String filename) {
        System.out.println("[RagController] getProgress requested for: '" + filename + "'");
        int progress = RagService.ingestionProgress.getOrDefault(filename, 0);
        return ResponseEntity.ok(Map.of("progress", progress));
    }

    /**
     * Deletes all vector chunks associated with the given filename.
     * The filename is passed as a path variable (URL-encoded).
     */
    @DeleteMapping("/documents/{filename}")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> deleteDocument(@PathVariable String filename) {
        try {
            ragService.deleteDocument(filename);
            return ResponseEntity.ok(Map.of("message", "Document deleted: " + filename));
        } catch (Exception e) {
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Delete failed: " + e.getMessage()));
        }
    }

    /**
     * Generate a summary for an ingested document.
     * type can be 'short', 'detailed', or 'bullets'.
     */
    @GetMapping("/summarize")
    public ResponseEntity<?> summarizeDocument(@RequestParam String filename, @RequestParam(defaultValue = "short") String type) {
        try {
            String summary = summaryService.generateSummary(filename, type);
            return ResponseEntity.ok(Map.of("summary", summary, "filename", filename, "type", type));
        } catch (Exception e) {
            return ResponseEntity.internalServerError()
                    .body(Map.of("error", "Summarization failed: " + e.getMessage()));
        }
    }
}
