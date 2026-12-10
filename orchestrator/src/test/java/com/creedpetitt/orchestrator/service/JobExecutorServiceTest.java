package com.creedpetitt.orchestrator.service;

import com.creedpetitt.orchestrator.model.WorkflowJob;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class JobExecutorServiceTest {

    @Mock
    private WorkflowService workflowService;

    private JobExecutorService jobExecutorService;
    private HttpServer server;

    @BeforeEach
    void setUp() {
        jobExecutorService = new JobExecutorService(workflowService);
    }

    @AfterEach
    void tearDown() {
        jobExecutorService.shutdown();
        if (server != null) {
            server.stop(0);
        }
    }

    private String startServer(
            int statusCode,
            String responseBody,
            AtomicReference<String> capturedMethod,
            AtomicReference<String> capturedIdempotencyKey,
            AtomicReference<String> capturedContentType,
            AtomicReference<String> capturedBody) throws IOException {

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/step", exchange -> {
            if (capturedMethod != null) {
                capturedMethod.set(exchange.getRequestMethod());
            }
            if (capturedIdempotencyKey != null) {
                capturedIdempotencyKey.set(exchange.getRequestHeaders().getFirst("Idempotency-Key"));
            }
            if (capturedContentType != null) {
                capturedContentType.set(exchange.getRequestHeaders().getFirst("Content-Type"));
            }
            if (capturedBody != null) {
                capturedBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            }

            byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(statusCode, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/step";
    }

    private WorkflowJob sampleJob(String endpointUrl, String payload) {
        WorkflowJob job = new WorkflowJob();
        job.setId(42L);
        job.setWorkflowRunId("run-abc");
        job.setStepIndex(1);
        job.setEndpointUrl(endpointUrl);
        job.setPayload(payload);
        return job;
    }

    @Test
    void shouldDoNothingWhenNoPendingJobs() {
        when(workflowService.claimPendingJob()).thenReturn(Optional.empty());

        jobExecutorService.pollForPendingJobs();

        verify(workflowService).claimPendingJob();
        verify(workflowService, never()).recordJobResult(any(), any(), any());
    }

    @Test
    void shouldRecordFailureWhenEndpointUrlIsBlank() {
        WorkflowJob job = sampleJob("   ", "{\"hello\":\"world\"}");
        when(workflowService.claimPendingJob())
                .thenReturn(Optional.of(job))
                .thenReturn(Optional.empty());

        jobExecutorService.pollForPendingJobs();

        verify(workflowService, timeout(2000))
                .recordJobResult(42L, "Job has no endpoint URL", "FAILED");
    }

    @Test
    void shouldPostPayloadWithHeadersAndRecordSuccessOn2xx() throws IOException {
        var method = new AtomicReference<String>();
        var idempotencyKey = new AtomicReference<String>();
        var contentType = new AtomicReference<String>();
        var body = new AtomicReference<String>();

        String url = startServer(200, "{\"stepResult\":\"ok\"}", method, idempotencyKey, contentType, body);

        WorkflowJob job = sampleJob(url, "{\"input\":123}");
        when(workflowService.claimPendingJob())
                .thenReturn(Optional.of(job))
                .thenReturn(Optional.empty());

        jobExecutorService.pollForPendingJobs();

        verify(workflowService, timeout(2000))
                .recordJobResult(42L, "{\"stepResult\":\"ok\"}", "SUCCESS");

        assertEquals("POST", method.get());
        assertEquals("jrunrun-abc:1", idempotencyKey.get());
        assertEquals("application/json", contentType.get());
        assertEquals("{\"input\":123}", body.get());
    }

    @Test
    void shouldSendLiteralNullStringWhenPayloadIsNull() throws IOException {
        var body = new AtomicReference<String>();
        String url = startServer(200, "done", null, null, null, body);

        WorkflowJob job = sampleJob(url, null);
        when(workflowService.claimPendingJob())
                .thenReturn(Optional.of(job))
                .thenReturn(Optional.empty());

        jobExecutorService.pollForPendingJobs();

        verify(workflowService, timeout(2000))
                .recordJobResult(42L, "done", "SUCCESS");
        assertEquals("null", body.get());
    }

    @Test
    void shouldRecordFailureOnNon2xxResponse() throws IOException {
        String url = startServer(500, "upstream exploded", null, null, null, null);

        WorkflowJob job = sampleJob(url, "{\"input\":1}");
        when(workflowService.claimPendingJob())
                .thenReturn(Optional.of(job))
                .thenReturn(Optional.empty());

        jobExecutorService.pollForPendingJobs();

        verify(workflowService, timeout(2000))
                .recordJobResult(42L, "HTTP 500: upstream exploded", "FAILED");
    }
}
