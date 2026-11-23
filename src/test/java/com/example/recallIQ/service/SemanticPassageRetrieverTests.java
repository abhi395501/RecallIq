package com.example.recallIQ.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;

class SemanticPassageRetrieverTests {

    @Test
    void broadSemanticSearchBalancesPassagesAcrossUploads() {

        VectorStore vectorStore = mock(VectorStore.class);
        when(vectorStore.similaritySearch(any(SearchRequest.class)))
                .thenReturn(List.of(
                        document("A1", "Kafka-A.docx", "upload-a", 1),
                        document("A2", "Kafka-A.docx", "upload-a", 2),
                        document("B1", "Kafka-B.odt", "upload-b", 1),
                        document("C1", "Kafka-C.txt", "upload-c", 1)
                ));

        UUID workspaceId = UUID.randomUUID();
        List<Document> selected = new SemanticPassageRetriever(vectorStore)
                .retrieve("Teach Kafka", workspaceId);

        assertEquals(List.of("A1", "B1", "C1", "A2"),
                selected.stream().map(Document::getText).toList());
        org.mockito.ArgumentCaptor<SearchRequest> request =
                org.mockito.ArgumentCaptor.forClass(SearchRequest.class);
        org.mockito.Mockito.verify(vectorStore)
                .similaritySearch(request.capture());
        assertTrue(request.getValue().hasFilterExpression());
        assertTrue(request.getValue().toString().contains(workspaceId.toString()));
    }

    private Document document(
            String text,
            String filename,
            String documentId,
            int chunkIndex) {

        return new Document(text, Map.of(
                "filename", filename,
                "documentId", documentId,
                "chunkIndex", chunkIndex
        ));
    }
}