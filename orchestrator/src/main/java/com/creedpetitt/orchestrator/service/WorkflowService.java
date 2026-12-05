package com.creedpetitt.orchestrator.service;

import com.creedpetitt.orchestrator.dto.CreateWorkflowRequest;
import com.creedpetitt.orchestrator.dto.TriggerWorkflowRequest;
import com.creedpetitt.orchestrator.exception.ResourceNotFoundException;
import com.creedpetitt.orchestrator.model.WorkflowDefinition;
import com.creedpetitt.orchestrator.model.WorkflowJob;
import com.creedpetitt.orchestrator.model.WorkflowRun;
import com.creedpetitt.orchestrator.model.WorkflowStep;
import com.creedpetitt.orchestrator.repository.WorkflowDefinitionRepository;
import com.creedpetitt.orchestrator.repository.WorkflowJobRepository;
import com.creedpetitt.orchestrator.repository.WorkflowRunRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.DependsOn;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.net.URI;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Slf4j
@Service
@DependsOn("jobRecoveryInitializer")
public class WorkflowService {

    private final WorkflowDefinitionRepository workflowRepo;
    private final WorkflowRunRepository workflowRunRepo;
    private final WorkflowJobRepository workflowJobRepo;
    private final ObjectMapper objectMapper;

    public WorkflowService(
            WorkflowDefinitionRepository workflowRepo,
            WorkflowRunRepository workflowRunRepo,
            WorkflowJobRepository workflowJobRepo,
            ObjectMapper objectMapper) {
        this.workflowRepo = workflowRepo;
        this.workflowRunRepo = workflowRunRepo;
        this.workflowJobRepo = workflowJobRepo;
        this.objectMapper = objectMapper;
    }

    @Transactional
    @PreAuthorize("hasAnyAuthority('SCOPE_ADMIN', 'SCOPE_USER')")
    public String createWorkflow(CreateWorkflowRequest req) {
        List<WorkflowStep> steps = req.steps();
        if (steps == null || steps.isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, "Provide at least one step");
        }

        for (WorkflowStep step : steps) {
            if (step == null || step.action() == null || step.action().isBlank()
                    || !isHttpUrl(step.url())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Each step needs a nonblank action and an absolute HTTP or HTTPS URL");
            }
        }

