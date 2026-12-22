package com.bulkorder.api.domain;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.util.UUID;

@Entity
@Table(name = "account_address")
public class AccountAddressEntity {
    @Id
    private UUID id;
    private UUID accountId;
    private String tenantId;
    private String recipientName;
    private String addressLine;
    private String pincode;
    private boolean selectedOnSite;

    public UUID getId() { return id; }
    public void setId(UUID id) { this.id = id; }
    public UUID getAccountId() { return accountId; }
    public void setAccountId(UUID accountId) { this.accountId = accountId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId; }
    public String getRecipientName() { return recipientName; }
    public void setRecipientName(String recipientName) { this.recipientName = recipientName; }
    public String getAddressLine() { return addressLine; }
    public void setAddressLine(String addressLine) { this.addressLine = addressLine; }
    public String getPincode() { return pincode; }
    public void setPincode(String pincode) { this.pincode = pincode; }
    public void setSelectedOnSite(boolean selectedOnSite) { this.selectedOnSite = selectedOnSite; }
}
