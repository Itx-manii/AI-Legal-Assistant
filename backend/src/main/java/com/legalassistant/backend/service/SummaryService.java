package com.legalassistant.backend.service;

import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class SummaryService {

    @Autowired
    private OllamaChatModel chatModel;

    @Autowired
    private RagService ragService;

    public String generateSummary(String filename, String type) {
        // 1. Get all chunks for the document
        List<String> contents = ragService.getDocumentContent(filename);
        if (contents.isEmpty()) {
            return "No content found for document: " + filename;
        }

        String combinedText = String.join("\n", contents);
        return generateSummaryForText(combinedText, type);
    }

    /**
     * Summarizes raw text directly.
     */
    public String generateSummaryForText(String text, String type) {
        if (text == null || text.isBlank()) return "No text provided for analysis.";

        // 1. Map phase: Collect all chunks first
        List<String> textChunks = new ArrayList<>();
        StringBuilder currentChunkBuilder = new StringBuilder();
        int tokenEstimate = 0;

        String[] lines = text.split("\n");
        for (String line : lines) {
            currentChunkBuilder.append(line).append("\n");
            tokenEstimate += line.length() / 4;

            // Increase limit slightly to 4500 to handle larger context windows
            if (tokenEstimate > 4500) {
                textChunks.add(currentChunkBuilder.toString());
                currentChunkBuilder.setLength(0);
                tokenEstimate = 0;
            }
        }

        if (currentChunkBuilder.length() > 0) {
            textChunks.add(currentChunkBuilder.toString());
        }

        if (textChunks.isEmpty()) return "No text to summarize.";
        
        // If only one chunk, just summarize it directly with the requested type
        if (textChunks.size() == 1) {
            return summarizeText(textChunks.get(0), type);
        }

        // 2. Parallel processing for multiple chunks
        System.out.println("[SummaryService] Summarizing " + textChunks.size() + " chunks in parallel...");
        long start = System.currentTimeMillis();
        
        List<java.util.concurrent.CompletableFuture<String>> futures = textChunks.stream()
                .map(chunkText -> java.util.concurrent.CompletableFuture.supplyAsync(() -> 
                        summarizeText(chunkText, "intermediate")))
                .toList();

        List<String> partialSummaries = futures.stream()
                .map(java.util.concurrent.CompletableFuture::join)
                .toList();

        System.out.println("[SummaryService] Map phase completed in " + (System.currentTimeMillis() - start) + "ms");

        // 3. Final reduction
        String combinedSummaries = String.join("\n", partialSummaries);
        return summarizeText(combinedSummaries, type);
    }

    private String summarizeText(String text, String type) {
        String systemPrompt = "You are a professional legal assistant. Your task is to summarize the provided legal text. " +
                             "CRITICAL: Start the summary IMMEDIATELY. Do NOT include any introductions, greetings, apologies, or disclaimers like 'Sorry' or 'I can only provide...'. " +
                             "It is already confirmed that this text is legal and related to Pakistan law. Just summarize the content directly.";
        
        switch (type.toLowerCase()) {
            case "short":
                systemPrompt += " Provide a concise but informative overview (around 4-6 sentences) that clearly explains the main legal purpose of the document, the key parties involved, and the most critical clauses or dates.";
                break;
            case "detailed":
                systemPrompt += " Provide a detailed summary covering all key legal points, sections, and obligations.";
                break;
            case "bullets":
                systemPrompt += " Provide a summary as a list of key bullet points.";
                break;
            case "intermediate":
                systemPrompt += " Provide a concise summary of this section to be used for a final document summary.";
                break;
            default:
                systemPrompt += " Provide a balanced summary.";
        }

        SystemMessage systemMessage = new SystemMessage(systemPrompt);
        UserMessage userMessage = new UserMessage("Text to summarize:\n\n" + text);
        Prompt prompt = new Prompt(List.of(systemMessage, userMessage));

        try {
            return chatModel.call(prompt).getResult().getOutput().getContent();
        } catch (Exception e) {
            return "Error during summarization: " + e.getMessage();
        }
    }
}
