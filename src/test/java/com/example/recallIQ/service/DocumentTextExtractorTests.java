package com.example.recallIQ.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;

class DocumentTextExtractorTests {

    @Test
    void extractsParagraphsFromOdtContentXml() throws IOException {

        String contentXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <office:document-content
                    xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0"
                    xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0">
                  <office:body><office:text>
                    <text:h>Kafka offsets</text:h>
                    <text:p>Consumer <text:span>groups</text:span></text:p>
                  </office:text></office:body>
                </office:document-content>
                """;

        byte[] odtBytes = createOdt(contentXml);
        String extracted = new DocumentTextExtractor()
                .extract(odtBytes, "kafka-notes.odt");

        assertEquals("Kafka offsets\nConsumer groups", extracted);
    }

    @Test
    void extractsTextWhenOdtUsesDifferentNamespacePrefixes()
            throws IOException {

        String contentXml = """
                <?xml version="1.0" encoding="UTF-8"?>
                <o:document-content
                    xmlns:o="urn:oasis:names:tc:opendocument:xmlns:office:1.0"
                    xmlns:t="urn:oasis:names:tc:opendocument:xmlns:text:1.0">
                  <o:body><o:text>
                    <t:p>RecallIQ <t:s t:c="2"/>test</t:p>
                  </o:text></o:body>
                </o:document-content>
                """;

        byte[] odtBytes = createOdt(contentXml);
        String extracted = new DocumentTextExtractor()
                .extract(odtBytes, "alternate-prefixes.odt");

        assertEquals("RecallIQ   test", extracted);
    }

    private byte[] createOdt(String contentXml) throws IOException {

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ZipOutputStream archive = new ZipOutputStream(output)) {
            archive.putNextEntry(new ZipEntry("mimetype"));
            archive.write("application/vnd.oasis.opendocument.text"
                    .getBytes(StandardCharsets.UTF_8));
            archive.closeEntry();

            archive.putNextEntry(new ZipEntry("content.xml"));
            archive.write(contentXml.getBytes(StandardCharsets.UTF_8));
            archive.closeEntry();
        }
        return output.toByteArray();
    }
}