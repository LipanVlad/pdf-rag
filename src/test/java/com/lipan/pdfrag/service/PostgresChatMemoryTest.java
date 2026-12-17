package com.lipan.pdfrag.service;

import com.lipan.pdfrag.entity.ChatConversation;
import com.lipan.pdfrag.entity.ChatMessage;
import com.lipan.pdfrag.repository.ChatConversationRepository;
import com.lipan.pdfrag.repository.ChatMessageRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class PostgresChatMemoryTest {

    @Mock
    private ChatConversationRepository conversationRepository;

    @Mock
    private ChatMessageRepository messageRepository;

    private PostgresChatMemory chatMemory;

    @BeforeEach
    void setUp() {
        chatMemory = new PostgresChatMemory(conversationRepository, messageRepository);
    }

    @Test
    void addCreatesConversationWithTitleAndPersistsMessages() {
        when(conversationRepository.findById("conv-1")).thenReturn(Optional.empty());
        when(conversationRepository.save(any(ChatConversation.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        chatMemory.add("conv-1", List.of(
                new UserMessage("What is the refund policy?"),
                new AssistantMessage("Within 14 business days.")
        ));

        ArgumentCaptor<ChatConversation> convCaptor = ArgumentCaptor.forClass(ChatConversation.class);
        verify(conversationRepository).save(convCaptor.capture());
        assertEquals("conv-1", convCaptor.getValue().getId());
        assertEquals("What is the refund policy?", convCaptor.getValue().getTitle());

        ArgumentCaptor<ChatMessage> msgCaptor = ArgumentCaptor.forClass(ChatMessage.class);
        verify(messageRepository, times(2)).save(msgCaptor.capture());
        List<ChatMessage> saved = msgCaptor.getAllValues();
        assertEquals("USER", saved.get(0).getRole());
        assertEquals("What is the refund policy?", saved.get(0).getContent());
        assertEquals("ASSISTANT", saved.get(1).getRole());
        assertEquals("Within 14 business days.", saved.get(1).getContent());
    }

    @Test
    void getReversesNewestMessagesIntoChronologicalOrder() {
        LocalDateTime now = LocalDateTime.now();
        ChatConversation conv = new ChatConversation("conv-1", "Test", now, now);
        ChatMessage newest = new ChatMessage(conv, "ASSISTANT", "Answer 1", now);
        ChatMessage oldest = new ChatMessage(conv, "USER", "Question 1", now);
        when(messageRepository.findByConversationIdOrderByIdDesc(eq("conv-1"), any(Pageable.class)))
                .thenReturn(List.of(newest, oldest));

        List<Message> messages = chatMemory.get("conv-1");

        assertEquals(2, messages.size());
        assertEquals(MessageType.USER, messages.get(0).getMessageType());
        assertEquals("Question 1", messages.get(0).getText());
        assertEquals(MessageType.ASSISTANT, messages.get(1).getMessageType());
        assertEquals("Answer 1", messages.get(1).getText());
    }

    @Test
    void deleteConversationRemovesMessagesAndConversation() {
        when(conversationRepository.existsById("conv-1")).thenReturn(true);

        chatMemory.deleteConversation("conv-1");

        verify(messageRepository).deleteByConversationId("conv-1");
        verify(conversationRepository).deleteById("conv-1");
    }

    @Test
    void deleteConversationThrowsWhenMissing() {
        when(conversationRepository.existsById("missing")).thenReturn(false);

        assertThrows(NoSuchElementException.class, () -> chatMemory.deleteConversation("missing"));
        verifyNoInteractions(messageRepository);
    }
}
