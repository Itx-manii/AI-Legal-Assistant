package com.legalassistant.backend.controller;

import com.legalassistant.backend.dto.ChatMessageDTO;
import com.legalassistant.backend.dto.ChatSessionDTO;
import com.legalassistant.backend.entity.ChatMessage;
import com.legalassistant.backend.entity.ChatSession;
import com.legalassistant.backend.entity.User;
import com.legalassistant.backend.repository.ChatMessageRepository;
import com.legalassistant.backend.repository.ChatSessionRepository;
import com.legalassistant.backend.repository.UserRepository;
import com.legalassistant.backend.service.RagService;
import com.legalassistant.backend.service.PdfService;
import com.legalassistant.backend.service.SummaryService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;

import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.MediaType;
import reactor.core.publisher.Flux;
import org.springframework.http.codec.ServerSentEvent;
import java.util.Map;
import java.util.HashMap;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.stream.Collectors;
import java.time.ZoneOffset;
import java.time.OffsetDateTime;
import java.time.LocalDateTime;
import java.util.ArrayList;

@RestController
@RequestMapping("/api/chat")
public class ChatController {

    @Autowired
    ChatSessionRepository sessionRepository;

    @Autowired
    ChatMessageRepository messageRepository;

    @Autowired
    UserRepository userRepository;

    @Autowired
    private OllamaChatModel chatModel;

    @Autowired
    private RagService ragService;

    @Autowired
    private PdfService pdfService;

    @Autowired
    private SummaryService summaryService;


