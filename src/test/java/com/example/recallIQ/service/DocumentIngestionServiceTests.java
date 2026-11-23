package com.example.recallIQ.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;

class DocumentIngestionServiceTests {

    @Test
    void publicWorkspaceCannotUploadMoreThanThreeFiles() {

        DocumentTextExtractor textExtractor = mock(DocumentTextExtractor.class);
        TextChunker textChunker = mock(TextChunker.class);
        VectorStore vectorStore = mock(VectorStore.class);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        UUID workspaceId = UUID.randomUUID();
        Workspace workspace = new Workspace(
                workspaceId, Workspace.Role.PUBLIC);
        when(jdbcTemplate.queryForObject(
                anyString(), eq(UUID.class), eq(workspaceId)))
                .thenReturn(workspaceId);
        when(jdbcTemplate.queryForObject(
                anyString(), eq(Long.class), eq(workspaceId)))
                .thenReturn((long) WorkspaceService.PUBLIC_MAX_FILES);

        DocumentIngestionService service = new DocumentIngestionService(
                textExtractor, textChunker, vectorStore, jdbcTemplate);
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "resume.txt",
                "text/plain",
                "resume content".getBytes(StandardCharsets.UTF_8));

        WorkspaceLimitException exception = assertThrows(
                WorkspaceLimitException.class,
                () -> service.ingest(file, workspace));

        assertEquals(
                "This demo workspace has reached its 3-file limit. "
                        + "Sign in as Admin to upload files to your private library.",
                exception.getMessage());
        verify(jdbcTemplate).queryForObject(
                anyString(), eq(Long.class), eq(workspaceId));
        verifyNoInteractions(textExtractor, textChunker, vectorStore);
    }

    @Test
    void unsupportedFileIsRejectedBeforeWorkspaceOrAiServicesAreUsed() {

        DocumentTextExtractor textExtractor = mock(DocumentTextExtractor.class);
        TextChunker textChunker = mock(TextChunker.class);
        VectorStore vectorStore = mock(VectorStore.class);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        DocumentIngestionService service = new DocumentIngestionService(
                textExtractor, textChunker, vectorStore, jdbcTemplate);
        MockMultipartFile file = new MockMultipartFile(
                "file",
                "script.exe",
                "application/octet-stream",
                "not a supported document".getBytes(StandardCharsets.UTF_8));

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> service.ingest(file, new Workspace(
                        UUID.randomUUID(), Workspace.Role.PUBLIC)));

        assertEquals("Unsupported file type.", exception.getMessage());
        verifyNoInteractions(
                textExtractor, textChunker, vectorStore, jdbcTemplate);
    }

    @Test
    void emptyFileIsRejectedBeforeWorkspaceOrAiServicesAreUsed() {

        DocumentTextExtractor textExtractor = mock(DocumentTextExtractor.class);
        TextChunker textChunker = mock(TextChunker.class);
        VectorStore vectorStore = mock(VectorStore.class);
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        DocumentIngestionService service = new DocumentIngestionService(
                textExtractor, textChunker, vectorStore, jdbcTemplate);
        MockMultipartFile file = new MockMultipartFile(
                "file", "empty.txt", "text/plain", new byte[0]);

        IllegalArgumentException exception = assertThrows(
                IllegalArgumentException.class,
                () -> service.ingest(file, new Workspace(
                        UUID.randomUUID(), Workspace.Role.PUBLIC)));

        assertEquals("Please upload a non-empty file.", exception.getMessage());
        verifyNoInteractions(
                textExtractor, textChunker, vectorStore, jdbcTemplate);
    }
}
