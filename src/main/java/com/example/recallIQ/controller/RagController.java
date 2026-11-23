package com.example.recallIQ.controller;


import java.util.Map;
import java.time.Duration;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.example.recallIQ.service.RagService;
import com.example.recallIQ.service.RateLimitService;
import com.example.recallIQ.service.Workspace;
import com.example.recallIQ.service.WorkspaceService;

@RestController
@RequestMapping("/api/rag")
public class RagController {

    private final RagService ragService;
    private final WorkspaceService workspaceService;
    private final RateLimitService rateLimitService;

    public RagController(
            RagService ragService,
            WorkspaceService workspaceService,
            RateLimitService rateLimitService) {
        this.ragService = ragService;
        this.workspaceService = workspaceService;
        this.rateLimitService = rateLimitService;
    }

    public record AskRequest(
            @NotBlank(message = "Question cannot be empty")
            @Size(max = 4000, message = "Question is too long")
            String question) {
    }

    @PostMapping("/ask")
    public ResponseEntity<Map<String, Object>> ask(
            @Valid @RequestBody AskRequest request,
            HttpServletRequest httpRequest,
            HttpServletResponse response) {

        Workspace workspace = workspaceService.resolve(httpRequest, response);
        Duration questionWindow = Duration.ofHours(1);
        if (workspace.role() == Workspace.Role.PUBLIC) {
            rateLimitService.consume(
                    "public-question-workspace",
                    workspace.id().toString(),
                    20,
                    questionWindow);
            rateLimitService.consume(
                    "public-question-client",
                    workspaceService.clientIdentity(httpRequest),
                    30,
                    questionWindow);
        } else {
            rateLimitService.consume(
                    "admin-question-workspace",
                    workspace.id().toString(),
                    120,
                    questionWindow);
        }
        return ResponseEntity.ok(
                ragService.ask(request.question().trim(), workspace.id())
        );
    }
}