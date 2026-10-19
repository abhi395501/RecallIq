package com.example.recallIQ.service;

import java.util.List;

import org.springframework.ai.document.Document;

public interface ContextAssembler {

    String assemble(List<Document> passages);
}