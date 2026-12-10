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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WorkflowServiceTest {

    @Mock
    private WorkflowDefinitionRepository workflowRepo;

    @Mock
    private WorkflowRunRepository workflowRunRepo;

    @Mock
    private WorkflowJobRepository workflowJobRepo;

    private WorkflowService workflowService;

    @BeforeEach
    void setUp() {
        workflowService = new WorkflowService(
                workflowRepo,
                workflowRunRepo,
                workflowJobRepo,
                new ObjectMapper()
        );
    }

    private WorkflowDefinition sampleDefinition(String id, WorkflowStep... steps) {
        WorkflowDefinition def = new WorkflowDefinition();
        def.setId(id);
        def.setSteps(List.of(steps));
        return def;
    }

    @Nested
    class CreateWorkflow {

        @Test
        void shouldCreateWorkflowWhenValid() {
            var steps = List.of(
                    new WorkflowStep("fetch", "https://example.com/fetch"),
                    new WorkflowStep("save", "http://localhost:9000/save")
            );
            var req = new CreateWorkflowRequest("order-flow", steps);

            when(workflowRepo.insertIfNew(eq("order-flow"), anyString())).thenReturn(1);

            String id = workflowService.createWorkflow(req);

            assertEquals("order-flow", id);
            ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
            verify(workflowRepo).insertIfNew(eq("order-flow"), jsonCaptor.capture());
            assertTrue(jsonCaptor.getValue().contains("\"action\":\"fetch\""));
            assertTrue(jsonCaptor.getValue().contains("\"url\":\"https://example.com/fetch\""));
        }

        @Test
        void shouldRejectEmptyOrNullSteps() {
            var emptyReq = new CreateWorkflowRequest("empty", List.of());
            var nullReq = new CreateWorkflowRequest("null-steps", null);

            ResponseStatusException emptyEx = assertThrows(
                    ResponseStatusException.class,
                    () -> workflowService.createWorkflow(emptyReq)
            );
            ResponseStatusException nullEx = assertThrows(
                    ResponseStatusException.class,
                    () -> workflowService.createWorkflow(nullReq)
            );

            assertEquals(HttpStatus.BAD_REQUEST, emptyEx.getStatusCode());
            assertEquals(HttpStatus.BAD_REQUEST, nullEx.getStatusCode());
            verifyNoInteractions(workflowRepo);
        }

        @Test
        void shouldRejectInvalidStepActionOrNonHttpUrl() {
            var badAction = new CreateWorkflowRequest(
                    "bad-action",
                    List.of(new WorkflowStep("  ", "https://example.com/step"))
            );
            var badScheme = new CreateWorkflowRequest(
                    "bad-scheme",
                    List.of(new WorkflowStep("step1", "ftp://example.com/step"))
            );
            var relativeUrl = new CreateWorkflowRequest(
                    "relative",
                    List.of(new WorkflowStep("step1", "/just/a/path"))
            );

            assertEquals(HttpStatus.BAD_REQUEST, assertThrows(
                    ResponseStatusException.class,
                    () -> workflowService.createWorkflow(badAction)
            ).getStatusCode());

            assertEquals(HttpStatus.BAD_REQUEST, assertThrows(
                    ResponseStatusException.class,
                    () -> workflowService.createWorkflow(badScheme)
            ).getStatusCode());

            assertEquals(HttpStatus.BAD_REQUEST, assertThrows(
                    ResponseStatusException.class,
                    () -> workflowService.createWorkflow(relativeUrl)
            ).getStatusCode());

            verifyNoInteractions(workflowRepo);
        }

        @Test
        void shouldThrowConflictWhenWorkflowIdAlreadyExists() {
            var req = new CreateWorkflowRequest(
                    "dup-flow",
                    List.of(new WorkflowStep("step1", "https://example.com/step"))
            );
            when(workflowRepo.insertIfNew(eq("dup-flow"), anyString())).thenReturn(0);

            ResponseStatusException ex = assertThrows(
                    ResponseStatusException.class,
                    () -> workflowService.createWorkflow(req)
            );

            assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());
        }
    }

    @Nested
    class TriggerWorkflow {

        @Test
        void shouldCreateRunAndInitialPendingJob() {
            var def = sampleDefinition("wf-1",
                    new WorkflowStep("step-zero", "https://example.com/0"),
                    new WorkflowStep("step-one", "https://example.com/1"));

            when(workflowRepo.findById("wf-1")).thenReturn(Optional.of(def));
            when(workflowRunRepo.insertIfNew(
                    anyString(), eq("wf-1"), eq("idem-123"), eq("{\"x\":1}"),
                    eq(0), eq("RUNNING"), any()))
                    .thenReturn(1);

            String runId = workflowService.triggerWorkflow(
                    "wf-1", new TriggerWorkflowRequest("{\"x\":1}"), "idem-123");

            assertNotNull(runId);

            ArgumentCaptor<WorkflowJob> jobCaptor = ArgumentCaptor.forClass(WorkflowJob.class);
            verify(workflowJobRepo).save(jobCaptor.capture());

            WorkflowJob job = jobCaptor.getValue();
            assertEquals(runId, job.getWorkflowRunId());
            assertEquals(0, job.getStepIndex());
            assertEquals("step-zero", job.getAction());
            assertEquals("https://example.com/0", job.getEndpointUrl());
            assertEquals("{\"x\":1}", job.getPayload());
            assertEquals("PENDING", job.getStatus());
        }

        @Test
        void shouldNormalizeBlankIdempotencyKeyToNull() {
            var def = sampleDefinition("wf-1", new WorkflowStep("s0", "https://example.com/0"));
            when(workflowRepo.findById("wf-1")).thenReturn(Optional.of(def));
            when(workflowRunRepo.insertIfNew(
                    anyString(), eq("wf-1"), isNull(), eq("in"), eq(0), eq("RUNNING"), any()))
                    .thenReturn(1);

            workflowService.triggerWorkflow("wf-1", new TriggerWorkflowRequest("in"), "   ");

            verify(workflowRunRepo).insertIfNew(
                    anyString(), eq("wf-1"), isNull(), eq("in"), eq(0), eq("RUNNING"), any());
        }

        @Test
        void shouldReturnExistingRunIdOnIdempotencyCollisionWithoutCreatingJob() {
            var def = sampleDefinition("wf-1", new WorkflowStep("s0", "https://example.com/0"));
            var existingRun = new WorkflowRun();
            existingRun.setRunId("existing-run-42");

            when(workflowRepo.findById("wf-1")).thenReturn(Optional.of(def));
            when(workflowRunRepo.insertIfNew(
                    anyString(), eq("wf-1"), eq("idem-1"), any(), eq(0), eq("RUNNING"), any()))
                    .thenReturn(0);
            when(workflowRunRepo.findByWorkflowIdAndIdempotencyKey("wf-1", "idem-1"))
                    .thenReturn(Optional.of(existingRun));

            String runId = workflowService.triggerWorkflow(
                    "wf-1", new TriggerWorkflowRequest("payload"), "idem-1");

            assertEquals("existing-run-42", runId);
            verifyNoInteractions(workflowJobRepo);
        }

        @Test
        void shouldThrowWhenWorkflowNotFound() {
            when(workflowRepo.findById("missing")).thenReturn(Optional.empty());

            assertThrows(ResourceNotFoundException.class, () ->
                    workflowService.triggerWorkflow("missing", new TriggerWorkflowRequest("in"), null));

            verifyNoInteractions(workflowRunRepo, workflowJobRepo);
        }
    }

    @Nested
    class Queries {

        @Test
        void shouldThrowWhenWorkflowOrRunNotFound() {
            when(workflowRepo.findById("nope")).thenReturn(Optional.empty());
            when(workflowRunRepo.findById("nope-run")).thenReturn(Optional.empty());

            assertThrows(ResourceNotFoundException.class, () -> workflowService.getWorkflow("nope"));
            assertThrows(ResourceNotFoundException.class, () -> workflowService.getRunStatus("nope-run"));
        }

        @Test
        void shouldRouteGetRunsFiltersToMatchingRepositoryMethod() {
            workflowService.getRuns("wf-1", "RUNNING");
            verify(workflowRunRepo).findByWorkflowIdAndStatus("wf-1", "RUNNING");

            workflowService.getRuns("wf-1", null);
            verify(workflowRunRepo).findByWorkflowId("wf-1");

            workflowService.getRuns(null, "FAILED");
            verify(workflowRunRepo).findByStatus("FAILED");

            workflowService.getRuns(null, null);
            verify(workflowRunRepo).findAllByOrderByStartTimeDesc();
        }
    }

    @Nested
    class JobLifecycle {

        @Test
        void shouldClaimPendingJobAndMarkProcessing() {
            WorkflowJob job = new WorkflowJob();
            job.setId(10L);
            job.setStatus("PENDING");

            when(workflowJobRepo.findNextPendingJobForUpdate()).thenReturn(Optional.of(job));

            Optional<WorkflowJob> claimed = workflowService.claimPendingJob();

            assertTrue(claimed.isPresent());
            assertEquals("PROCESSING", claimed.get().getStatus());
        }

        @Test
        void shouldRecordJobResultWhenProcessing() {
            WorkflowJob job = new WorkflowJob();
            job.setId(10L);
            job.setStatus("PROCESSING");

            when(workflowJobRepo.findById(10L)).thenReturn(Optional.of(job));

            workflowService.recordJobResult(10L, "{\"ok\":true}", "SUCCESS");

            assertEquals("{\"ok\":true}", job.getResult());
            assertEquals("SUCCESS", job.getResultStatus());
            assertEquals("COMPLETED", job.getStatus());
        }

        @Test
        void shouldRejectRecordingResultWhenJobNotProcessingOrMissing() {
            when(workflowJobRepo.findById(99L)).thenReturn(Optional.empty());
            assertThrows(ResourceNotFoundException.class,
                    () -> workflowService.recordJobResult(99L, "res", "SUCCESS"));

            WorkflowJob pendingJob = new WorkflowJob();
            pendingJob.setId(10L);
            pendingJob.setStatus("PENDING");
            when(workflowJobRepo.findById(10L)).thenReturn(Optional.of(pendingJob));

            assertThrows(IllegalStateException.class,
                    () -> workflowService.recordJobResult(10L, "res", "SUCCESS"));
        }
    }

    @Nested
    class PollForCompletedJobs {

        @Test
        void shouldAdvanceToNextStepAndPassOutputAsNextPayload() {
            var def = sampleDefinition("wf-1",
                    new WorkflowStep("step0", "https://example.com/0"),
                    new WorkflowStep("step1", "https://example.com/1"));

            WorkflowRun run = new WorkflowRun();
            run.setRunId("run-1");
            run.setWorkflowId("wf-1");
            run.setCurrentStep(0);
            run.setStatus("RUNNING");

            WorkflowJob completedJob = new WorkflowJob();
            completedJob.setId(1L);
            completedJob.setWorkflowRunId("run-1");
            completedJob.setStepIndex(0);
            completedJob.setStatus("COMPLETED");
            completedJob.setResultStatus("SUCCESS");
            completedJob.setResult("{\"fromStep0\":42}");
            completedJob.setLockedBy("worker-1");

            when(workflowJobRepo.findCompletedJobsForUpdate()).thenReturn(List.of(completedJob));
            when(workflowRunRepo.findById("run-1")).thenReturn(Optional.of(run));
            when(workflowRepo.findById("wf-1")).thenReturn(Optional.of(def));

            workflowService.pollForCompletedJobs();

            assertEquals(1, run.getCurrentStep());
            assertEquals("RUNNING", run.getStatus());
            verify(workflowRunRepo).save(run);

            assertEquals("SUCCEEDED", completedJob.getStatus());
            assertNull(completedJob.getLockedBy());

            ArgumentCaptor<WorkflowJob> savedJobs = ArgumentCaptor.forClass(WorkflowJob.class);
            verify(workflowJobRepo, times(2)).save(savedJobs.capture());

            WorkflowJob nextJob = savedJobs.getAllValues().get(0);
            assertEquals("run-1", nextJob.getWorkflowRunId());
            assertEquals(1, nextJob.getStepIndex());
            assertEquals("step1", nextJob.getAction());
            assertEquals("https://example.com/1", nextJob.getEndpointUrl());
            assertEquals("{\"fromStep0\":42}", nextJob.getPayload());
            assertEquals("PENDING", nextJob.getStatus());
        }

        @Test
        void shouldCompleteWorkflowOnFinalStep() {
            var def = sampleDefinition("wf-1",
                    new WorkflowStep("step0", "https://example.com/0"),
                    new WorkflowStep("step1", "https://example.com/1"));

            WorkflowRun run = new WorkflowRun();
            run.setRunId("run-1");
            run.setWorkflowId("wf-1");
            run.setCurrentStep(1);
            run.setStatus("RUNNING");

            WorkflowJob completedJob = new WorkflowJob();
            completedJob.setId(2L);
            completedJob.setWorkflowRunId("run-1");
            completedJob.setStatus("COMPLETED");
            completedJob.setResultStatus("SUCCESS");
            completedJob.setResult("{\"done\":true}");

            when(workflowJobRepo.findCompletedJobsForUpdate()).thenReturn(List.of(completedJob));
            when(workflowRunRepo.findById("run-1")).thenReturn(Optional.of(run));
            when(workflowRepo.findById("wf-1")).thenReturn(Optional.of(def));

            workflowService.pollForCompletedJobs();

            assertEquals("COMPLETE", run.getStatus());
            assertEquals("{\"done\":true}", run.getFinalOutput());
            assertNotNull(run.getEndTime());
            assertEquals("SUCCEEDED", completedJob.getStatus());
            verify(workflowRunRepo).save(run);
            verify(workflowJobRepo).save(completedJob);
        }

        @Test
        void shouldRetryFailedJobWhenRetriesRemain() {
            var def = sampleDefinition("wf-1", new WorkflowStep("step0", "https://example.com/0"));

            WorkflowRun run = new WorkflowRun();
            run.setRunId("run-1");
            run.setWorkflowId("wf-1");
            run.setStatus("RUNNING");

            WorkflowJob failedJob = new WorkflowJob();
            failedJob.setId(1L);
            failedJob.setWorkflowRunId("run-1");
            failedJob.setAction("step0");
            failedJob.setStatus("COMPLETED");
            failedJob.setResultStatus("FAILED");
            failedJob.setResult("HTTP 503");
            failedJob.setLockedBy("worker-1");
            failedJob.setRetryCount(1);
            failedJob.setMaxRetries(3);

            when(workflowJobRepo.findCompletedJobsForUpdate()).thenReturn(List.of(failedJob));
            when(workflowRunRepo.findById("run-1")).thenReturn(Optional.of(run));
            when(workflowRepo.findById("wf-1")).thenReturn(Optional.of(def));

            workflowService.pollForCompletedJobs();

            assertEquals(2, failedJob.getRetryCount());
            assertEquals("PENDING", failedJob.getStatus());
            assertNull(failedJob.getResult());
            assertNull(failedJob.getResultStatus());
            assertNull(failedJob.getLockedBy());
            assertEquals("RUNNING", run.getStatus());
            verify(workflowJobRepo).save(failedJob);
            verify(workflowRunRepo, never()).save(any());
        }

        @Test
        void shouldDeadLetterJobAndFailRunWhenRetriesExhausted() {
            var def = sampleDefinition("wf-1", new WorkflowStep("step0", "https://example.com/0"));

            WorkflowRun run = new WorkflowRun();
            run.setRunId("run-1");
            run.setWorkflowId("wf-1");
            run.setStatus("RUNNING");

            WorkflowJob failedJob = new WorkflowJob();
            failedJob.setId(1L);
            failedJob.setWorkflowRunId("run-1");
            failedJob.setStatus("COMPLETED");
            failedJob.setResultStatus("FAILED");
            failedJob.setResult("HTTP 500: boom");
            failedJob.setRetryCount(3);
            failedJob.setMaxRetries(3);

            when(workflowJobRepo.findCompletedJobsForUpdate()).thenReturn(List.of(failedJob));
            when(workflowRunRepo.findById("run-1")).thenReturn(Optional.of(run));
            when(workflowRepo.findById("wf-1")).thenReturn(Optional.of(def));

            workflowService.pollForCompletedJobs();

            assertEquals("DEAD_LETTER", failedJob.getStatus());
            assertEquals("FAILED", run.getStatus());
            assertEquals("HTTP 500: boom", run.getFinalOutput());
            assertNotNull(run.getEndTime());
            verify(workflowJobRepo).save(failedJob);
            verify(workflowRunRepo).save(run);
        }

        @Test
        void shouldIgnoreJobWhenRunIsMissingOrNotRunning() {
            WorkflowJob orphanJob = new WorkflowJob();
            orphanJob.setWorkflowRunId("missing-run");

            WorkflowJob finishedRunJob = new WorkflowJob();
            finishedRunJob.setWorkflowRunId("done-run");

            WorkflowRun doneRun = new WorkflowRun();
            doneRun.setRunId("done-run");
            doneRun.setStatus("COMPLETE");

            when(workflowJobRepo.findCompletedJobsForUpdate())
                    .thenReturn(List.of(orphanJob, finishedRunJob));
            when(workflowRunRepo.findById("missing-run")).thenReturn(Optional.empty());
            when(workflowRunRepo.findById("done-run")).thenReturn(Optional.of(doneRun));

            workflowService.pollForCompletedJobs();

            verifyNoInteractions(workflowRepo);
            verify(workflowJobRepo, never()).save(any());
            verify(workflowRunRepo, never()).save(any());
        }
    }
}
