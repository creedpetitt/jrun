package com.creedpetitt.jrun.client;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.List;

/**
 * Lightweight request and response DTOs matching the orchestrator REST API.
 */
public final class ApiModels {

    private ApiModels() {}

    public enum Role {
        ADMIN,
        USER,
        VIEWER
    }

    public record LoginRequest(String username, String password) {}

    public record CreateUserRequest(String username, String password, Role role) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record TokenResponse(String accessToken, String tokenType, long expiresInSeconds) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record WorkflowStep(String action, String url) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record WorkflowDefinition(String id, List<WorkflowStep> steps) {}

    public record TriggerWorkflowRequest(String input) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record WorkflowRun(
            String runId,
            String idempotencyKey,
            String workflowId,
            int currentStep,
            String status,
            String startTime,
            String endTime,
            String input,
            String finalOutput
    ) {}
}
