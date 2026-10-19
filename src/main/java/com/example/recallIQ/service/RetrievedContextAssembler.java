package com.example.recallIQ.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.ai.document.Document;
import org.springframework.stereotype.Component;

@Component
public class RetrievedContextAssembler implements ContextAssembler {

    private static final Pattern BACKTICK_RUN = Pattern.compile("`+");

    @Override
    public String assemble(List<Document> documents) {

        Map<Source, List<Passage>> passagesBySource = new LinkedHashMap<>();
        Set<String> seenChunks = new HashSet<>();

        for (Document document : documents) {
            String text = document.getText();
            if (text == null || text.isBlank()) {
                continue;
            }

            Map<String, Object> metadata = document.getMetadata();
            String filename = String.valueOf(
                    metadata.getOrDefault("filename", "Unknown file"));
            String documentId = String.valueOf(
                    metadata.getOrDefault("documentId", filename));
            String chunkIndex = String.valueOf(
                    metadata.getOrDefault("chunkIndex", "Unknown"));
            String duplicateKey = filename + "\n" + chunkIndex + "\n"
                    + text.replaceAll("\\s+", " ").strip();
            if (!seenChunks.add(duplicateKey)) {
                continue;
            }

            Source source = new Source(filename, documentId);
            passagesBySource.computeIfAbsent(source, ignored -> new ArrayList<>())
                    .add(new Passage(chunkIndex, parseChunkIndex(chunkIndex), text));
        }

        Map<String, Long> uploadsPerFilename = passagesBySource.keySet().stream()
                .collect(java.util.stream.Collectors.groupingBy(
                        Source::filename, java.util.stream.Collectors.counting()));
        StringBuilder context = new StringBuilder();

        for (Map.Entry<Source, List<Passage>> entry : passagesBySource.entrySet()) {
            List<Passage> ordered = entry.getValue();
            ordered.sort(Comparator.comparingInt(Passage::order)
                    .thenComparing(Passage::chunkIndex));
            List<Passage> merged = mergeAdjacent(ordered);

            String label = entry.getKey().filename();
            if (uploadsPerFilename.getOrDefault(label, 0L) > 1) {
                String uploadId = entry.getKey().documentId();
                label += " (upload " + uploadId.substring(0,
                        Math.min(8, uploadId.length())) + ")";
            }
            appendBlock(context, "SOURCE FILE: " + label);
            for (Passage passage : merged) {
                appendBlock(context, "SOURCE CHUNKS: " + passage.chunkIndex()
                        + "\n" + passage.text());
            }
        }
        return context.toString();
    }

    static String mergeChunkText(String previous, String next) {

        int maxOverlap = Math.min(200, Math.min(previous.length(), next.length()));
        for (int overlap = maxOverlap; overlap >= 20; overlap--) {
            if (previous.regionMatches(previous.length() - overlap,
                    next, 0, overlap)) {
                return previous + next.substring(overlap);
            }
        }
        return previous + "\n" + next;
    }

    private static List<Passage> mergeAdjacent(List<Passage> ordered) {

        List<Passage> merged = new ArrayList<>();
        for (Passage next : ordered) {
            if (merged.isEmpty()) {
                merged.add(next);
                continue;
            }

            Passage previous = merged.get(merged.size() - 1);
            if (previous.order() != Integer.MAX_VALUE
                    && next.order() == previous.order() + 1) {
                merged.set(merged.size() - 1, new Passage(
                        previous.chunkIndex() + "-" + next.chunkIndex(),
                        previous.order(),
                        mergeChunkText(previous.text(), next.text())));
            } else {
                merged.add(next);
            }
        }
        return merged;
    }

    private static int parseChunkIndex(String chunkIndex) {

        try {
            return Integer.parseInt(chunkIndex);
        } catch (NumberFormatException exception) {
            return Integer.MAX_VALUE;
        }
    }

    private static String codeFence(String text) {

        int longestRun = 0;
        Matcher matcher = BACKTICK_RUN.matcher(text);
        while (matcher.find()) {
            longestRun = Math.max(longestRun, matcher.group().length());
        }
        return "`".repeat(Math.max(3, longestRun + 1));
    }

    private static void appendBlock(StringBuilder context, String block) {

        if (!context.isEmpty()) {
            context.append("\n\n");
        }
        context.append(block);
    }

    private record Source(String filename, String documentId) {
    }

    private record Passage(String chunkIndex, int order, String text) {
    }
}