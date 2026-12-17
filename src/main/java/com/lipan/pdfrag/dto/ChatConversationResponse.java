package com.lipan.pdfrag.dto;

import java.time.LocalDateTime;

public record ChatConversationResponse(
        String id,
        String title,
        LocalDateTime updatedAt
) {
}