    @PostMapping("/save")
    @Transactional
    public ResponseEntity<?> saveChatSession(@RequestBody ChatSessionDTO sessionDTO) {
        System.out.println("[ChatController] saveChatSession called for session ID: " + sessionDTO.getId());
        try {
            Authentication auth = SecurityContextHolder.getContext()
                    .getAuthentication();
            if (auth == null || !auth.isAuthenticated()) {
                return ResponseEntity.status(401).body("Error: Unauthorized.");
            }
            String username = auth.getName();
            System.out.println("[ChatController] Current user from security context: " + username);

            User user = userRepository.findByUsername(username)
                    .orElseThrow(() -> new RuntimeException("Error: User not found."));

            ChatSession session;
            if (sessionDTO.getId() != null) {
                session = sessionRepository.findById(sessionDTO.getId())
                        .orElseThrow(() -> new RuntimeException("Session not found with ID: " + sessionDTO.getId()));

                // Security Check: Verify user owns the session they are updating
                if (session.getUser() != null && !session.getUser().getUsername().equals(username)) {
                    return ResponseEntity.status(403).body("Error: Unauthorized to update this session.");
                }

                System.out.println("[ChatController] Found existing session: " + session.getId());
            } else {
                session = new ChatSession();
                System.out.println("[ChatController] Creating new session");
                session.setUser(user);
            }

            session.setTitle(sessionDTO.getTitle());
            session.setMode(sessionDTO.getMode());

            if (session.getCreatedAt() == null) {
                session.setCreatedAt(LocalDateTime.now());
            }

            if (sessionDTO.getMessages() != null) {
                System.out.println("[ChatController] Syncing " + sessionDTO.getMessages().size() + " messages");

                // JPA Sync: Clear and re-populate the collection.
                // orphanRemoval = true and CascadeType.ALL handle the DB updates correctly.
                session.getMessages().clear();

                List<ChatMessage> newMessages = sessionDTO.getMessages().stream().map(mDTO -> {
                    ChatMessage msg = new ChatMessage();
                    msg.setContent(mDTO.getContent());
                    msg.setRole(mDTO.getRole());
                    msg.setMode(mDTO.getMode());
                    if (mDTO.getTimestamp() != null) {
                        msg.setTimestamp(mDTO.getTimestamp().toLocalDateTime());
                    } else {
                        msg.setTimestamp(LocalDateTime.now());
                    }
                    msg.setRagUsed(mDTO.getRagUsed());
                    msg.setChatSession(session);
                    return msg;
                }).collect(Collectors.toList());

                session.getMessages().addAll(newMessages);
                System.out.println("[ChatController] Messages synchronized in session object");
            }

            final ChatSession savedSession = sessionRepository.save(session);
            System.out.println("[ChatController] Session and messages saved with ID: " + savedSession.getId());

            Map<String, Long> response = new HashMap<>();
            response.put("id", savedSession.getId());
            return ResponseEntity.ok(response);
        } catch (Exception e) {
            System.err.println("[ChatController] Error saving session: " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.internalServerError().body("Error saving chat: " + e.getMessage());
        }
    }

    @GetMapping("/history")
    public ResponseEntity<?> getChatHistory() {
        try {
            String username = SecurityContextHolder.getContext().getAuthentication().getName();
            User user = userRepository.findByUsername(username)
                    .orElseThrow(() -> new RuntimeException("Error: User not found."));

            Pageable pageable = PageRequest.of(0, 50);
            List<ChatSession> sessions = sessionRepository.findByUserOrderByCreatedAtDesc(user, pageable);
            List<ChatSessionDTO> sessionDTOs = sessions.stream()
                    .map(s -> {
                        LocalDateTime createdAt = s.getCreatedAt();
                        OffsetDateTime offsetCreatedAt = (createdAt != null) ? createdAt.atOffset(ZoneOffset.UTC)
                                : OffsetDateTime.now(ZoneOffset.UTC);
                        return new ChatSessionDTO(s.getId(), s.getTitle(), s.getMode(), offsetCreatedAt);
                    })
                    .collect(Collectors.toList());

            return ResponseEntity.ok(sessionDTOs);
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Error fetching history: " + e.getMessage());
        }
    }

    @GetMapping("/session/{id}")
    public ResponseEntity<?> getChatSession(@PathVariable Long id) {
        System.out.println("[ChatController] getChatSession called for ID: " + id);
        try {
            String username = SecurityContextHolder.getContext().getAuthentication().getName();
            ChatSession session = sessionRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("Error: Session not found."));

            // Security Check: Verify user owns the session
            if (!session.getUser().getUsername().equals(username)) {
                return ResponseEntity.status(403).body("Error: Unauthorized to access this session.");
            }

            LocalDateTime createdAt = session.getCreatedAt();
            OffsetDateTime offsetCreatedAt = (createdAt != null) ? createdAt.atOffset(ZoneOffset.UTC)
                    : OffsetDateTime.now(ZoneOffset.UTC);

            ChatSessionDTO dto = new ChatSessionDTO(session.getId(), session.getTitle(), session.getMode(),
                    offsetCreatedAt);

            List<ChatMessage> messages = session.getMessages();
            List<ChatMessageDTO> messageDTOs = (messages != null ? messages : new ArrayList<ChatMessage>()).stream()
                    .map(m -> {
                        LocalDateTime timestamp = m.getTimestamp();
                        OffsetDateTime offsetTimestamp = (timestamp != null) ? timestamp.atOffset(ZoneOffset.UTC)
                                : OffsetDateTime.now(ZoneOffset.UTC);
                        return new ChatMessageDTO(m.getId(), m.getContent(), m.getRole(), m.getMode(), offsetTimestamp, m.getRagUsed());
                    })
                    .collect(Collectors.toList());
            dto.setMessages(messageDTOs);

            return ResponseEntity.ok(dto);
        } catch (Exception e) {
            System.err.println("[ChatController] Error fetching session: " + e.getMessage());
            return ResponseEntity.internalServerError().body("Error fetching session: " + e.getMessage());
        }
    }

