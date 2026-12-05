package com.creedpetitt.orchestrator.service;

import com.creedpetitt.orchestrator.model.WorkflowJob;
import jakarta.annotation.PreDestroy;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.StreamUtils;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;

@Service
public class JobExecutorService {

    private final WorkflowService workflowService;
    private final RestClient http;

    private final ExecutorService executor =
            Executors.newVirtualThreadPerTaskExecutor();

    private final Semaphore permits = new Semaphore(32);

    public JobExecutorService(WorkflowService workflowService) {
        this.workflowService = workflowService;

        var requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(3));
        requestFactory.setReadTimeout(Duration.ofSeconds(10));
        this.http = RestClient.builder().requestFactory(requestFactory).build();
    }

    @Scheduled(fixedDelay = 500)
    public void pollForPendingJobs() {
        while (permits.tryAcquire()) {
            boolean dispatched = false;
            try {
                var pending = workflowService.claimPendingJob();
                if (pending.isEmpty()) {
                    return;
                }
                WorkflowJob job = pending.get();
                executor.execute(() -> {
                    try {
                        execute(job);
                    } finally {
                        permits.release();
                    }
                });
                dispatched = true;
            } finally {
                if (!dispatched) {
                    permits.release();
                }
            }
        }
    }

    private void execute(WorkflowJob job) {
        String endpointUrl = job.getEndpointUrl();
        if (endpointUrl == null || endpointUrl.isBlank()) {
            workflowService.recordJobResult(
                    job.getId(), "Job has no endpoint URL", "FAILED");
            return;
        }

        String result;
        String resultStatus;
        try {
            result = http.post()
                    .uri(URI.create(endpointUrl))
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("Idempotency-Key" , "jrun" + job.getWorkflowRunId() + ":" + job.getStepIndex())
                    .body(job.getPayload() == null ? "null" : job.getPayload())
                    .retrieve()
                    .onStatus(status -> !status.is2xxSuccessful(), (request, response) -> {
                        String error = StreamUtils.copyToString(
                                response.getBody(), StandardCharsets.UTF_8);
                        throw new RestClientException(
                                "HTTP " + response.getStatusCode().value() + ": " + error);
                    })
                    .body(String.class);
            resultStatus = "SUCCESS";
        } catch (RestClientException | IllegalArgumentException e) {
            result = e.getMessage();
            resultStatus = "FAILED";
        }

        workflowService.recordJobResult(job.getId(), result, resultStatus);
    }

    @PreDestroy
    public void shutdown() {
        executor.close();
    }
}