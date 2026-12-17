package com.lipan.pdfrag.service;

import com.lipan.pdfrag.dto.ChatConversationResponse;
import com.lipan.pdfrag.dto.ChatMessageResponse;
import com.lipan.pdfrag.entity.ChatConversation;
import com.lipan.pdfrag.entity.ChatMessage;
import com.lipan.pdfrag.repository.ChatConversationRepository;
import com.lipan.pdfrag.repository.ChatMessageRepository;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.NoSuchElementException;

public class PostgresChatMemory implements ChatMemory {
    private static final int MAX_LLM_MESSAGES = 10;
    private static final int MAX_TITLE_LENGTH = 60;

    private final ChatConversationRepository conversationRepository;
    private final ChatMessageRepository messageRepository;

    public PostgresChatMemory(
            ChatConversationRepository conversationRepository,
            ChatMessageRepository messageRepository
    ) {
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
    }

    @Override
    @Transactional
    public void add(String conversationId, List<Message> messages) {
        if (conversationId == null || conversationId.isBlank() || messages == null || messages.isEmpty()) {
            return;
        }

        List<Message> persistable = messages.stream()
                .filter(msg -> msg.getMessageType() == MessageType.USER || msg.getMessageType() == MessageType.ASSISTANT)
                .filter(msg -> msg.getText() != null && !msg.getText().isBlank())
                .toList();

        if (persistable.isEmpty()) {
            return;
        }

        LocalDateTime now = LocalDateTime.now();
        ChatConversation conversation = conversationRepository.findById(conversationId)
                .orElseGet(() -> new ChatConversation(conversationId, deriveTitle(persistable), now, now));
        conversation.setUpdatedAt(now);
        conversation = conversationRepository.save(conversation);

        for (Message msg : persistable) {
            String role = msg.getMessageType() == MessageType.USER ? "USER" : "ASSISTANT";
            messageRepository.save(new ChatMessage(conversation, role, msg.getText(), now));
        }
    }

    @Override
    @Transactional(readOnly = true)
    public List<Message> get(String conversationId) {
        if (conversationId == null || conversationId.isBlank()) {
            return List.of();
        }

        List<ChatMessage> recent = new ArrayList<>(
                messageRepository.findByConversationIdOrderByIdDesc(
                        conversationId,
                        PageRequest.of(0, MAX_LLM_MESSAGES)
                )
        );
        Collections.reverse(recent);

        return recent.stream()
                .map(this::toSpringAiMessage)
                .toList();
    }

    @Override
    @Transactional
    public void clear(String conversationId) {
        if (conversationId == null || conversationId.isBlank()) {
            return;
        }
        messageRepository.deleteByConversationId(conversationId);
        conversationRepository.deleteById(conversationId);
    }

    @Transactional(readOnly = true)
    public List<ChatConversationResponse> getAllConversations() {
        return conversationRepository.findAllByOrderByUpdatedAtDesc()
                .stream()
                .map(c -> new ChatConversationResponse(c.getId(), c.getTitle(), c.getUpdatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ChatMessageResponse> getConversationMessages(String conversationId) {
        if (!conversationRepository.existsById(conversationId)) {
            throw new NoSuchElementException("Conversation with id " + conversationId + " not found");
        }
        return messageRepository.findByConversationIdOrderByIdAsc(conversationId)
                .stream()
                .map(m -> new ChatMessageResponse(m.getId(), m.getRole(), m.getContent(), m.getCreatedAt()))
                .toList();
    }

    @Transactional
    public void deleteConversation(String conversationId) {
        if (!conversationRepository.existsById(conversationId)) {
            throw new NoSuchElementException("Conversation with id " + conversationId + " not found");
        }
        clear(conversationId);
    }

    private Message toSpringAiMessage(ChatMessage msg) {
        if ("USER".equals(msg.getRole())) {
            return new UserMessage(msg.getContent());
        }
        return new AssistantMessage(msg.getContent());
    }

    private String deriveTitle(List<Message> messages) {
        String raw = messages.stream()
                .filter(msg -> msg.getMessageType() == MessageType.USER)
                .map(Message::getText)
                .findFirst()
                .orElse("New chat")
                .trim()
                .replaceAll("\\s+", " ");

        if (raw.length() <= MAX_TITLE_LENGTH) {
            return raw;
        }
        return raw.substring(0, MAX_TITLE_LENGTH - 3) + "...";
    }
}
