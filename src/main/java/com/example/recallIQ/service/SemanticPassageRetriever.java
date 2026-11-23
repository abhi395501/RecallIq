package com.example.recallIQ.service;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Component;

@Component
public class SemanticPassageRetriever implements PassageRetriever {

    private static final Logger logger =
            LoggerFactory.getLogger(SemanticPassageRetriever.class);

    private static final int FOCUSED_TOP_K = 100;
    private static final int BROAD_TOP_K = 500;
    private static final int FOCUSED_SOURCE_LIMIT = 20;
    private static final int BROAD_SOURCE_LIMIT = 120;
    private static final double SIMILARITY_THRESHOLD = 0.20;

    private final VectorStore vectorStore;

    public SemanticPassageRetriever(VectorStore vectorStore) {
        this.vectorStore = vectorStore;
    }

    @Override
    public List<Document> retrieve(String question, UUID workspaceId) {

        boolean broadQuestion = isBroadQuestion(question);
        int topK = broadQuestion ? BROAD_TOP_K : FOCUSED_TOP_K;
        SearchRequest request = SearchRequest.builder()
                .query(question)
                .topK(topK)
                .similarityThreshold(SIMILARITY_THRESHOLD)
                .filterExpression("workspaceId == '" + workspaceId + "'")
                .build();

        List<Document> candidates = vectorStore.similaritySearch(request);
        if (candidates == null || candidates.isEmpty()) {
            logger.info("Semantic search found no passages for question length {}",
                    question.length());
            return List.of();
        }

        List<Document> selected = diversifyByUpload(
                candidates,
                broadQuestion ? BROAD_SOURCE_LIMIT : FOCUSED_SOURCE_LIMIT);
        logger.info("Semantic {} search returned {} candidates across {} uploads; selected {}",
                broadQuestion ? "broad-topic" : "focused",
                candidates.size(), countUploads(candidates), selected.size());
        return selected;
    }

    static boolean isBroadQuestion(String question) {

        return question.matches(
                "(?is).*\\b(teach|overview|everything|complete|full|entire|all)\\b.*");
    }

    static List<Document> diversifyByUpload(
            List<Document> candidates,
            int limit) {

        Map<String, ArrayDeque<Document>> byUpload = new LinkedHashMap<>();
        for (Document document : candidates) {
            String uploadId = String.valueOf(document.getMetadata()
                    .getOrDefault("documentId", document.getMetadata()
                            .getOrDefault("filename", "Unknown file")));
            byUpload.computeIfAbsent(uploadId, ignored -> new ArrayDeque<>())
                    .addLast(document);
        }

        List<Document> selected = new ArrayList<>();
        while (selected.size() < limit) {
            boolean addedInRound = false;
            for (ArrayDeque<Document> uploadCandidates : byUpload.values()) {
                if (!uploadCandidates.isEmpty() && selected.size() < limit) {
                    selected.add(uploadCandidates.removeFirst());
                    addedInRound = true;
                }
            }
            if (!addedInRound) {
                break;
            }
        }
        return selected;
    }

    private long countUploads(List<Document> documents) {

        return documents.stream()
                .map(document -> document.getMetadata().getOrDefault(
                        "documentId", document.getMetadata()
                                .getOrDefault("filename", "Unknown file")))
                .distinct()
                .count();
    }
}