package com.creedpetitt.orchestrator.config;

import com.creedpetitt.orchestrator.repository.WorkflowJobRepository;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class JobRecoveryInitializer {

    private final WorkflowJobRepository workflowJobRepo;

    public JobRecoveryInitializer(WorkflowJobRepository workflowJobRepo) {
        this.workflowJobRepo = workflowJobRepo;
    }

    @PostConstruct
    public void recoverJobs() {
        int count = workflowJobRepo.recoverInterruptedJobs();
        log.info("Recovered {} interrupted jobs", count);
    }
}