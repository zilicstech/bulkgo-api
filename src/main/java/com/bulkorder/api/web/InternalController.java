package com.bulkorder.api.web;

import com.bulkorder.api.dispatch.DispatchService;
import com.bulkorder.api.store.FlipkartOrderService;
import com.bulkorder.api.store.PlatformStore;
import com.bulkorder.api.wire.Wire;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.ArrayList;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@RestController
public class InternalController {
    private static final Pattern PIN = Pattern.compile("\\b(\\d{6})\\b");
    private final DispatchService dispatch;
    private final PlatformStore store;
    private final FlipkartOrderService flipkartOrders;

    public InternalController(DispatchService dispatch, PlatformStore store, FlipkartOrderService flipkartOrders) {
        this.dispatch = dispatch;
        this.store = store;
        this.flipkartOrders = flipkartOrders;
    }

    @PostMapping("/internal/jobs/{jobId}/heartbeat")
    public void heartbeat(
            @RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable UUID jobId) {
        dispatch.heartbeat(tenantId, jobId);
    }

    @PostMapping("/internal/jobs/{jobId}/events")
    public void events(
            @RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable UUID jobId,
            @RequestBody Wire.StepEventsRequest request) {
        dispatch.events(tenantId, jobId, request.events() == null ? java.util.List.of() : request.events());
    }

    @PostMapping("/internal/jobs/{jobId}/result")
    public Wire.JobResultResponse result(
            @RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable UUID jobId,
            @RequestBody Wire.JobResult result) {
        return dispatch.result(tenantId, jobId, result);
    }

    @GetMapping("/internal/otp")
    public ResponseEntity<Wire.OtpView> otp(
            @RequestHeader("X-Tenant-Id") String tenantId,
            @RequestParam UUID accountId,
            @RequestParam long requestedAt) throws InterruptedException {
        Instant since = Instant.ofEpochMilli(requestedAt);
        for (int attempt = 0; attempt < 60; attempt++) {
            var found = store.claimOtp(tenantId, accountId, since.minusSeconds(30));
            if (found.isPresent()) {
                flipkartOrders.rememberOtp(tenantId, accountId, found.get().code());
                return ResponseEntity.ok(new Wire.OtpView(found.get().code(), found.get().receivedAt()));
            }
            Thread.sleep(1000);
        }
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/internal/jobs/{jobId}/payment")
    public Wire.PaymentMaterial payment(@RequestHeader("X-Tenant-Id") String tenantId, @PathVariable UUID jobId) {
        return dispatch.payment(tenantId, jobId);
    }

    @GetMapping("/internal/jobs/{jobId}/signin")
    public Wire.SignInMaterial signIn(@RequestHeader("X-Tenant-Id") String tenantId, @PathVariable UUID jobId) {
        return dispatch.signIn(tenantId, jobId);
    }

    @GetMapping("/internal/bills/next")
    public Wire.BillWork nextBills(@RequestHeader("X-Tenant-Id") String tenantId, @RequestParam int limit) {
        return dispatch.claimBills(tenantId, Math.min(limit, 20));
    }

    @GetMapping("/internal/bills/{billId}/signin")
    public Wire.SignInMaterial billSignIn(
            @RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable UUID billId,
            @RequestParam UUID accountId) {
        return dispatch.signInFor(tenantId, accountId);
    }

    @PostMapping("/internal/bills/{billId}/result")
    public void billResult(
            @RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable UUID billId,
            @RequestBody Wire.BillResult result) {
        dispatch.finishBill(tenantId, billId, result);
    }

    @PostMapping("/internal/jobs/{jobId}/addresses")
    public void addresses(
            @RequestHeader("X-Tenant-Id") String tenantId,
            @PathVariable UUID jobId,
            @RequestBody Wire.AddressCaptureRequest request) {
        UUID accountId = dispatch.accountOf(tenantId, jobId);
        var captured = new ArrayList<PlatformStore.Captured>();
        if (request.addresses() != null) {
            for (Wire.CapturedAddressView view : request.addresses()) {
                captured.add(new PlatformStore.Captured(view.recipientName(), view.line(), pincode(view.line())));
            }
        }
        store.replaceCaptured(tenantId, accountId, captured);
    }

    private static String pincode(String line) {
        if (line == null) {
            return null;
        }
        Matcher matcher = PIN.matcher(line);
        return matcher.find() ? matcher.group(1) : null;
    }
}
