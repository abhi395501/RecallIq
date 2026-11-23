package com.example.recallIQ.service;

public class WorkspaceLimitException extends RuntimeException {

    public WorkspaceLimitException(String message) {
        super(message);
    }
}
