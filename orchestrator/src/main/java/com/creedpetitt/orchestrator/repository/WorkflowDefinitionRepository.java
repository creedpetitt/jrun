package com.creedpetitt.orchestrator.repository;

import com.creedpetitt.orchestrator.model.WorkflowDefinition;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface WorkflowDefinitionRepository extends JpaRepository<WorkflowDefinition, String> {

    @Modifying
    @NativeQuery(value = """
        INSERT INTO workflow_definition (id, steps)
        VALUES (:id, CAST(:stepsJson AS jsonb))
        ON CONFLICT (id) DO NOTHING
        """)
    int insertIfNew(@Param("id") String id, @Param("stepsJson") String stepsJson);
}