package com.example.recallIQ.controller;


import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import com.example.recallIQ.service.DocumentIngestionService;
import com.example.recallIQ.service.RateLimitService;
import com.example.recallIQ.service.Workspace;
import com.example.recallIQ.service.WorkspaceService;

@RestController
@RequestMapping("/api/documents")
public class DocumentController {

    private final DocumentIngestionService ingestionService;
    private final JdbcTemplate jdbcTemplate;
    private final WorkspaceService workspaceService;
    private final RateLimitService rateLimitService;

    public DocumentController(
            DocumentIngestionService ingestionService,
            JdbcTemplate jdbcTemplate,
            WorkspaceService workspaceService,
            RateLimitService rateLimitService) {

        this.ingestionService = ingestionService;
        this.jdbcTemplate = jdbcTemplate;
        this.workspaceService = workspaceService;
        this.rateLimitService = rateLimitService;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, Object>> upload(
            @RequestParam("file") MultipartFile file,
            HttpServletRequest request,
            HttpServletResponse response)
            throws Exception {

        Workspace workspace = workspaceService.resolve(request, response);
        if (workspace.role() == Workspace.Role.PUBLIC) {
            rateLimitService.consume(
                    "public-upload-client",
                    workspaceService.clientIdentity(request),
                    10,
                    java.time.Duration.ofHours(1));
        }
        Map<String, Object> result = ingestionService.ingest(file, workspace);

        return ResponseEntity.status(HttpStatus.CREATED).body(result);
    }

    @GetMapping
    public List<Map<String, Object>> listDocuments(
            HttpServletRequest request,
            HttpServletResponse response) {

        Workspace workspace = workspaceService.resolve(request, response);
        return jdbcTemplate.queryForList("""
                SELECT id, filename, content_type, size_bytes,
                       chunk_count, uploaded_at
                FROM knowledge_document
                WHERE workspace_id = ?
                ORDER BY uploaded_at DESC
                """,
                workspace.id());
    }
}