    @GetMapping("/session/{id}/download")
    public ResponseEntity<byte[]> downloadChatPdf(@PathVariable Long id) {
        System.out.println("[ChatController] downloadChatPdf called for session ID: " + id);
        try {
            String username = SecurityContextHolder.getContext().getAuthentication().getName();
            ChatSession session = sessionRepository.findById(id)
                    .orElseThrow(() -> new RuntimeException("Error: Session not found."));

            // Security Check: Verify user owns the session
            if (!session.getUser().getUsername().equals(username)) {
                return ResponseEntity.status(403).build();
            }

            byte[] pdfBytes = pdfService.generateChatHistoryPdf(session);

            String filename = "Chat_History_" + id + ".pdf";
            return ResponseEntity.ok()
                    .header("Content-Disposition", "attachment; filename=\"" + filename + "\"")
                    .contentType(MediaType.APPLICATION_PDF)
                    .body(pdfBytes);
        } catch (Exception e) {
            System.err.println("[ChatController] Error generating PDF for session " + id + ": " + e.getMessage());
            e.printStackTrace();
            return ResponseEntity.internalServerError().build();
        }
    }

    @DeleteMapping("/session/{id}")
    @Transactional
    public ResponseEntity<?> deleteChatSession(@PathVariable Long id) {
        String username = SecurityContextHolder.getContext().getAuthentication().getName();
        ChatSession session = sessionRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Error: Session not found."));

        if (!session.getUser().getUsername().equals(username)) {
            return ResponseEntity.status(403).body("Unauthorized to delete this session");
        }

        sessionRepository.delete(session);
        return ResponseEntity.ok("Chat session deleted!");
    }

    /**
     * Upload a file specifically for a chat session.
     * This file will be used as context ONLY for this session.
     */
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<?> uploadChatFile(@RequestParam("file") org.springframework.web.multipart.MultipartFile file, 
                                          @RequestParam("sessionId") Long sessionId) {
        String filename = file.getOriginalFilename();
        System.out.println("[ChatController] Chat file upload for session: " + sessionId + " (File: " + filename + ")");
        try {
            // 1. Quick Extraction
            String fullContent = ragService.extractContent(file);
            
            // 2. Background Ingestion (Embedding & Saving)
            // This runs in the background so the user doesn't have to wait for vector indexing
            ragService.ingestContentAsync(fullContent, filename, sessionId);
            
            // 3. Generate Summary (This is the "Analysis" the user sees)
            String summary = summaryService.generateSummaryForText(fullContent, "short");
            
            return ResponseEntity.ok(Map.of(
                "message", "File analyzed and added to session. Knowledge base is being optimized in the background.",
                "summary", summary,
                "filename", filename != null ? filename : "document"
            ));
        } catch (Exception e) {
            System.err.println("[ChatController] Upload/Analysis failed: " + e.getMessage());
            return ResponseEntity.internalServerError().body("Analysis failed: " + e.getMessage());
        }
    }

