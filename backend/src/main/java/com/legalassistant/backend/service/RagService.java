package com.legalassistant.backend.service;

import com.legalassistant.backend.entity.RagDocument;
import com.legalassistant.backend.repository.RagDocumentRepository;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.reader.tika.TikaDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * RagService — handles the two core RAG operations:
 *
 * 1. INGESTION: file → text extraction → chunking → embedding → database
 * 2. RETRIEVAL: user query → embedding → cosine search → context string
 */
@Service
public class RagService {

    private static final int CHUNK_SIZE = 500;
    private static final int CHUNK_OVERLAP = 100;
    private static final int DEFAULT_TOP_K = 3;

    private static final int EMBEDDING_CACHE_SIZE = 100;
    private final Map<String, float[]> embeddingCache = Collections.synchronizedMap(
            new LinkedHashMap<String, float[]>(EMBEDDING_CACHE_SIZE, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, float[]> eldest) {
                    return size() > EMBEDDING_CACHE_SIZE;
                }
            }
    );
    
    private final Map<String, String> contextCache = Collections.synchronizedMap(
            new LinkedHashMap<String, String>(EMBEDDING_CACHE_SIZE, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
                    return size() > EMBEDDING_CACHE_SIZE;
                }
            }
    );

    public static final Map<String, Integer> ingestionProgress = new ConcurrentHashMap<>();

    @Autowired
    private RagDocumentRepository ragDocumentRepository;

    @Autowired
    private EmbeddingModel embeddingModel;

    @Autowired
    private TableExtractionService tableExtractionService;

    @Autowired
    private OcrService ocrService;

    @jakarta.annotation.PostConstruct
    public void init() {
        try {
            ragDocumentRepository.createHnswIndex();
            System.out.println("[RagService] Ensured HNSW index exists.");
        } catch (Exception e) {
            System.err.println("[RagService] Index warning: " + e.getMessage());
        }
    }

    /**
     * Extracts full content from a file without starting ingestion.
     * Useful for showing a quick summary to the user.
     */
    public String extractContent(MultipartFile file) throws Exception {
        String originalFilename = file.getOriginalFilename() != null ? file.getOriginalFilename() : "unknown";
        List<Document> allDocs = new ArrayList<>();

        // Parallel extraction logic (reused from our previous optimization)
        java.util.concurrent.CompletableFuture<String> tableFuture = java.util.concurrent.CompletableFuture.supplyAsync(() -> 
                tableExtractionService.extractTablesAsMarkdown(file));
        
        java.util.concurrent.CompletableFuture<List<Document>> tikaFuture = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            try {
                ByteArrayResource resource = new ByteArrayResource(file.getBytes()) {
                    @Override
                    public String getFilename() { return originalFilename; }
                };
                return new TikaDocumentReader(resource).get();
            } catch (Exception e) {
                return Collections.emptyList();
            }
        });

        String tableMarkdown = tableFuture.join();
        List<Document> rawDocs = tikaFuture.join();
        
        if (!tableMarkdown.isBlank()) {
            allDocs.add(new Document(tableMarkdown, Map.of("type", "table", "source", originalFilename)));
        }

        if (rawDocs.isEmpty() || (rawDocs.size() == 1 && rawDocs.get(0).getText().trim().length() < 20)) {
            String ocrText = ocrService.extractText(file);
            if (!ocrText.isBlank()) {
                allDocs.add(new Document(ocrText, Map.of("type", "ocr", "source", originalFilename)));
            }
        } else {
            allDocs.addAll(rawDocs);
        }

        return allDocs.stream().map(Document::getText).collect(Collectors.joining("\n\n"));
    }

    /**
     * Ingests pre-extracted content asynchronously.
     */
    public void ingestContentAsync(String content, String filename, Long sessionId) {
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            try {
                System.out.println("[RagService] Starting background ingestion for " + filename);
                List<Document> docs = List.of(new Document(content, Map.of("source", filename)));
                
                TokenTextSplitter splitter = new TokenTextSplitter(CHUNK_SIZE, CHUNK_OVERLAP, 5, 10000, true);
                List<Document> chunks = splitter.apply(docs);
                
                ingestChunks(chunks, filename, sessionId);
            } catch (Exception e) {
                System.err.println("[RagService] Background ingestion failed for " + filename + ": " + e.getMessage());
            }
        });
    }

    private void ingestChunks(List<Document> chunks, String filename, Long sessionId) {
        int totalChunks = chunks.size();
        ingestionProgress.put(filename, 0);
        AtomicInteger processedChunks = new AtomicInteger(0);

        int nThreads = Math.min(Runtime.getRuntime().availableProcessors(), 8);
        java.util.concurrent.ExecutorService executor = java.util.concurrent.Executors.newFixedThreadPool(nThreads);
        
        try {
            List<java.util.concurrent.CompletableFuture<RagDocument>> futures = chunks.stream().map(chunk -> 
                java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                    String chunkText = chunk.getText();
                    if (chunkText == null || chunkText.isBlank()) return null;

                    try {
                        float[] embedding = embeddingModel.embed(chunkText);
                        RagDocument ragDoc = new RagDocument();
                        ragDoc.setContent(chunkText);
                        ragDoc.setSourceFilename(filename);
                        ragDoc.setSessionId(sessionId);
                        ragDoc.setMetadata(chunk.getMetadata().toString());
                        ragDoc.setEmbedding(embedding);

                        int done = processedChunks.incrementAndGet();
                        ingestionProgress.put(filename, (int) ((done * 100.0) / totalChunks));
                        return ragDoc;
                    } catch (Exception e) {
                        return null;
                    }
                }, executor)
            ).toList();

            List<RagDocument> ragDocs = futures.stream()
                    .map(java.util.concurrent.CompletableFuture::join)
                    .filter(Objects::nonNull)
                    .toList();

            ragDocumentRepository.saveAll(ragDocs);
            System.out.println("[RagService] Background ingestion completed for " + filename);
        } finally {
            executor.shutdown();
            ingestionProgress.remove(filename);
        }
    }

    @Transactional
    public int ingestDocument(MultipartFile file) throws Exception {
        String content = extractContent(file);
        String filename = file.getOriginalFilename() != null ? file.getOriginalFilename() : "unknown";
        
        TokenTextSplitter splitter = new TokenTextSplitter(CHUNK_SIZE, CHUNK_OVERLAP, 5, 10000, true);
        List<Document> chunks = splitter.apply(List.of(new Document(content, Map.of("source", filename))));
        
        ingestChunks(chunks, filename, null);
        return chunks.size();
    }


    private Boolean hasDocumentsCached = null;

    /**
     * Retrieve context for a specific session. Includes both global and session-specific documents.
     */
    public String retrieveContext(String query, int topK, Long sessionId) {
        try {
            if (hasDocumentsCached == null || !hasDocumentsCached) {
                long count = ragDocumentRepository.count();
                hasDocumentsCached = count > 0;
                if (!hasDocumentsCached) return "";
            }

            float[] queryEmbedding;
            String cacheKey = (sessionId == null ? "global" : "session_" + sessionId) + ":" + query.trim().toLowerCase();
            
            if (contextCache.containsKey(cacheKey)) {
                return contextCache.get(cacheKey);
            }

            if (embeddingCache.containsKey(query.trim().toLowerCase())) {
                queryEmbedding = embeddingCache.get(query.trim().toLowerCase());
            } else {
                queryEmbedding = embeddingModel.embed(query);
                embeddingCache.put(query.trim().toLowerCase(), queryEmbedding);
            }

            String pgVectorLiteral = toPgVectorLiteral(queryEmbedding);
            
            // Search with sessionId filter (Global + Session)
            List<Object[]> rows = ragDocumentRepository.findTopKBySimilarity(pgVectorLiteral, topK, sessionId);

            if (rows.isEmpty()) return "";

            StringBuilder ctx = new StringBuilder();
            for (int i = 0; i < rows.size(); i++) {
                Object[] row = rows.get(i);
                String content = (String) row[1];
                String source = (String) row[3];
                Long rowSessionId = (Long) row[5];
                
                String label = (rowSessionId == null) ? "Knowledge Base" : "User Uploaded";
                ctx.append("--- Source [").append(label).append("]: ").append(source).append(" ---\n");
                ctx.append(content).append("\n\n");
            }

            String finalContext = ctx.toString().trim();
            if (finalContext.length() > 2000) { 
                finalContext = finalContext.substring(0, 2000) + "...";
            }
            
            contextCache.put(cacheKey, finalContext);
            return finalContext;
        } catch (Exception e) {
            System.err.println("[RagService] Retrieval failed: " + e.getMessage());
            return "";
        }
    }

    public String retrieveContext(String query) {
        return retrieveContext(query, DEFAULT_TOP_K, null);
    }
    
    public String retrieveContext(String query, Long sessionId) {
        return retrieveContext(query, DEFAULT_TOP_K, sessionId);
    }

    private String toPgVectorLiteral(float[] embedding) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < embedding.length; i++) {
            sb.append(embedding[i]);
            if (i < embedding.length - 1) sb.append(",");
        }
        sb.append("]");
        return sb.toString();
    }

    public List<String> listDocuments() {
        return ragDocumentRepository.findDistinctSourceFilenames();
    }

    @Transactional
    public void deleteDocument(String filename) {
        ragDocumentRepository.deleteBySourceFilename(filename);
    }

    public List<String> getDocumentContent(String filename) {
        return ragDocumentRepository.findBySourceFilename(filename)
                .stream()
                .map(RagDocument::getContent)
                .toList();
    }
}