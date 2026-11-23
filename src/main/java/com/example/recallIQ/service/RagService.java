package com.example.recallIQ.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.stereotype.Service;

@Service
public class RagService {

    private static final Logger logger =
            LoggerFactory.getLogger(RagService.class);

    private final PassageRetriever passageRetriever;
    private final ContextAssembler contextAssembler;
    private final AnswerGenerator answerGenerator;

    public RagService(
            PassageRetriever passageRetriever,
            ContextAssembler contextAssembler,
            AnswerGenerator answerGenerator) {

        this.passageRetriever = passageRetriever;
        this.contextAssembler = contextAssembler;
        this.answerGenerator = answerGenerator;
    }

    public Map<String, Object> ask(String question, UUID workspaceId) {

        List<Document> passages = passageRetriever.retrieve(question, workspaceId);
        if (passages == null || passages.isEmpty()) {
            logger.info("No semantic passages found for a {}-character question",
                    question.length());
            return Map.of(
                    "question", question,
                    "answer",
                    "I couldn't find relevant information in your uploaded "
                    + "documents. Try rephrasing your question or uploading "
                    + "more relevant material."
            );
        }

        String sourceContext = contextAssembler.assemble(passages);
        if (sourceContext.isBlank()) {
            return Map.of(
                    "question", question,
                    "answer", "The retrieved passages did not contain readable text."
            );
        }

        String answer = answerGenerator.generate(question, sourceContext);
        return Map.of(
                "question", question,
                "answer", answer == null || answer.isBlank()
                        ? "No answer was generated from the retrieved passages."
                        : answer
        );
    }
}