package com.lipan.pdfrag.controller;

import com.lipan.pdfrag.dto.ChatResponse;
import com.lipan.pdfrag.service.ChatService;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ChatController.class)
class ChatControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ChatService chatService;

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
}
