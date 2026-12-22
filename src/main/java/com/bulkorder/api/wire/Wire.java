package com.bulkorder.api.wire;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class Wire {
    private Wire() {
    }

    public record AccountRef(UUID accountId, String loginMethod, String loginId, String profileKey) {
    }

    public record JobSpec(
            UUID jobId,
            String idempotencyKey,
            String marketplace,
            String baseUrl,
            AccountRef account,
            String deliveryName,
            String productUrl,
            int quantity,
            boolean placeOrder,
            UUID paymentRef,
            boolean validation,
            String paymentMode,
            BigDecimal priceMin,
            BigDecimal priceMax,
            String action,
            String targetOrderId) {
    }

    public record ExecuteBatchRequest(List<JobSpec> jobs) {
    }

    public record RunOneRequest(JobSpec job) {
    }

    public record ExecuteBatchResponse(List<UUID> acceptedJobIds) {
    }

    public record RegisterRequest(
            UUID serverId,
            String tenantId,
            int totalSlots,
            String version,
            boolean chromeHealthy,
            String baseUrl,
            String hmacSecret) {
    }

    public record WorkResponse(int chromeProfiles, List<UUID> cancelJobIds, List<JobSpec> nextJobs) {
    }

    public record StepEvent(int sequence, String outcome, String message, Instant occurredAt) {
    }

    public record StepEventsRequest(List<StepEvent> events) {
    }

    public record JobResult(
            String terminalStatus,
            String externalOrderId,
            String cardLast4,
            String failureCode,
            Instant finishedAt,
            BigDecimal chargedAmount) {
    }

    public record JobResultResponse(List<JobSpec> nextJobs, int chromeProfiles, List<UUID> cancelJobIds) {
    }

    /**
     * What a worker needs to sign in as one marketplace account: the login, the
     * password, and the authenticator code the desk builds from the stored
     * setup key. The setup key itself never leaves the desk.
     */
    public record SignInMaterial(
            String loginMethod,
            String loginId,
            String password,
            String totpCode,
            int totpSecondsLeft) {
    }

    /** One funded bill handed to a worker to pay on Amazon Pay. */
    public record BillSpec(
            UUID billId,
            String batchRef,
            String billerCategory,
            String billerName,
            String consumerNumber,
            String customerName,
            BigDecimal amount,
            AccountRef account,
            String baseUrl) {
    }

    public record BillWork(List<BillSpec> bills) {
    }

    public record BillResult(String status, String reference, String detail, Instant finishedAt) {
    }

    public record PaymentMaterial(
            String pan,
            String expiry,
            String cvv,
            String cardholder,
            String pin,
            String last4,
            BigDecimal balance) {
    }

    public record OtpView(String code, Instant receivedAt) {
    }

    public record CapturedAddressView(String recipientName, String line, boolean selected) {
    }

    public record AddressCaptureRequest(List<CapturedAddressView> addresses) {
    }
}
