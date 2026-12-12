package com.lipan.pdfrag.dto;

public record PdfContentResponse(
        String fileName,
        byte[] data
) {
}
