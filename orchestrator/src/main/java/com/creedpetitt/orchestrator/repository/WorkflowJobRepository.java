package com.creedpetitt.orchestrator.repository;

import com.creedpetitt.orchestrator.model.WorkflowJob;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@Repository
public interface WorkflowJobRepository extends JpaRepository<WorkflowJob, Long> {
    @NativeQuery("""
        SELECT *
        FROM workflow_job
        WHERE status = 'PENDING'
        ORDER BY created_at, id
        LIMIT 1
        FOR UPDATE SKIP LOCKED
        """)
    Optional<WorkflowJob> findNextPendingJobForUpdate();

    @NativeQuery("""
    SELECT *
    FROM workflow_job
    WHERE status IN ('COMPLETED', 'FAILED')
    ORDER BY created_at, id
    LIMIT 32
    FOR UPDATE SKIP LOCKED
    """)
    List<WorkflowJob> findCompletedJobsForUpdate();

    @Transactional
    @Modifying
    @NativeQuery("""
    UPDATE workflow_job
    SET status = 'PENDING', locked_by = NULL
    WHERE status = 'PROCESSING'
    """)
    int recoverInterruptedJobs();
}
