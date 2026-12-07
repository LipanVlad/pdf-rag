package com.lipan.pdfrag.service;

import com.lipan.pdfrag.dto.ChatResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ChatServiceTest {

    @Mock
    private VectorStore vectorStore;

    @Mock
    private ChatModel chatModel;

    private ChatService chatService;

    @BeforeEach
    void setUp() {
        ChatClient.Builder builder = ChatClient.builder(chatModel);
        chatService = new ChatService(vectorStore, builder);
    }

    @Test
    void returnsFallbackAndSkipsLlmWhenNoChunksMatch() {
        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of());

        ChatResponse response = chatService.generateChatResponse("Unrelated question", List.of());

        assertEquals("No relevant documents found.", response.message());
        assertTrue(response.sources().isEmpty());
        verifyNoInteractions(chatModel);
    }

    @Test
    void searchesAllDocumentsWhenDocumentIdsIsEmpty() {
        Document chunk = new Document("Refunds are processed within 14 business days.", Map.of(
                "pdfDocumentName", "policy.pdf",
                "page_number", 1
        ));
        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(chunk));
        stubLlmReply("Within 14 business days.");

        ChatResponse response = chatService.generateChatResponse("What is the refund policy?", List.of());

        ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(captor.capture());
        SearchRequest sentRequest = captor.getValue();

        assertFalse(sentRequest.hasFilterExpression());
        assertEquals(0.40, sentRequest.getSimilarityThreshold());
        assertEquals(3, sentRequest.getTopK());
        assertEquals("Within 14 business days.", response.message());
        assertEquals(1, response.sources().size());
    }

    @Test
    void attachesMetadataFilterWhenDocumentIdsAreProvided() {
        Document chunk = new Document("The API rate limit is 100 requests per minute.", Map.of(
                "pdfDocumentId", 1L,
                "pdfDocumentName", "api-guide.pdf",
                "page_number", 2
        ));
        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(chunk));
        stubLlmReply("100 requests per minute.");

        ChatResponse response = chatService.generateChatResponse("What is the rate limit?", List.of(1L, 2L));

        ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(captor.capture());
        SearchRequest sentRequest = captor.getValue();

        assertTrue(sentRequest.hasFilterExpression());
        assertEquals("100 requests per minute.", response.message());
    }

    private void stubLlmReply(String text) {
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(new org.springframework.ai.chat.model.ChatResponse(
                        List.of(new Generation(new AssistantMessage(text)))
                ));
    }
}
