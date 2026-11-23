package com.example.recallIQ.service;


import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import javax.xml.XMLConstants;
import javax.xml.parsers.ParserConfigurationException;
import javax.xml.parsers.SAXParserFactory;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.xml.sax.Attributes;
import org.xml.sax.SAXException;
import org.xml.sax.helpers.DefaultHandler;
import org.springframework.stereotype.Component;

@Component
public class DocumentTextExtractor {

    private static final int MAX_ODT_CONTENT_SIZE = 20 * 1024 * 1024;
    private static final String TEXT_NAMESPACE =
            "urn:oasis:names:tc:opendocument:xmlns:text:1.0";

    public String extract(byte[] bytes, String filename)
            throws IOException {

        String lowerName = filename.toLowerCase(Locale.ROOT);

        if (lowerName.endsWith(".pdf")) {
            try (PDDocument pdf = Loader.loadPDF(bytes)) {
                return new PDFTextStripper().getText(pdf);
            }
        }

        if (lowerName.endsWith(".docx")) {
            try (XWPFDocument doc = new XWPFDocument(
                    new ByteArrayInputStream(bytes));
                 XWPFWordExtractor extractor =
                    new XWPFWordExtractor(doc)) {

                return extractor.getText();
            }
        }

        if (lowerName.endsWith(".odt")) {
            return extractOpenDocumentText(bytes);
        }

        if (lowerName.endsWith(".txt")
                || lowerName.endsWith(".md")
                || lowerName.endsWith(".markdown")) {

            return new String(bytes, StandardCharsets.UTF_8);
        }

        throw new IllegalArgumentException(
                "Supported formats: PDF, DOCX, ODT, TXT and Markdown.");
    }

    private String extractOpenDocumentText(byte[] bytes) throws IOException {

        try (ZipInputStream archive = new ZipInputStream(
                new ByteArrayInputStream(bytes))) {

            ZipEntry entry;
            while ((entry = archive.getNextEntry()) != null) {
                if (!"content.xml".equals(entry.getName())) {
                    archive.closeEntry();
                    continue;
                }

                ByteArrayOutputStream contentXml = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int contentSize = 0;
                int bytesRead;

                while ((bytesRead = archive.read(buffer)) != -1) {
                    contentSize += bytesRead;
                    if (contentSize > MAX_ODT_CONTENT_SIZE) {
                        throw new IOException(
                                "The ODT document content is too large to process.");
                    }
                    contentXml.write(buffer, 0, bytesRead);
                }

                SAXParserFactory parserFactory = SAXParserFactory.newInstance();
                parserFactory.setNamespaceAware(true);
                parserFactory.setXIncludeAware(false);
                parserFactory.setFeature(
                        XMLConstants.FEATURE_SECURE_PROCESSING, true);
                parserFactory.setFeature(
                        "http://apache.org/xml/features/disallow-doctype-decl",
                        true);
                parserFactory.setFeature(
                        "http://xml.org/sax/features/external-general-entities",
                        false);
                parserFactory.setFeature(
                        "http://xml.org/sax/features/external-parameter-entities",
                        false);

                OpenDocumentTextHandler handler =
                        new OpenDocumentTextHandler();
                parserFactory.newSAXParser().parse(
                        new ByteArrayInputStream(contentXml.toByteArray()),
                        handler);
                return handler.getText();
            }
        } catch (ParserConfigurationException | SAXException exception) {
            throw new IOException("Could not read ODT document content.", exception);
        }

        throw new IOException("Invalid ODT document: content.xml is missing.");
    }

    private static final class OpenDocumentTextHandler extends DefaultHandler {

        private final StringBuilder text = new StringBuilder();
        private int textBlockDepth;

        @Override
        public void startElement(
                String uri,
                String localName,
                String qualifiedName,
                Attributes attributes) {

            switch (localName) {
                case "p", "h" -> {
                    appendParagraphBreak();
                    textBlockDepth++;
                }
                case "line-break" -> text.append('\n');
                case "tab" -> text.append('\t');
                case "s" -> appendSpaces(
                        attributes.getValue(TEXT_NAMESPACE, "c"));
                default -> {
                }
            }
        }

        @Override
        public void characters(char[] characters, int start, int length) {
            if (textBlockDepth > 0) {
                text.append(characters, start, length);
            }
        }

        @Override
        public void endElement(
                String uri,
                String localName,
                String qualifiedName) {

            if ("p".equals(localName) || "h".equals(localName)) {
                textBlockDepth--;
                if (textBlockDepth == 0) {
                    appendParagraphBreak();
                }
            }
        }

        private void appendParagraphBreak() {
            if (!text.isEmpty() && text.charAt(text.length() - 1) != '\n') {
                text.append('\n');
            }
        }

        private void appendSpaces(String countAttribute) {
            int count = 1;
            if (countAttribute != null) {
                try {
                    count = Math.clamp(Integer.parseInt(countAttribute), 1, 1000);
                } catch (NumberFormatException ignored) {
                    count = 1;
                }
            }
            text.append(" ".repeat(count));
        }

        private String getText() {
            return text.toString()
                    .replaceAll("[\\t ]+\\n", "\n")
                    .replaceAll("\\n{3,}", "\n\n")
                    .trim();
        }
    }
}