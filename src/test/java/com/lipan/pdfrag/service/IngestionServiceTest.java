package com.lipan.pdfrag.service;

import com.lipan.pdfrag.dto.DocumentUploadResponse;
import com.lipan.pdfrag.dto.PdfContentResponse;
import com.lipan.pdfrag.entity.PdfDocument;
import com.lipan.pdfrag.entity.PdfFileContent;
import com.lipan.pdfrag.repository.PdfDocumentRepository;
import com.lipan.pdfrag.repository.PdfFileContentRepository;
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
import java.util.NoSuchElementException;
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

    @Mock
    private PdfFileContentRepository pdfFileContentRepository;

    private IngestionService ingestionService;

    @BeforeEach
    void setUp() {
        ingestionService = new IngestionService(vectorStore, pdfDocumentRepository, pdfFileContentRepository);
    }

    @Test
    void rejectsCorruptPdfWithoutTouchingDatabase() {
        MockMultipartFile corruptFile = new MockMultipartFile(
                "file", "corrupt.pdf", "application/pdf", "not a real pdf".getBytes()
        );

        assertThrows(IllegalArgumentException.class, () -> ingestionService.documentEmbedding(corruptFile));

        verifyNoInteractions(pdfDocumentRepository);
        verifyNoInteractions(pdfFileContentRepository);
        verifyNoInteractions(vectorStore);
    }

    @Test
    void ingestsValidPdfAndTagsChunksWithDocumentMetadata() throws IOException {
        MockMultipartFile pdfFile = createSamplePdf("handbook.pdf", "Employees receive 20 paid vacation days per year.");
        PdfDocument saved = new PdfDocument("handbook.pdf", pdfFile.getSize(), LocalDateTime.now(), 1);
        saved.setId(10L);
        when(pdfDocumentRepository.save(any(PdfDocument.class))).thenReturn(saved);

        DocumentUploadResponse response = ingestionService.documentEmbedding(pdfFile);

        ArgumentCaptor<PdfFileContent> contentCaptor = ArgumentCaptor.forClass(PdfFileContent.class);
        verify(pdfFileContentRepository).save(contentCaptor.capture());
        assertEquals(saved, contentCaptor.getValue().getDocument());
        assertArrayEquals(pdfFile.getBytes(), contentCaptor.getValue().getData());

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
    void deletesMetadataAndContentWhenVectorStoreFails() throws IOException {
        MockMultipartFile pdfFile = createSamplePdf("guide.pdf", "Sample content for rollback verification.");
        PdfDocument saved = new PdfDocument("guide.pdf", pdfFile.getSize(), LocalDateTime.now(), 1);
        saved.setId(42L);
        when(pdfDocumentRepository.save(any(PdfDocument.class))).thenReturn(saved);
        doThrow(new RuntimeException("Embedding API unavailable")).when(vectorStore).accept(any());

        assertThrows(RuntimeException.class, () -> ingestionService.documentEmbedding(pdfFile));

        verify(pdfFileContentRepository).deleteByDocumentId(42L);
        verify(pdfDocumentRepository).deleteById(42L);
    }

    @Test
    void deleteDocumentRemovesVectorsContentAndDatabaseRow() {
        PdfDocument existing = new PdfDocument("manual.pdf", 1024L, LocalDateTime.now(), 3);
        existing.setId(5L);
        when(pdfDocumentRepository.findById(5L)).thenReturn(Optional.of(existing));

        String result = ingestionService.deleteDocument(5L);

        assertEquals("Pdf with id: 5 has been deleted!", result);
        verify(vectorStore).delete("pdfDocumentId == 5");
        verify(pdfFileContentRepository).deleteByDocumentId(5L);
        verify(pdfDocumentRepository).deleteById(5L);
    }

    @Test
    void deleteDocumentThrowsWhenDocumentDoesNotExist() {
        when(pdfDocumentRepository.findById(99L)).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () -> ingestionService.deleteDocument(99L));

        verifyNoInteractions(vectorStore);
        verifyNoInteractions(pdfFileContentRepository);
        verify(pdfDocumentRepository, never()).deleteById(any());
    }

    @Test
    void getDocumentContentReturnsStoredPdfBytes() {
        PdfDocument existing = new PdfDocument("manual.pdf", 1024L, LocalDateTime.now(), 3);
        existing.setId(5L);
        byte[] expectedBytes = "%PDF-1.4 sample".getBytes();
        when(pdfDocumentRepository.findById(5L)).thenReturn(Optional.of(existing));
        when(pdfFileContentRepository.findByDocumentId(5L))
                .thenReturn(Optional.of(new PdfFileContent(existing, expectedBytes)));

        PdfContentResponse response = ingestionService.getDocumentContent(5L);

        assertEquals("manual.pdf", response.fileName());
        assertArrayEquals(expectedBytes, response.data());
    }

    @Test
    void getDocumentContentThrowsWhenContentIsMissing() {
        PdfDocument existing = new PdfDocument("old.pdf", 1024L, LocalDateTime.now(), 2);
        existing.setId(7L);
        when(pdfDocumentRepository.findById(7L)).thenReturn(Optional.of(existing));
        when(pdfFileContentRepository.findByDocumentId(7L)).thenReturn(Optional.empty());

        assertThrows(NoSuchElementException.class, () -> ingestionService.getDocumentContent(7L));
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
