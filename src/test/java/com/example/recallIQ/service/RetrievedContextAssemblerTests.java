package com.example.recallIQ.service;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

class RetrievedContextAssemblerTests {

    @Test
    void ordersAndStitchesAdjacentChunksWithoutRepeatingOverlap() {

        Document second = document(
                "the complete message and then commits its offset",
                "KafkaNotes.odt", "upload-1", 2);
        Document first = document(
                "Kafka sends the event after it validates the complete message",
                "KafkaNotes.odt", "upload-1", 1);

        String context = new RetrievedContextAssembler()
                .assemble(List.of(second, first));

        assertTrue(context.contains("SOURCE FILE: KafkaNotes.odt"));
        assertTrue(context.contains("SOURCE CHUNKS: 1-2"));
        assertTrue(context.contains(
                "Kafka sends the event after it validates the complete message"
                        + " and then commits its offset"));
        assertTrue(!context.contains("complete message the complete message"));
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