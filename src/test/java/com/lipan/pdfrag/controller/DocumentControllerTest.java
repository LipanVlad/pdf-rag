package com.lipan.pdfrag.controller;

import com.lipan.pdfrag.dto.PdfDocumentResponse;
import com.lipan.pdfrag.service.IngestionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(DocumentController.class)
class DocumentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private IngestionService ingestionService;

    @Test
    void getDocumentsReturnsList() throws Exception {
        PdfDocumentResponse doc = new PdfDocumentResponse(
                1L, "handbook.pdf", 2048L, LocalDateTime.of(2026, 1, 15, 10, 0), 4
        );
        when(ingestionService.getAllDocuments()).thenReturn(List.of(doc));

        mockMvc.perform(get("/api/documents"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].fileName").value("handbook.pdf"))
                .andExpect(jsonPath("$[0].chunkCount").value(4));
    }

    @Test
    void uploadRejectsNonPdfFile() throws Exception {
        MockMultipartFile textFile = new MockMultipartFile(
                "file", "notes.txt", "text/plain", "hello world".getBytes()
        );

        mockMvc.perform(multipart("/api/documents/upload").file(textFile))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Only PDF files are supported"));

        verifyNoInteractions(ingestionService);
    }

    @Test
    void deleteDocumentReturnsConfirmation() throws Exception {
        when(ingestionService.deleteDocument(5L))
                .thenReturn("Pdf with id: 5 has been deleted!");

        mockMvc.perform(delete("/api/documents/5"))
                .andExpect(status().isOk())
                .andExpect(content().string("Pdf with id: 5 has been deleted!"));
    }
}
