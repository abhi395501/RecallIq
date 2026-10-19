package com.example.recallIQ.controller;


import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import com.example.recallIQ.service.DocumentIngestionService;

@RestController
@RequestMapping("/api/documents")
public class DocumentController {

    private final DocumentIngestionService ingestionService;
    private final JdbcTemplate jdbcTemplate;

    public DocumentController(
            DocumentIngestionService ingestionService,
            JdbcTemplate jdbcTemplate) {

        this.ingestionService = ingestionService;
        this.jdbcTemplate = jdbcTemplate;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<Map<String, Object>> upload(
            @RequestParam("file") MultipartFile file)
            throws Exception {

        Map<String, Object> result = ingestionService.ingest(file);

        return ResponseEntity.status(HttpStatus.CREATED).body(result);
    }

    @GetMapping
    public List<Map<String, Object>> listDocuments() {

        return jdbcTemplate.queryForList("""
                SELECT id, filename, content_type, size_bytes,
                       chunk_count, uploaded_at
                FROM knowledge_document
                ORDER BY uploaded_at DESC
                """);
    }
}