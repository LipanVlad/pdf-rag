package com.lipan.pdfrag.controller;

import com.lipan.pdfrag.dto.ChatConversationResponse;
import com.lipan.pdfrag.dto.ChatMessageResponse;
import com.lipan.pdfrag.dto.ChatResponse;
import com.lipan.pdfrag.service.ChatService;
import com.lipan.pdfrag.service.PostgresChatMemory;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ChatController.class)
class ChatControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ChatService chatService;

    @MockitoBean
    private PostgresChatMemory chatMemory;

    @Test
    void returns200AndChatResponseForValidRequest() throws Exception {
        Document source = new Document("Refunds take 14 business days.", Map.of(
                "pdfDocumentName", "policy.pdf",
                "page_number", 1
        ));
        when(chatService.generateChatResponse("What is the refund policy?", List.of(1L), "conv-1"))
                .thenReturn(new ChatResponse("14 business days.", List.of(source)));

        mockMvc.perform(post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userQuery": "What is the refund policy?",
                                  "documentIds": [1],
                                  "conversationId": "conv-1"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("14 business days."))
                .andExpect(jsonPath("$.sources[0].metadata.pdfDocumentName").value("policy.pdf"));
    }

    @Test
    void returns400WhenQueryIsBlank() throws Exception {
        mockMvc.perform(post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "userQuery": ""
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Validation Error"));

        verifyNoInteractions(chatService);
    }

    @Test
    void getConversationsReturnsHistoryList() throws Exception {
        LocalDateTime updatedAt = LocalDateTime.of(2026, 12, 17, 13, 0);
        when(chatMemory.getAllConversations())
                .thenReturn(List.of(new ChatConversationResponse("conv-1", "Refund policy?", updatedAt)));

        mockMvc.perform(get("/api/chats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value("conv-1"))
                .andExpect(jsonPath("$[0].title").value("Refund policy?"));
    }

    @Test
    void getConversationMessagesReturnsOrderedMessages() throws Exception {
        LocalDateTime createdAt = LocalDateTime.of(2026, 12, 17, 13, 0);
        when(chatMemory.getConversationMessages("conv-1"))
                .thenReturn(List.of(
                        new ChatMessageResponse(1L, "USER", "What is the refund policy?", createdAt),
                        new ChatMessageResponse(2L, "ASSISTANT", "14 business days.", createdAt)
                ));

        mockMvc.perform(get("/api/chats/conv-1/messages"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].role").value("USER"))
                .andExpect(jsonPath("$[1].role").value("ASSISTANT"))
                .andExpect(jsonPath("$[1].content").value("14 business days."));
    }

    @Test
    void getConversationMessagesReturns404WhenMissing() throws Exception {
        when(chatMemory.getConversationMessages("missing"))
                .thenThrow(new NoSuchElementException("Conversation with id missing not found"));

        mockMvc.perform(get("/api/chats/missing/messages"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Conversation with id missing not found"));
    }

    @Test
    void deleteConversationReturnsNoContent() throws Exception {
        mockMvc.perform(delete("/api/chats/conv-1"))
                .andExpect(status().isNoContent());

        verify(chatMemory).deleteConversation("conv-1");
    }
}
