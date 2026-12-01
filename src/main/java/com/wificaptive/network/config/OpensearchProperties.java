package com.wificaptive.network.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@ConfigurationProperties(prefix = "app.opensearch")
public class OpensearchProperties {

    private boolean enabled = false;
    private String uris = "http://manage-wifi-opensearch:9200";
    private String username = "";
    private String password = "";
    private boolean insecureSsl = false;
    private String indexPrefix = "wifi-access-logs";
    private int retentionDays = 365;
    private int connectTimeoutMs = 3000;
    private int requestTimeoutMs = 10000;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public String getUris() { return uris; }
    public void setUris(String uris) { this.uris = uris; }

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }

    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }

    public boolean isInsecureSsl() { return insecureSsl; }
    public void setInsecureSsl(boolean insecureSsl) { this.insecureSsl = insecureSsl; }

    public String getIndexPrefix() { return indexPrefix; }
    public void setIndexPrefix(String indexPrefix) { this.indexPrefix = indexPrefix; }

    public int getRetentionDays() { return retentionDays; }
    public void setRetentionDays(int retentionDays) { this.retentionDays = retentionDays; }

    public int getConnectTimeoutMs() { return connectTimeoutMs; }
    public void setConnectTimeoutMs(int connectTimeoutMs) { this.connectTimeoutMs = connectTimeoutMs; }

    public int getRequestTimeoutMs() { return requestTimeoutMs; }
    public void setRequestTimeoutMs(int requestTimeoutMs) { this.requestTimeoutMs = requestTimeoutMs; }
}
