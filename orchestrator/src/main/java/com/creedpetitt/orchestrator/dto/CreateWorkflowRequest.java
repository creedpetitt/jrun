package com.creedpetitt.orchestrator.dto;

import com.creedpetitt.orchestrator.model.WorkflowStep;

import java.util.List;

public record CreateWorkflowRequest(String id, List<WorkflowStep> steps) {}