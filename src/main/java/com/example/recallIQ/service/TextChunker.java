package com.example.recallIQ.service;


import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

@Component
public class TextChunker {

    private static final int CHUNK_SIZE = 1200;
    private static final int OVERLAP = 200;

    public List<String> chunk(String text) {

        List<String> chunks = new ArrayList<>();

        if (text == null || text.isBlank()) {
            return chunks;
        }

        // Normalize excessive whitespace.
        String cleaned = text
                .replace("\r\n", "\n")
                .replaceAll("[\\t ]+", " ")
                .trim();

        int start = 0;

        while (start < cleaned.length()) {

            int end = Math.min(
                    start + CHUNK_SIZE,
                    cleaned.length()
            );

            String chunk = cleaned.substring(start, end).trim();

            if (!chunk.isBlank()) {
                chunks.add(chunk);
            }

            if (end == cleaned.length()) {
                break;
            }

            // Keep some text from the previous chunk.
            // This helps preserve context at boundaries.
            start = end - OVERLAP;
        }

        return chunks;
    }
}