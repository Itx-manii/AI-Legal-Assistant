package com.legalassistant.backend.repository;

import com.legalassistant.backend.entity.ChatMessage;
import com.legalassistant.backend.entity.ChatSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Repository
public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {
    List<ChatMessage> findByChatSessionOrderByTimestampAsc(ChatSession session);

    @Modifying
    @Transactional
    void deleteByChatSession(ChatSession chatSession);
}
