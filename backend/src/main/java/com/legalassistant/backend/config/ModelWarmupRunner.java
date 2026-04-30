package com.legalassistant.backend.config;

import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Configuration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * ModelWarmupRunner — Ensures both Embedding and Chat models are loaded into 
 * Ollama's memory (VRAM/RAM) as soon as the application starts.
 * This eliminates the 10-20 second "cold start" delay for the first user request.
 */
@Configuration
public class ModelWarmupRunner implements CommandLineRunner {

    private static final Logger logger = LoggerFactory.getLogger(ModelWarmupRunner.class);

    @Autowired
    private OllamaChatModel chatModel;

    @Autowired
    private EmbeddingModel embeddingModel;

    @Override
    public void run(String... args) {
        // Run in a separate thread so it doesn't block the main application startup
        new Thread(() -> {
            logger.info("Warming up Ollama models (preloading into memory)...");
            
            try {
                long start = System.currentTimeMillis();
                
                // 1. Warm up Embedding Model
                logger.info("Preloading Embedding model (nomic-embed-text)...");
                embeddingModel.embed("warmup");
                
                // 2. Warm up Chat Model
                logger.info("Preloading Chat model (llama3)...");
                chatModel.call(new Prompt("warmup"));
                
                long duration = (System.currentTimeMillis() - start) / 1000;
                logger.info("Ollama models warmed up successfully in {} seconds. User requests will be fast now.", duration);
                
            } catch (Exception e) {
                logger.warn("Model warmup failed or skipped: {}. (Ollama might not be running)", e.getMessage());
            }
        }, "model-warmup").start();
    }
}
