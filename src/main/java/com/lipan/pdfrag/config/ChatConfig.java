package com.lipan.pdfrag.config;

import com.lipan.pdfrag.repository.ChatConversationRepository;
import com.lipan.pdfrag.repository.ChatMessageRepository;
import com.lipan.pdfrag.service.PostgresChatMemory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class ChatConfig {

    @Bean
    public PostgresChatMemory chatMemory(
            ChatConversationRepository conversationRepository,
            ChatMessageRepository messageRepository
    ) {
        return new PostgresChatMemory(conversationRepository, messageRepository);
    }
}
