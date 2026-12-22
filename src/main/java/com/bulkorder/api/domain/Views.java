package com.bulkorder.api.domain;

import java.time.Instant;
import java.util.UUID;

/** Interface projections for the desk and admin reads. */
public final class Views {
    private Views() {
    }

    public interface JobRow {
        UUID getId();
        String getStatus();
        int getAttempt();
        String getExternalOrderId();
        String getCardLast4();
        String getFailureCode();
        String getReportedVia();
        String getAccountLabel();
        String getLoginId();
    }

    public interface AdminJobRow {
        UUID getId();
        String getStatus();
        String getFailureCode();
        Instant getCreatedAt();
        String getExternalOrderId();
        String getMarketplace();
        String getAccountLabel();
        String getLoginId();
    }

    public interface IssueRow {
        UUID getId();
        String getStatus();
        String getFailureCode();
        Instant getUpdatedAt();
        String getMarketplace();
    }

    public interface AccountOrderRow {
        UUID getId();
        UUID getBatchId();
        String getStatus();
        String getExternalOrderId();
        String getFailureCode();
        Instant getCreatedAt();
        Instant getFinishedAt();
        String getProductUrl();
        Integer getQuantity();
        Boolean getPlaceOrder();
    }

    public interface JobSpecRow {
        UUID getId();
        String getIdempotencyKey();
        Boolean getValidation();
        UUID getCardId();
        String getMarketplace();
        String getProductUrl();
        Integer getQuantity();
        Boolean getPlaceOrder();
        UUID getAccountId();
        String getLoginMethod();
        String getLoginId();
        String getProfileKey();
        String getRecipientName();
        String getBaseUrl();
    }
}
