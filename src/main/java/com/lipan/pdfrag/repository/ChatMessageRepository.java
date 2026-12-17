package com.lipan.pdfrag.repository;

import com.lipan.pdfrag.entity.ChatMessage;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {
    List<ChatMessage> findByConversationIdOrderByIdAsc(String conversationId);

    List<ChatMessage> findByConversationIdOrderByIdDesc(String conversationId, Pageable pageable);

    @Transactional
    void deleteByConversationId(String conversationId);
}
