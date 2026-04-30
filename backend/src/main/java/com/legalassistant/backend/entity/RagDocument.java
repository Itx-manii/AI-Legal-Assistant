package com.legalassistant.backend.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "rag_documents")
public class RagDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(columnDefinition = "uuid")
    private UUID id;

    @Column(columnDefinition = "TEXT", nullable = false)
    private String content;

    /**
     * Stores document metadata as a JSON string:
     * e.g. {"source": "filename.pdf", "chunkIndex": 0, "totalChunks": 5}
     */
    @Column(columnDefinition = "TEXT")
    private String metadata;

    /**
     * Original filename — used for display in the UI.
     */
    @Column(name = "source_filename")
    private String sourceFilename;

    /**
     * Optional: Links a document to a specific chat session.
     * If NULL, it's a global knowledge document (Admin upload).
     */
    @Column(name = "session_id")
    private Long sessionId;

    /**
     * 768-dimensional embedding vector from nomic-embed-text.
     * Stored as a native PostgreSQL vector column via pgvector.
     * We use float[] here; the actual DB column is "vector(768)".
     */
    @Column(name = "embedding", columnDefinition = "vector(768)")
    @JdbcTypeCode(SqlTypes.VECTOR)
    private float[] embedding;

    @Column(name = "created_at")
    private LocalDateTime createdAt;

    public RagDocument() {
        this.createdAt = LocalDateTime.now();
    }

    // ── Getters & Setters ──────────────────────────────────────────────────────

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public String getContent() {
        return content;
    }

    public void setContent(String content) {
        this.content = content;
    }

    public String getMetadata() {
        return metadata;
    }

    public void setMetadata(String metadata) {
        this.metadata = metadata;
    }

    public String getSourceFilename() {
        return sourceFilename;
    }

    public void setSourceFilename(String sourceFilename) {
        this.sourceFilename = sourceFilename;
    }

    public Long getSessionId() {
        return sessionId;
    }

    public void setSessionId(Long sessionId) {
        this.sessionId = sessionId;
    }

    public float[] getEmbedding() {
        return embedding;
    }

    public void setEmbedding(float[] embedding) {
        this.embedding = embedding;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }
}
