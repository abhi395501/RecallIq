package com.example.recallIQ.service;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Component;

@Component
public class GroundedAnswerGenerator implements AnswerGenerator {

    private final ChatClient chatClient;

    public GroundedAnswerGenerator(ChatClient.Builder chatClientBuilder) {
        this.chatClient = chatClientBuilder.build();
    }

    @Override
    public String generate(String question, String sourceContext) {

        String systemPrompt = """
                You are a precise tutor answering from the user's uploaded notes.
                Use only the supplied passages. Do not add outside facts or
                answer a question that appears in the notes unless the notes
                also contain its answer.

                Write one detailed, coherent answer to the user's request.
                For broad requests such as "teach me", cover all relevant
                retrieved material across the supplied files. Group by the
                topics actually present; do not force absent sections. Include
                related questions as questions and mark them unanswered if no
                answer passage is supplied. Mention disagreements or gaps
                rather than resolving them from outside knowledge.

                Preserve code identifiers and behavior. Put code in fenced
                code blocks, and cite source filenames and chunk numbers for
                each topic. Do not return a separate raw source dump.
                """;

        String userPrompt = """
                QUESTION:
                %s

                RETRIEVED NOTES:
                %s

                Give one comprehensive, well-structured answer using these
                notes only. Cite every topic with its source file and chunks.
                """.formatted(question, sourceContext);

        return chatClient.prompt()
                .system(systemPrompt)
                .user(userPrompt)
                .call()
                .content();
    }
}