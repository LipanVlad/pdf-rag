package com.lipan.pdfrag.service;

import com.lipan.pdfrag.dto.DocumentUploadResponse;
import com.lipan.pdfrag.dto.PdfDocumentResponse;
import com.lipan.pdfrag.entity.PdfDocument;
import com.lipan.pdfrag.repository.PdfDocumentRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.pdf.PagePdfDocumentReader;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.core.io.InputStreamResource;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class IngestionService {
    private static final Logger log = LoggerFactory.getLogger(IngestionService.class);

    private final VectorStore vectorStore;
    private final PdfDocumentRepository pdfDocumentRepository;

    public IngestionService(VectorStore vectorStore, PdfDocumentRepository pdfDocumentRepository) {
        this.vectorStore = vectorStore;
        this.pdfDocumentRepository = pdfDocumentRepository;
    }

    private PdfDocumentResponse documentToDTO(PdfDocument document) {
        return new PdfDocumentResponse(
                document.getId(),
                document.getFileName(),
                document.getFileSize(),
                document.getUploadTimestamp(),
                document.getChunkCount()
        );
    }

    @Transactional
    public String deleteDocument(Long id) {
        pdfDocumentRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Document with id " + id + " not found"));
        vectorStore.delete("pdfDocumentId == " + id);
        pdfDocumentRepository.deleteById(id);
        return "Pdf with id: " + id + " has been deleted!";
    }

    public List<PdfDocumentResponse> getAllDocuments() {
        return pdfDocumentRepository.findAll()
                .stream()
                .map(this::documentToDTO)
                .toList();
    }

    public DocumentUploadResponse documentEmbedding(MultipartFile file) {
        List<Document> chunks = extractChunks(file);
        if (chunks.isEmpty()) {
            throw new IllegalArgumentException("PDF contains no extractable text: " + file.getOriginalFilename());
        }

        PdfDocument savedPdfDocument = pdfDocumentRepository.save(
                new PdfDocument(
                        file.getOriginalFilename(),
                        file.getSize(),
                        LocalDateTime.now(),
                        chunks.size()
                )
        );

        chunks.forEach(chunk -> {
            chunk.getMetadata().put("pdfDocumentId", savedPdfDocument.getId());
            chunk.getMetadata().put("pdfDocumentName", savedPdfDocument.getFileName());
        });

        try {
            vectorStore.accept(chunks);
        } catch (RuntimeException e) {
            log.error("Embedding failed for document id={}. Deleting saved pdf row.", savedPdfDocument.getId(), e);
            pdfDocumentRepository.deleteById(savedPdfDocument.getId());
            throw e;
        }

        return new DocumentUploadResponse(
                savedPdfDocument.getFileName(),
                chunks.size(),
                "Document successfully ingested with " + chunks.size() + " chunks."
        );
    }

    private List<Document> extractChunks(MultipartFile file) {
        try {
            Resource pdfResource = new InputStreamResource(file.getInputStream());
            PagePdfDocumentReader reader = new PagePdfDocumentReader(pdfResource);
            List<Document> pages = reader.read();

            TokenTextSplitter splitter = TokenTextSplitter.builder()
                    .withChunkSize(300)
                    .build();
            return splitter.apply(pages);
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid or unreadable PDF file: " + file.getOriginalFilename(), e);
        }
    }
}
