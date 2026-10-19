package com.example.recallIQ.service;

import java.util.List;

import org.springframework.ai.document.Document;

public interface PassageRetriever {

    List<Document> retrieve(String question);
}