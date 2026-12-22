package com.bulkorder.api.mail;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "bulkorder.google")
public class GoogleSettings {
    private String clientId = "";
    private String clientSecret = "";
    private String redirectUri = "http://localhost:8080/api/flipkart/google/callback";
    private String topic = "";
    private String pushAudience = "";
    private String pushServiceAccount = "";
    private String uiOrigin = "http://localhost:3001";
    private boolean appPasswordEnabled = false;

    public boolean configured() {
        return !clientId.isBlank() && !clientSecret.isBlank() && !redirectUri.isBlank();
    }

    public boolean pushConfigured() {
        return !pushAudience.isBlank();
    }

    public String getClientId() { return clientId; }
    public void setClientId(String clientId) { this.clientId = trim(clientId); }
    public String getClientSecret() { return clientSecret; }
    public void setClientSecret(String clientSecret) { this.clientSecret = trim(clientSecret); }
    public String getRedirectUri() { return redirectUri; }
    public void setRedirectUri(String redirectUri) { this.redirectUri = trim(redirectUri); }
    public String getTopic() { return topic; }
    public void setTopic(String topic) { this.topic = trim(topic); }
    public String getPushAudience() { return pushAudience; }
    public void setPushAudience(String pushAudience) { this.pushAudience = trim(pushAudience); }
    public String getPushServiceAccount() { return pushServiceAccount; }
    public void setPushServiceAccount(String pushServiceAccount) { this.pushServiceAccount = trim(pushServiceAccount); }
    public String getUiOrigin() { return uiOrigin; }
    public void setUiOrigin(String uiOrigin) { this.uiOrigin = trim(uiOrigin); }
    public boolean isAppPasswordEnabled() { return appPasswordEnabled; }
    public void setAppPasswordEnabled(boolean appPasswordEnabled) { this.appPasswordEnabled = appPasswordEnabled; }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }
}
