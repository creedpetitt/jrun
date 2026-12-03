package com.creedpetitt.orchestrator.repository;

import com.creedpetitt.orchestrator.model.WorkflowRun;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface WorkflowRunRepository
        extends JpaRepository<WorkflowRun, String> {

    Optional<WorkflowRun> findByIdempotencyKey(String idempotencyKey);

    List<WorkflowRun> findByWorkflowId(String workflowId);

    List<WorkflowRun> findByStatus(String status);

    List<WorkflowRun> findByWorkflowIdAndStatus(String workflowId, String status);

    List<WorkflowRun> findAllByOrderByStartTimeDesc();

    Optional<WorkflowRun> findByWorkflowIdAndIdempotencyKey(
            String workflowId, String idempotencyKey);

    @Modifying
    @NativeQuery(value = """
        INSERT INTO workflow_run
            (run_id, workflow_id, idempotency_key, input, current_step, status, start_time)
        VALUES
            (:runId, :workflowId, :key, :input, :currentStep, :status, :startTime)
        ON CONFLICT (workflow_id, idempotency_key) DO NOTHING
        """)
    int insertIfNew(
            @Param("runId") String runId,
            @Param("workflowId") String workflowId,
            @Param("key") String key,
            @Param("input") String input,
            @Param("currentStep") int currentStep,
            @Param("status") String status,
            @Param("startTime") LocalDateTime startTime);
}
