package com.lipan.pdfrag.controller;

import com.lipan.pdfrag.dto.ChatConversationResponse;
import com.lipan.pdfrag.dto.ChatMessageResponse;
import com.lipan.pdfrag.dto.ChatRequest;
import com.lipan.pdfrag.dto.ChatResponse;
import com.lipan.pdfrag.service.ChatService;
import com.lipan.pdfrag.service.PostgresChatMemory;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import java.util.List;

@CrossOrigin(origins = "http://localhost:5173")
@RestController
public class ChatController {
    private final ChatService chatService;
    private final PostgresChatMemory chatMemory;

    public ChatController(ChatService chatService, PostgresChatMemory chatMemory) {
        this.chatService = chatService;
        this.chatMemory = chatMemory;
    }

    @GetMapping("/api/chats")
    public ResponseEntity<List<ChatConversationResponse>> getConversations() {
        return ResponseEntity.ok(chatMemory.getAllConversations());
    }

    @GetMapping("/api/chats/{id}/messages")
    public ResponseEntity<List<ChatMessageResponse>> getConversationMessages(@PathVariable String id) {
        return ResponseEntity.ok(chatMemory.getConversationMessages(id));
    }

    @DeleteMapping("/api/chats/{id}")
    public ResponseEntity<Void> deleteConversation(@PathVariable String id) {
        chatMemory.deleteConversation(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/chat")
    public ResponseEntity<ChatResponse> getChatResponse(@Valid @RequestBody ChatRequest chatRequest){
        ChatResponse chatResponse = chatService.generateChatResponse(
                chatRequest.userQuery(),
                chatRequest.documentIds(),
                chatRequest.conversationId()
        );
        return ResponseEntity.status(HttpStatus.OK).body(chatResponse);
    }

    @PostMapping(value = "/api/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<Object>> streamChatResponse(@Valid @RequestBody ChatRequest chatRequest) {
        return chatService.streamChatResponse(
                chatRequest.userQuery(),
                chatRequest.documentIds(),
                chatRequest.conversationId()
        );
    }
}
