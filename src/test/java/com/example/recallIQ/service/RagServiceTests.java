package com.example.recallIQ.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;

class RagServiceTests {

    @Test
    void coordinatesRetrievalAssemblyAndAnswerGeneration() {

        PassageRetriever retriever = mock(PassageRetriever.class);
        ContextAssembler assembler = mock(ContextAssembler.class);
        AnswerGenerator generator = mock(AnswerGenerator.class);
        RagService service = new RagService(retriever, assembler, generator);

        String question = "Teach Kafka";
        UUID workspaceId = UUID.randomUUID();
        List<Document> passages = List.of(new Document("Kafka notes"));
        String context = "SOURCE FILE: Kafka.odt\nKafka notes";
        String expectedAnswer = "## Kafka\nDetailed source-grounded answer";
        when(retriever.retrieve(question, workspaceId)).thenReturn(passages);
        when(assembler.assemble(passages)).thenReturn(context);
        when(generator.generate(question, context)).thenReturn(expectedAnswer);

        Map<String, Object> response = service.ask(question, workspaceId);

        assertEquals(question, response.get("question"));
        assertEquals(expectedAnswer, response.get("answer"));
        assertFalse(response.containsKey("sources"));
        verify(retriever).retrieve(question, workspaceId);
        verify(assembler).assemble(passages);
        verify(generator).generate(question, context);
    }

    @Test
    void returnsNotFoundWithoutGeneratingWhenNoPassagesMatch() {

        PassageRetriever retriever = mock(PassageRetriever.class);
        ContextAssembler assembler = mock(ContextAssembler.class);
        AnswerGenerator generator = mock(AnswerGenerator.class);
        RagService service = new RagService(retriever, assembler, generator);
        UUID workspaceId = UUID.randomUUID();
        when(retriever.retrieve("unknown topic", workspaceId)).thenReturn(List.of());

        Map<String, Object> response = service.ask("unknown topic", workspaceId);

        assertEquals("unknown topic", response.get("question"));
        assertEquals(true, String.valueOf(response.get("answer"))
                .contains("couldn't find relevant information"));
        verifyNoInteractions(assembler, generator);
    }
}