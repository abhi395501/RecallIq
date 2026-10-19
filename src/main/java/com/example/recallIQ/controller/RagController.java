package com.example.recallIQ.controller;


import java.util.Map;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.example.recallIQ.service.RagService;

@RestController
@RequestMapping("/api/rag")
public class RagController {

    private final RagService ragService;

    public RagController(RagService ragService) {
        this.ragService = ragService;
    }

    public record AskRequest(
            @NotBlank(message = "Question cannot be empty")
            @Size(max = 4000, message = "Question is too long")
            String question) {
    }

    @PostMapping("/ask")
    public ResponseEntity<Map<String, Object>> ask(
            @Valid @RequestBody AskRequest request) {

        return ResponseEntity.ok(
                ragService.ask(request.question().trim())
        );
    }
}