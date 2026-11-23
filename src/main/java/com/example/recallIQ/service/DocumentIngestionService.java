package com.example.recallIQ.service;


import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

@Service
public class DocumentIngestionService {

    private final DocumentTextExtractor textExtractor;
    private final TextChunker textChunker;
    private final VectorStore vectorStore;
    private final JdbcTemplate jdbcTemplate;

    public DocumentIngestionService(
            DocumentTextExtractor textExtractor,
            TextChunker textChunker,
            VectorStore vectorStore,
            JdbcTemplate jdbcTemplate) {

        this.textExtractor = textExtractor;
        this.textChunker = textChunker;
        this.vectorStore = vectorStore;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public Map<String, Object> ingest(MultipartFile file, Workspace workspace)
            throws IOException {

        validate(file);
        enforceWorkspaceLimit(workspace);

        String filename = sanitizeFilename(file.getOriginalFilename());

        byte[] bytes = file.getBytes();

        // Step 1: Extract text.
        String extractedText = textExtractor.extract(bytes, filename);

        if (extractedText == null || extractedText.isBlank()) {
            throw new IllegalArgumentException(
                    "No readable text was found in the document. "
                    + "Scanned PDFs may require OCR.");
        }

        // Step 2: Split text into chunks.
        List<String> chunks = textChunker.chunk(extractedText);

        if (chunks.isEmpty()) {
            throw new IllegalArgumentException(
                    "The document contains no indexable text.");
        }

        UUID documentId = UUID.randomUUID();

        // Step 3: Prepare each chunk and its metadata.
        List<Document> vectorDocuments = new ArrayList<>();

        for (int i = 0; i < chunks.size(); i++) {

            Map<String, Object> metadata = new HashMap<>();

            metadata.put("documentId", documentId.toString());
            metadata.put("filename", filename);
            metadata.put("chunkIndex", i);
            metadata.put("source", filename);
            metadata.put("workspaceId", workspace.id().toString());

            Document chunkDocument =
                    new Document(chunks.get(i), metadata);

            vectorDocuments.add(chunkDocument);
        }

        // Step 4: Generate embeddings and store chunks in pgvector.
        // Spring AI's VectorStore integration handles this.
        vectorStore.add(vectorDocuments);

        // Step 5: Store document-level information for the library UI.
        jdbcTemplate.update("""
                INSERT INTO knowledge_document
                    (id, filename, content_type, size_bytes, chunk_count,
                     workspace_id)
                VALUES (?, ?, ?, ?, ?, ?)
                """,
                documentId,
                filename,
                file.getContentType(),
                file.getSize(),
                chunks.size(),
                workspace.id()
        );

        // Step 6: Return upload information.
        return Map.of(
                "documentId", documentId.toString(),
                "filename", filename,
                "sizeBytes", file.getSize(),
                "chunkCount", chunks.size(),
                "status", "INDEXED"
        );
    }

    private void validate(MultipartFile file) {

        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException(
                    "Please upload a non-empty file.");
        }

        if (file.getSize() > WorkspaceService.MAX_FILE_SIZE_BYTES) {
            throw new IllegalArgumentException(
                    "Maximum file size is 10 MB.");
        }

        sanitizeFilename(file.getOriginalFilename());
    }

    private void enforceWorkspaceLimit(Workspace workspace) {

        if (workspace.role() == Workspace.Role.PUBLIC) {
            jdbcTemplate.queryForObject("""
                    SELECT id
                    FROM recalliq_workspace
                    WHERE id = ?
                    FOR UPDATE
                    """,
                    UUID.class,
                    workspace.id());

            Long documentCount = jdbcTemplate.queryForObject("""
                    SELECT COUNT(*)
                    FROM knowledge_document
                    WHERE workspace_id = ?
                    """,
                    Long.class,
                    workspace.id());
            if (documentCount >= WorkspaceService.PUBLIC_MAX_FILES) {
                throw new WorkspaceLimitException(
                        "This demo workspace has reached its 3-file limit. "
                        + "Sign in as Admin to upload files to your private library.");
            }
        }
    }

    private String sanitizeFilename(String originalFilename) {

        if (originalFilename == null || originalFilename.isBlank()) {
            throw new IllegalArgumentException(
                    "A filename is required.");
        }

        // Do not trust any directory path supplied by the client.
        String filename = originalFilename.replace('\\', '/');
        filename = filename.substring(filename.lastIndexOf('/') + 1);

        if (!filename.matches(
            "(?i).+\\.(pdf|docx|odt|txt|md|markdown)")) {
            throw new IllegalArgumentException(
                    "Unsupported file type.");
        }

        if (filename.length() > 255) {
            throw new IllegalArgumentException(
                    "Filename must be 255 characters or fewer.");
        }

        return filename;
    }
}