    @PostMapping(value = "/generate", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<String> generateResponse(@RequestBody Map<String, String> payload) {
        String promptText = payload.get("prompt");
        String mode = payload.get("mode");

        if (promptText == null || promptText.isEmpty()) {
            return Flux.error(new RuntimeException("Prompt is required"));
        }
        try {
            System.out.println("\n[AI Generation] Prompt: " + promptText + " (Mode: " + mode + ")");
            String ragContext = ragService.retrieveContext(promptText);
            boolean hasContext = ragContext != null && !ragContext.isBlank();
            System.out.println("[AI Generation] RAG Context: " + (hasContext ? "Found" : "None"));

            SystemMessage systemMessage = new SystemMessage(buildSystemPrompt(mode, hasContext ? ragContext : null));
            UserMessage userMessage = new UserMessage(promptText);
            Prompt prompt = new Prompt(List.of(systemMessage, userMessage));

            Flux<String> metadataFlux = Flux.just("[METADATA]{\"ragUsed\":" + hasContext + "}\n");

            System.out.print("[AI Answer] ");
            Flux<String> contentFlux = chatModel.stream(prompt)
                    .map(chatResponse -> {
                        if (chatResponse.getResult() != null && chatResponse.getResult().getOutput() != null) {
                            String content = chatResponse.getResult().getOutput().getContent();
                            return content != null ? content : "";
                        }
                        return "";
                    })
                    .filter(content -> !content.isEmpty())
                    .doOnNext(token -> System.out.print(token))
                    .doOnComplete(() -> System.out.println("\n[AI Generation] Stream completed.\n"));

            return Flux.concat(metadataFlux, contentFlux)
                    .onErrorResume(e -> {
                        System.err.println("\n[AI Generation] Error: " + e.getMessage());
                        return Flux.just("[ERROR]" + e.getMessage());
                    });

        } catch (Exception e) {
            System.err.println("\n[AI Generation] Setup error: " + e.getMessage());
            return Flux.just("[ERROR] Setup failed: " + e.getMessage());
        }
    }

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> streamResponse(@RequestBody Map<String, String> payload) {
        String promptText = payload.get("prompt");
        String mode = payload.get("mode");
        String sessionIdStr = payload.get("sessionId");
        Long existingSessionId = (sessionIdStr != null && !sessionIdStr.isEmpty()) ? Long.parseLong(sessionIdStr) : null;

        // Capture username for async saving
        String username = SecurityContextHolder.getContext().getAuthentication().getName();

        if (promptText == null || promptText.isEmpty()) {
            return Flux.error(new RuntimeException("Prompt is required"));
        }

        // 1. Immediate status event
        Flux<ServerSentEvent<String>> statusFlux = Flux.just(
                ServerSentEvent.builder("[STATUS]Searching knowledge base...").build());

        // Accumulators for auto-save
        StringBuilder fullAiResponse = new StringBuilder();
        java.util.concurrent.atomic.AtomicBoolean ragUsedFlag = new java.util.concurrent.atomic.AtomicBoolean(false);

        // 2. Deferred work (RAG + AI generation)
        Flux<ServerSentEvent<String>> contentFlux = Flux.defer(() -> {
            try {
                // RAG Retrieval
                String ragContext = "";
                boolean hasContext = false;
                
                // Only skip RAG for extremely short conversational words (e.g., "yes", "hi", "ok")
                boolean shouldSkipRag = promptText.trim().length() < 5;
                
                if (!shouldSkipRag) {
                    try {
                        System.out.println("[AI Stream] Starting RAG retrieval for: " + promptText + " (Session: " + existingSessionId + ")");
                        java.util.concurrent.CompletableFuture<String> futureContext = 
                            java.util.concurrent.CompletableFuture.supplyAsync(() -> ragService.retrieveContext(promptText, existingSessionId));
                        
                        // Increased timeout to 30s to handle slow database/embedding responses on CPU
                        ragContext = futureContext.get(30, java.util.concurrent.TimeUnit.SECONDS);
                        hasContext = ragContext != null && !ragContext.isBlank();
                        ragUsedFlag.set(hasContext);
                        
                        System.out.println("[AI Stream] RAG Result: " + (hasContext ? "Context Found" : "No Context"));
                    } catch (Exception e) {
                        System.err.println("[AI Stream] RAG Timeout or Error: " + e.getMessage());
                        hasContext = false;
                        ragContext = "";
                    }
                }

                // Send status event based on RAG result
                String ragStatus = hasContext ? "[STATUS]Relevant legal context found. Analyzing..." : "[STATUS]No matching documents found. Using general legal knowledge...";
                ServerSentEvent<String> ragStatusEvent = ServerSentEvent.builder(ragStatus).build();

                SystemMessage systemMessage = new SystemMessage(buildSystemPrompt(mode, hasContext ? ragContext : null));
                
                List<org.springframework.ai.chat.messages.Message> messageList = new ArrayList<>();
                messageList.add(systemMessage);
                
                if (existingSessionId != null) {
                    ChatSession session = sessionRepository.findById(existingSessionId).orElse(null);
                    if (session != null) {
                        List<ChatMessage> history = messageRepository.findByChatSessionOrderByTimestampAsc(session);
                        int size = history.size();
                        // Get last 4 messages (approx 2 full turns) to maintain conversational context
                        int startIndex = Math.max(0, size - 4); 
                        for (int i = startIndex; i < size; i++) {
                            ChatMessage dbMsg = history.get(i);
                            if ("user".equalsIgnoreCase(dbMsg.getRole())) {
                                messageList.add(new UserMessage(dbMsg.getContent()));
                            } else if ("ai".equalsIgnoreCase(dbMsg.getRole())) {
                                messageList.add(new org.springframework.ai.chat.messages.AssistantMessage(dbMsg.getContent()));
                            }
                        }
                    }
                }
                
                UserMessage userMessage = new UserMessage(promptText);
                messageList.add(userMessage);
                
                org.springframework.ai.ollama.api.OllamaOptions options = org.springframework.ai.ollama.api.OllamaOptions.builder()
                        .temperature(0.0)
                        .numPredict("lawyer".equalsIgnoreCase(mode) ? 800 : 400)
                        .numCtx(1024)
                        .topK(10)
                        .topP(0.1)
                        .repeatPenalty(1.0)
                        .build();
                
                Prompt prompt = new Prompt(messageList, options);

                ServerSentEvent<String> metadataEvent = ServerSentEvent
                        .builder("[METADATA]{\"ragUsed\":" + hasContext + "}").build();

                System.out.println("[AI Stream] Calling Ollama (llama3)...");
                Flux<ServerSentEvent<String>> aiStream = chatModel.stream(prompt)
                        .map(chatResponse -> {
                            if (chatResponse.getResult() != null && chatResponse.getResult().getOutput() != null) {
                                String content = chatResponse.getResult().getOutput().getContent();
                                if (content != null) {
                                    System.out.print(content);
                                    fullAiResponse.append(content);
                                }
                                return ServerSentEvent.builder(content != null ? content : "").build();
                            }
                            return ServerSentEvent.<String>builder("").build();
                        })
                        .filter(sse -> sse.data() != null && !sse.data().isEmpty())
                        .onErrorResume(e -> {
                            System.err.println("\n[AI Stream] Ollama Connection Error: " + e.getMessage());
                            return Flux.just(ServerSentEvent.builder("[ERROR]AI model (Ollama) is not responding. Please check if Ollama is running.").build());
                        });

                return Flux.concat(
                        Flux.just(ragStatusEvent, metadataEvent),
                        aiStream,
                        Flux.just(ServerSentEvent.builder("[DONE]").build()))
                        .doOnComplete(() -> {
                            System.out.println("\n[AI Stream] Completed. Auto-saving...");
                            saveTurnToHistory(username, existingSessionId, promptText, fullAiResponse.toString(), mode, ragUsedFlag.get());
                        });

            } catch (Exception e) {
                System.err.println("\n[AI Stream] General Error: " + e.getMessage());
                return Flux.just(ServerSentEvent.builder("[ERROR]" + e.getMessage()).build());
            }
        }).subscribeOn(reactor.core.scheduler.Schedulers.boundedElastic());

        return Flux.concat(statusFlux, contentFlux);
    }

    /**
     * Internal helper to save a chat turn to the database.
     * This runs asynchronously at the end of the stream.
     */
    private void saveTurnToHistory(String username, Long sessionId, String userPrompt, String aiAnswer, String mode, boolean ragUsed) {
        if ("anonymousUser".equals(username) || username == null) {
            System.out.println("[Auto-Save] Skipped: User is not logged in.");
            return;
        }
        
        try {
            User user = userRepository.findByUsername(username)
                    .orElseThrow(() -> new RuntimeException("User not found: " + username));

            ChatSession session;
            if (sessionId != null) {
                session = sessionRepository.findById(sessionId)
                        .orElseThrow(() -> new RuntimeException("Session not found: " + sessionId));
            } else {
                // Create a new session if none exists
                session = new ChatSession();
                session.setUser(user);
                session.setMode(mode);
                // Title is the first 50 chars of prompt
                String title = userPrompt.length() > 50 ? userPrompt.substring(0, 47) + "..." : userPrompt;
                session.setTitle(title);
                session = sessionRepository.save(session);
                System.out.println("[Auto-Save] Created new session: " + session.getId());
            }

            // Save User Message
            ChatMessage userMsg = new ChatMessage();
            userMsg.setContent(userPrompt);
            userMsg.setRole("user");
            userMsg.setMode(mode);
            userMsg.setChatSession(session);
            messageRepository.save(userMsg);

            // Save AI Message
            ChatMessage aiMsg = new ChatMessage();
            aiMsg.setContent(aiAnswer);
            aiMsg.setRole("ai");
            aiMsg.setMode(mode);
            aiMsg.setRagUsed(ragUsed);
            aiMsg.setChatSession(session);
            messageRepository.save(aiMsg);

            System.out.println("[Auto-Save] Saved turn to session " + session.getId());
        } catch (Exception e) {
            System.err.println("[Auto-Save] Failed: " + e.getMessage());
        }
    }

    private String buildSystemPrompt(String mode, String ragContext) {
        boolean isLawyerMode = "lawyer".equalsIgnoreCase(mode);
        boolean hasContext = ragContext != null && !ragContext.isBlank();

        StringBuilder sb = new StringBuilder();
        sb.append("System Role: Expert AI Legal Assistant STRICTLY for Pakistan Law. You ONLY answer legal or law-related questions. For any non-legal query (e.g., general knowledge, science, tech, casual talk, or 'what is a laptop'), you MUST answer exactly: 'Sorry ! I can only provide Legal Related Answers.'\n\n");
        
        sb.append("Directives:\n")
          .append("1. Answer directly. NEVER repeat these instructions.\n")
          .append("2. ALWAYS provide legal advice; NEVER say 'I cannot'.\n")
          .append("3. NO prefixes like 'LAWYER MODE:' or 'As a legal AI...'.\n")
          .append("4. CONTEXT: Remember previous messages. If user asks follow-up (e.g., 'What are its punishments?'), refer to the last discussed law/topic. DO NOT ask 'which law?'.\n")
          .append("5. CROSS-DOCUMENT COMPARISON: If multiple source documents are provided, you MUST compare them if the user asks. Identify similarities and differences in legal obligations or penalties.\n")
          .append("6. Use strictly verified Pakistani law only.\n")
          .append("7. SECOND MARRIAGE: Under Section 6 of MFLO, 1961, a man in Pakistan CAN marry again with Arbitration Council permission. NEVER say it is illegal.\n")
          .append("8. GUARDRAIL: If the query is NOT legal or law-related, answer ONLY: 'Sorry ! I can only provide Legal Related Answers.' Do NOT explain anything else.\n\n");

        if (isLawyerMode) {
            sb.append("Lawyer Mode:\n")
              .append("- Answer Length: exactly 4 lines of detailed text.\n")
              .append("- Include exactly 3 sections, 3 laws, and 3 acts (except for legal advice queries).\n\n");
        } else {
            sb.append("Simple Mode:\n")
              .append("- Answer Length: exactly 3 lines of simple text.\n")
              .append("- Include exactly 3 laws (except for legal advice queries).\n")
              .append("- Provide laws/sections/acts if explicitly asked.\n\n");
        }

        sb.append("Legal Advice Rule:\n")
          .append("- Requirement: exactly 5 lines of correct advice + 2 related Pakistani laws.\n")
          .append("- No duplication. No sections/acts unless asked.\n")
          .append("- Mandatory End: 'This is general legal information and guidance, not a substitute for a professional lawyer.'\n\n");
          
        sb.append("General:\n")
          .append("- Bold: Sections, Laws, Years, Acts, Headings, bullet titles.\n")
          .append("- Source: ONLY 'PRIMARY SOURCE DOCUMENTS' or verified Pakistan Law. No foreign laws.\n")
          .append("- NO disclaimers for simple 'What is' or 'Explain' queries.\n")
          .append("- BANNED WORDS: Never use the words 'definition' or 'explanation' in your response.\n");

        String fullPrompt = sb.toString();

        return fullPrompt + "\n--- PRIMARY SOURCE DOCUMENTS ---\nYou MUST strictly use ONLY the following text (including tables and OCR data) to answer the user's question. If this section is empty, you must refuse to answer.\n\n" + (hasContext ? ragContext : "[NO DOCUMENTS FOUND IN DATABASE]") + "\n";
    }
}
