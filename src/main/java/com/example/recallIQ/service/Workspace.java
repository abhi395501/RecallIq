package com.example.recallIQ.service;

import java.util.UUID;

public record Workspace(UUID id, Role role) {

    public enum Role {
        ADMIN,
        PUBLIC
    }
}