        String stepsJson = objectMapper.valueToTree(steps).toString();
        if (workflowRepo.insertIfNew(req.id(), stepsJson) == 0) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "Workflow ID already exists: " + req.id());
        }

        return req.id();
    }

    @Transactional
    @PreAuthorize("hasAnyAuthority('SCOPE_ADMIN', 'SCOPE_USER')")
    public String triggerWorkflow(String id, TriggerWorkflowRequest req, String idempotencyKey) {
        String key = idempotencyKey == null || idempotencyKey.isBlank()
                ? null
                : idempotencyKey;

        WorkflowDefinition workflow = getWorkflow(id);
        WorkflowRun run = initializeWorkflowRun(
                UUID.randomUUID().toString(), id, req.input(), key);

        int inserted = workflowRunRepo.insertIfNew(
                run.getRunId(), run.getWorkflowId(), run.getIdempotencyKey(),
                run.getInput(), run.getCurrentStep(), run.getStatus(), run.getStartTime());

        if (inserted == 0) {
            return workflowRunRepo.findByWorkflowIdAndIdempotencyKey(id, key)
                    .orElseThrow(() -> new IllegalStateException("Existing workflow run not found"))
                    .getRunId();
        }

        createWorkflowJob(run, workflow.getSteps().getFirst(), req.input());
        return run.getRunId();
    }

    @PreAuthorize("hasAnyAuthority('SCOPE_ADMIN', 'SCOPE_USER', 'SCOPE_VIEWER')")
    public List<WorkflowDefinition> getAllWorkflows() {
        return workflowRepo.findAll();
    }

    @PreAuthorize("hasAnyAuthority('SCOPE_ADMIN', 'SCOPE_USER', 'SCOPE_VIEWER')")
    public WorkflowDefinition getWorkflow(String id) {
        return workflowRepo.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Workflow definition not found: " + id));
    }

    @PreAuthorize("hasAnyAuthority('SCOPE_ADMIN', 'SCOPE_USER', 'SCOPE_VIEWER')")
    public List<WorkflowRun> getRuns(String workflowId, String status) {
        if (workflowId != null && status != null) {
            return workflowRunRepo.findByWorkflowIdAndStatus(workflowId, status);
        } else if (workflowId != null) {
            return workflowRunRepo.findByWorkflowId(workflowId);
        } else if (status != null) {
            return workflowRunRepo.findByStatus(status);
        } else {
            return workflowRunRepo.findAllByOrderByStartTimeDesc();
        }
    }

    @PreAuthorize("hasAnyAuthority('SCOPE_ADMIN', 'SCOPE_USER', 'SCOPE_VIEWER')")
    public WorkflowRun getRunStatus(String runId) {
        return workflowRunRepo.findById(runId)
                .orElseThrow(() -> new ResourceNotFoundException("Workflow run not found: " + runId));
    }

    public boolean validateRun(WorkflowRun run, String jobId) {
        if (run == null) {
            log.error("Workflow run not found in Database for job: {}", jobId);
            return false;
        }
        return "RUNNING".equals(run.getStatus());
    }

    @Transactional
    public Optional<WorkflowJob> claimPendingJob() {
        return workflowJobRepo.findNextPendingJobForUpdate().map(job -> {
            job.setStatus("PROCESSING");
            return job;
        });
    }

    @Transactional
    public void recordJobResult(Long jobId, String result, String resultStatus) {
        WorkflowJob job = workflowJobRepo.findById(jobId)
                .orElseThrow(() -> new ResourceNotFoundException("Job not found: " + jobId));

        if (!"PROCESSING".equals(job.getStatus())) {
            throw new IllegalStateException("Job is not processing: " + jobId);
        }

        job.setResult(result);
        job.setResultStatus(resultStatus);
        job.setStatus("COMPLETED");
    }

    @Scheduled(fixedDelay = 500)
    @Transactional
    public void pollForCompletedJobs() {
        for (WorkflowJob job : workflowJobRepo.findCompletedJobsForUpdate()) {
            processJobResult(job);
        }
    }

    private void processJobResult(WorkflowJob job) {
        WorkflowRun run = workflowRunRepo.findById(job.getWorkflowRunId())
                .orElse(null);
                
        if (!validateRun(run, job.getWorkflowRunId())) {
            return;
        }

        String workflowId = run.getWorkflowId();
        WorkflowDefinition workflow = workflowRepo.findById(workflowId)
                .orElseThrow(() -> new ResourceNotFoundException("Workflow definition not found for run: " + workflowId));

        if ("FAILED".equals(job.getResultStatus())) {
            if (job.getRetryCount() < job.getMaxRetries()) {
                // Retry
                job.setRetryCount(job.getRetryCount() + 1);
                job.setStatus("PENDING");
                job.setResult(null);
                job.setResultStatus(null);
                job.setLockedBy(null);
                workflowJobRepo.save(job);
                log.warn("Job failed, retrying. Run: {}, Action: {}, Attempt: {}/{}",
                        run.getRunId(), job.getAction(), job.getRetryCount(), job.getMaxRetries());

            } else {
                job.setStatus("DEAD_LETTER");
                workflowJobRepo.save(job);
                handleWorkflowFailure(run, job.getResult());
            }
        } else {
            int totalSteps = workflow.getSteps().size();
            if (run.getCurrentStep() >= totalSteps - 1) {
                handleWorkflowCompletion(run, job.getResult());
            } else {
                handleNextStep(run, workflow, job.getResult());
            }
            job.setStatus("SUCCEEDED");
            job.setLockedBy(null);
            workflowJobRepo.save(job);
        }
    }

    private WorkflowRun initializeWorkflowRun(String runId, String workflowId, String input, String idempotencyKey) {
        WorkflowRun run = new WorkflowRun();
        run.setRunId(runId);
        run.setWorkflowId(workflowId);
        run.setCurrentStep(0);
        run.setStatus("RUNNING");
        run.setStartTime(LocalDateTime.now());
        run.setInput(input);
        run.setIdempotencyKey(idempotencyKey);
        return run;
    }

    private void createWorkflowJob(WorkflowRun run, WorkflowStep step, String payload) {
        WorkflowJob job = new WorkflowJob();
        job.setWorkflowRunId(run.getRunId());
        job.setStepIndex(run.getCurrentStep());
        job.setAction(step.action());
        job.setEndpointUrl(step.url());
        job.setPayload(payload);
        job.setStatus("PENDING");
        workflowJobRepo.save(job);
        log.info("Created workflow job for action: {}", step.action());
    }

    private void handleNextStep(WorkflowRun run, WorkflowDefinition workflow, String currentResult) {
        run.setCurrentStep(run.getCurrentStep() + 1);
        workflowRunRepo.save(run);

        WorkflowStep step = workflow.getSteps().get(run.getCurrentStep());
        createWorkflowJob(run, step, currentResult);
    }

    private void handleWorkflowFailure(WorkflowRun run, String errorResult) {
        run.setStatus("FAILED");
        run.setEndTime(LocalDateTime.now());
        run.setFinalOutput(errorResult);
        
        workflowRunRepo.save(run);
        log.error("Workflow failed: {} with error: {}", run.getRunId(), errorResult);
    }

    private void handleWorkflowCompletion(WorkflowRun run, String finalResult) {
        run.setStatus("COMPLETE");
        run.setEndTime(LocalDateTime.now());
        run.setFinalOutput(finalResult);
        
        workflowRunRepo.save(run);
        log.info("Workflow completed: {}", run.getRunId());
    }

    private boolean isHttpUrl(String url) {
        if (url == null || url.isBlank()) {
            return false;
        }

        try {
            URI uri = URI.create(url);
            return uri.getHost() != null
                    && ("http".equalsIgnoreCase(uri.getScheme())
                    || "https".equalsIgnoreCase(uri.getScheme()));
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}