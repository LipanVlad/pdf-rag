package com.lipan.pdfrag.service;

import com.lipan.pdfrag.dto.ChatResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;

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

    private ChatMemory chatMemory;
    private ChatService chatService;

    @BeforeEach
    void setUp() {
        chatMemory = MessageWindowChatMemory.builder().maxMessages(10).build();
        ChatClient.Builder builder = ChatClient.builder(chatModel);
        chatService = new ChatService(vectorStore, builder, chatMemory);
    }

    @Test
    void returnsFallbackAndSkipsLlmWhenNoChunksMatch() {
        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of());

        ChatResponse response = chatService.generateChatResponse("Unrelated question", List.of(), null);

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

        ChatResponse response = chatService.generateChatResponse("What is the refund policy?", List.of(), null);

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

        ChatResponse response = chatService.generateChatResponse("What is the rate limit?", List.of(1L, 2L), null);

        ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(captor.capture());
        SearchRequest sentRequest = captor.getValue();

        assertTrue(sentRequest.hasFilterExpression());
        assertEquals("100 requests per minute.", response.message());
    }

    @Test
    void rewritesFollowUpQueryUsingConversationHistory() {
        chatMemory.add("conv-1", List.of(
                new UserMessage("Who wrote the annual report?"),
                new AssistantMessage("Elena Vance wrote the annual report.")
        ));

        Document chunk = new Document("Elena Vance works at Acme Corp as Lead Analyst.", Map.of(
                "pdfDocumentName", "report.pdf",
                "page_number", 1
        ));
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        when(chatModel.call(any(Prompt.class)))
                .thenReturn(
                        chatReply("Where does Elena Vance work?"),
                        chatReply("Elena Vance works at Acme Corp.")
                );
        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(chunk));

        ChatResponse response = chatService.generateChatResponse("Where does she work?", List.of(), "conv-1");

        ArgumentCaptor<SearchRequest> captor = ArgumentCaptor.forClass(SearchRequest.class);
        verify(vectorStore).similaritySearch(captor.capture());
        assertEquals("Where does Elena Vance work?", captor.getValue().getQuery());
        assertEquals("Elena Vance works at Acme Corp.", response.message());
        assertEquals(4, chatMemory.get("conv-1").size());
    }

    @Test
    void streamEmitsSourcesThenTokens() {
        Document chunk = new Document("Refunds take 14 business days.", Map.of(
                "pdfDocumentName", "policy.pdf",
                "page_number", 1
        ));
        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(chunk));
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        when(chatModel.stream(any(Prompt.class)))
                .thenReturn(Flux.just(chatReply("14 business "), chatReply("days.")));

        List<ServerSentEvent<Object>> events = chatService
                .streamChatResponse("What is the refund policy?", List.of(), null)
                .collectList()
                .block();

        assertNotNull(events);
        assertEquals(3, events.size());
        assertEquals("sources", events.get(0).event());
        assertEquals("token", events.get(1).event());
        assertEquals(Map.of("text", "14 business "), events.get(1).data());
        assertEquals("token", events.get(2).event());
        assertEquals(Map.of("text", "days."), events.get(2).data());
    }

    @Test
    void streamEmitsFallbackWithoutCallingLlmWhenNoChunksMatch() {
        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of());

        List<ServerSentEvent<Object>> events = chatService
                .streamChatResponse("Unrelated question", List.of(), null)
                .collectList()
                .block();

        assertNotNull(events);
        assertEquals(2, events.size());
        assertEquals("sources", events.get(0).event());
        assertEquals(List.of(), events.get(0).data());
        assertEquals("token", events.get(1).event());
        assertEquals(Map.of("text", "No relevant documents found."), events.get(1).data());
        verifyNoInteractions(chatModel);
    }

    @Test
    void streamEmitsSafeErrorEventWhenLlmFails() {
        Document chunk = new Document("Sample content.", Map.of(
                "pdfDocumentName", "policy.pdf",
                "page_number", 1
        ));
        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(chunk));
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        when(chatModel.stream(any(Prompt.class)))
                .thenReturn(Flux.error(new RuntimeException("internal secret error")));

        List<ServerSentEvent<Object>> events = chatService
                .streamChatResponse("What is in the doc?", List.of(), null)
                .collectList()
                .block();

        assertNotNull(events);
        assertEquals(2, events.size());
        assertEquals("sources", events.get(0).event());
        assertEquals("error", events.get(1).event());
        String errorMessage = (String) ((Map<?, ?>) events.get(1).data()).get("message");
        assertTrue(errorMessage.contains("Reference ID:"));
        assertFalse(errorMessage.contains("internal secret error"));
    }

    private void stubLlmReply(String text) {
        when(chatModel.getOptions()).thenReturn(ChatOptions.builder().build());
        when(chatModel.call(any(Prompt.class))).thenReturn(chatReply(text));
    }

    private org.springframework.ai.chat.model.ChatResponse chatReply(String text) {
        return new org.springframework.ai.chat.model.ChatResponse(
                List.of(new Generation(new AssistantMessage(text)))
        );
    }
}
