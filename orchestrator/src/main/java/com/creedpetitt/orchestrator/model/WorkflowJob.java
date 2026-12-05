package com.creedpetitt.orchestrator.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Getter
@Setter
@Table(name = "workflow_job",
        indexes = {
                @Index(
                        name = "idx_job_status_created",
                        columnList = "status, created_at, id"
                )
        }
)
public class WorkflowJob {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(columnDefinition = "TEXT")
    private String result;

    @Column(columnDefinition = "TEXT")
    private String payload;

    private String workflowRunId;

    private String action;

    @Column(columnDefinition = "TEXT")
    private String endpointUrl;

    private Integer stepIndex;

    private String status; // PENDING, PROCESSING, COMPLETED, FAILED

    private String lockedBy; // For worker identification

    private String resultStatus; // SUCCESS, FAILED

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;

    private int retryCount = 0;

    private int maxRetries = 3;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
        updatedAt = LocalDateTime.now();
        if (status == null) {
            status = "PENDING";
        }
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = LocalDateTime.now();
    }
}
