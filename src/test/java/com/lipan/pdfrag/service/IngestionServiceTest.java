package com.lipan.pdfrag.service;

import com.lipan.pdfrag.dto.DocumentUploadResponse;
import com.lipan.pdfrag.entity.PdfDocument;
import com.lipan.pdfrag.repository.PdfDocumentRepository;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class IngestionServiceTest {

    @Mock
    private VectorStore vectorStore;

    @Mock
    private PdfDocumentRepository pdfDocumentRepository;

    private IngestionService ingestionService;

    @BeforeEach
    void setUp() {
        ingestionService = new IngestionService(vectorStore, pdfDocumentRepository);
    }

    @Test
    void rejectsCorruptPdfWithoutTouchingDatabase() {
        MockMultipartFile corruptFile = new MockMultipartFile(
                "file", "corrupt.pdf", "application/pdf", "not a real pdf".getBytes()
        );

        assertThrows(IllegalArgumentException.class, () -> ingestionService.documentEmbedding(corruptFile));

        verifyNoInteractions(pdfDocumentRepository);
        verifyNoInteractions(vectorStore);
    }

    @Test
    void ingestsValidPdfAndTagsChunksWithDocumentMetadata() throws IOException {
        MockMultipartFile pdfFile = createSamplePdf("handbook.pdf", "Employees receive 20 paid vacation days per year.");
        PdfDocument saved = new PdfDocument("handbook.pdf", pdfFile.getSize(), LocalDateTime.now(), 1);
        saved.setId(10L);
        when(pdfDocumentRepository.save(any(PdfDocument.class))).thenReturn(saved);

        DocumentUploadResponse response = ingestionService.documentEmbedding(pdfFile);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Document>> captor = ArgumentCaptor.forClass(List.class);
        verify(vectorStore).accept(captor.capture());

        List<Document> sentChunks = captor.getValue();
        assertFalse(sentChunks.isEmpty());
        assertEquals(10L, sentChunks.get(0).getMetadata().get("pdfDocumentId"));
        assertEquals("handbook.pdf", sentChunks.get(0).getMetadata().get("pdfDocumentName"));
        assertEquals("handbook.pdf", response.fileName());
        assertEquals(sentChunks.size(), response.chunkCount());
    }

    @Test
    void deletesMetadataRowWhenVectorStoreFails() throws IOException {
        MockMultipartFile pdfFile = createSamplePdf("guide.pdf", "Sample content for rollback verification.");
        PdfDocument saved = new PdfDocument("guide.pdf", pdfFile.getSize(), LocalDateTime.now(), 1);
        saved.setId(42L);
        when(pdfDocumentRepository.save(any(PdfDocument.class))).thenReturn(saved);
        doThrow(new RuntimeException("Embedding API unavailable")).when(vectorStore).accept(any());

        assertThrows(RuntimeException.class, () -> ingestionService.documentEmbedding(pdfFile));

        verify(pdfDocumentRepository).deleteById(42L);
    }

    @Test
    void deleteDocumentRemovesVectorsAndDatabaseRow() {
        PdfDocument existing = new PdfDocument("manual.pdf", 1024L, LocalDateTime.now(), 3);
        existing.setId(5L);
        when(pdfDocumentRepository.findById(5L)).thenReturn(Optional.of(existing));

        String result = ingestionService.deleteDocument(5L);

        assertEquals("Pdf with id: 5 has been deleted!", result);
        verify(vectorStore).delete("pdfDocumentId == 5");
        verify(pdfDocumentRepository).deleteById(5L);
    }

    @Test
    void deleteDocumentThrowsWhenDocumentDoesNotExist() {
        when(pdfDocumentRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () -> ingestionService.deleteDocument(99L));

        verifyNoInteractions(vectorStore);
        verify(pdfDocumentRepository, never()).deleteById(any());
    }

    private MockMultipartFile createSamplePdf(String fileName, String text) throws IOException {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream stream = new PDPageContentStream(doc, page)) {
                stream.beginText();
                stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                stream.newLineAtOffset(50, 700);
                stream.showText(text);
                stream.endText();
            }
            doc.save(out);
            return new MockMultipartFile("file", fileName, "application/pdf", out.toByteArray());
        }
    }
}
