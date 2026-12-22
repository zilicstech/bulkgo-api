package com.bulkorder.api.dispatch;

import com.bulkorder.api.store.PlatformStore;
import com.bulkorder.api.wire.Wire;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

/** Asks the tenant's runner to open Chrome for one order, or for one row of it. */
@Component
public class OrderRunnerClient {
    private final RestClient http = RestClient.builder().build();
    private final PlatformStore store;

    public OrderRunnerClient(PlatformStore store) {
        this.store = store;
    }

    public void runAll(String tenantId, UUID orderId, List<Wire.JobSpec> jobs) {
        post(tenantId, "/orders/" + orderId + "/run", new Wire.ExecuteBatchRequest(jobs));
    }

    public void runOne(String tenantId, UUID orderId, UUID runId, Wire.JobSpec job) {
        post(tenantId, "/orders/" + orderId + "/runs/" + runId + "/run", new Wire.RunOneRequest(job));
    }

    private void post(String tenantId, String path, Object body) {
        try {
            http.post()
                    .uri(store.runnerBaseUrl(tenantId) + path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException ex) {
            String message = ex.getMessage() == null ? "" : ex.getMessage();
            if (message.contains("409")) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "An order is already running.");
            }
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The order runner is not available.");
        }
    }
}
