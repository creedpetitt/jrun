package com.creedpetitt.orchestrator.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Getter
@Setter
@Table(
        name = "workflow_run",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_workflow_run_idempotency",
                columnNames = {"workflow_id", "idempotency_key"}
        )
)
public class WorkflowRun {

    @Id
    private String runId;

    @Column(name = "idempotency_key")
    private String idempotencyKey;

    @Column(name = "workflow_id")
    private String workflowId;

    private int currentStep;

    private String status;

    private LocalDateTime startTime;

    private LocalDateTime endTime;

    private String input;

    private String finalOutput;
}
