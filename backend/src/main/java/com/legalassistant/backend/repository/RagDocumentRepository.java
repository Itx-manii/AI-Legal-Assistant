package com.legalassistant.backend.repository;

import com.legalassistant.backend.entity.RagDocument;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Repository
public interface RagDocumentRepository extends JpaRepository<RagDocument, UUID> {

    /**
     * Search across ALL documents (Global + Current Session).
     */
    @Query(value = """
            SELECT id, content, metadata, source_filename, created_at, session_id,
                   1 - (embedding <=> CAST(:queryEmbedding AS vector)) AS similarity
            FROM rag_documents
            WHERE session_id IS NULL OR session_id = :sessionId
            ORDER BY embedding <=> CAST(:queryEmbedding AS vector)
            LIMIT :topK
            """, nativeQuery = true)
    List<Object[]> findTopKBySimilarity(
            @Param("queryEmbedding") String queryEmbedding,
            @Param("topK") int topK,
            @Param("sessionId") Long sessionId);

    /**
     * Legacy method for global-only search (if needed, but findTopKBySimilarity with null sessionId works too).
     */
    @Query(value = """
            SELECT id, content, metadata, source_filename, created_at, session_id,
                   1 - (embedding <=> CAST(:queryEmbedding AS vector)) AS similarity
            FROM rag_documents
            WHERE session_id IS NULL
            ORDER BY embedding <=> CAST(:queryEmbedding AS vector)
            LIMIT :topK
            """, nativeQuery = true)
    List<Object[]> findTopKGlobalBySimilarity(
            @Param("queryEmbedding") String queryEmbedding,
            @Param("topK") int topK);

    /**
     * Delete all chunks that were ingested from a specific source file.
     */
    void deleteBySourceFilename(String sourceFilename);

    /**
     * Delete all chunks for a specific session.
     */
    void deleteBySessionId(Long sessionId);

    /**
     * Find all chunks for a specific source file.
     */
    List<RagDocument> findBySourceFilename(String sourceFilename);

    /**
     * List distinct uploaded filenames (for the UI document list).
     */
    @Query("SELECT DISTINCT r.sourceFilename FROM RagDocument r WHERE r.sessionId IS NULL ORDER BY r.sourceFilename")
    List<String> findDistinctSourceFilenames();

    /**
     * Create HNSW index for fast similarity search.
     */
    @org.springframework.data.jpa.repository.Modifying
    @Transactional
    @Query(value = "CREATE INDEX IF NOT EXISTS rag_documents_embedding_idx ON rag_documents USING hnsw (embedding vector_cosine_ops)", nativeQuery = true)
    void createHnswIndex();
}
