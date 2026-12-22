package com.bulkorder.api.mail;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "bulkorder.mail")
public class MailSettings {
    private String from = "info@zilics.com";
    private String tenantId = "";
    private String clientId = "";
    private String clientSecret = "";

    public boolean configured() {
        return !from.isBlank() && !tenantId.isBlank() && !clientId.isBlank() && !clientSecret.isBlank();
    }

    public String getFrom() { return from; }
    public void setFrom(String from) { this.from = from == null ? "" : from.trim(); }
    public String getTenantId() { return tenantId; }
    public void setTenantId(String tenantId) { this.tenantId = tenantId == null ? "" : tenantId.trim(); }
    public String getClientId() { return clientId; }
    public void setClientId(String clientId) { this.clientId = clientId == null ? "" : clientId.trim(); }
    public String getClientSecret() { return clientSecret; }
    public void setClientSecret(String clientSecret) { this.clientSecret = clientSecret == null ? "" : clientSecret.trim(); }
}
