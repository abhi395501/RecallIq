package com.example.recallIQ.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.client.ChatClient;

class GroundedAnswerGeneratorTests {

    @Test
    void generatesOneAnswerUsingOnlyAssembledSourceContext() {

        ChatClient.Builder builder = mock(ChatClient.Builder.class);
        ChatClient chatClient = mock(ChatClient.class);
        ChatClient.ChatClientRequestSpec request =
                mock(ChatClient.ChatClientRequestSpec.class);
        ChatClient.CallResponseSpec response =
                mock(ChatClient.CallResponseSpec.class);
        when(builder.build()).thenReturn(chatClient);
        when(chatClient.prompt()).thenReturn(request);
        when(request.system(any(String.class))).thenReturn(request);
        when(request.user(any(String.class))).thenReturn(request);
        when(request.call()).thenReturn(response);
        when(response.content()).thenReturn("One detailed grounded answer.");

        String context = "SOURCE FILE: Kafka.odt\nSOURCE CHUNKS: 2\nProducer code";
        String answer = new GroundedAnswerGenerator(builder)
                .generate("Teach Kafka", context);

        assertEquals("One detailed grounded answer.", answer);
        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(request).user(prompt.capture());
        assertTrue(prompt.getValue().contains(context));
        assertTrue(prompt.getValue().contains("Teach Kafka"));

        ArgumentCaptor<String> system = ArgumentCaptor.forClass(String.class);
        verify(request).system(system.capture());
        assertTrue(system.getValue().contains("Use only the supplied passages"));
    }
}