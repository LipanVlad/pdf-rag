package com.lipan.pdfrag.controller;

import com.lipan.pdfrag.dto.ChatRequest;
import com.lipan.pdfrag.dto.ChatResponse;
import com.lipan.pdfrag.service.ChatService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

@CrossOrigin(origins = "http://localhost:5173")
@RestController
public class ChatController {
    private final ChatService chatService;
    public ChatController(ChatService chatService){
        this.chatService = chatService;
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
