package com.lipan.pdfrag.repository;

import com.lipan.pdfrag.entity.PdfFileContent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

public interface PdfFileContentRepository extends JpaRepository<PdfFileContent, Long> {
    Optional<PdfFileContent> findByDocumentId(Long documentId);

    @Transactional
    void deleteByDocumentId(Long documentId);
}
