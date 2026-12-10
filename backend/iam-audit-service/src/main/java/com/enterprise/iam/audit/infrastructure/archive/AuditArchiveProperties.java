package com.enterprise.iam.audit.infrastructure.archive;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration for the real audit cold-archive pipeline. Defaults to
 * {@code enabled=false} (Fail-Closed): the endpoint returns 503 until an
 * operator explicitly wires RustFS endpoint + credentials.
 */
@ConfigurationProperties(prefix = "iam.audit.archive")
public class AuditArchiveProperties {

    private boolean enabled = false;
    private String endpoint = "";
    private String region = "us-east-1";
    private String bucket = "iam-audit-cold-archive";
    private String accessKey = "";
    private String secretKey = "";
    private boolean pathStyleAccess = true;
    private String keyPrefix = "parquet";
    private int maxRows = 100_000;
    private int pageSize = 1_000;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getEndpoint() {
        return endpoint;
    }

    public void setEndpoint(String endpoint) {
        this.endpoint = endpoint;
    }

    public String getRegion() {
        return region;
    }

    public void setRegion(String region) {
        this.region = region;
    }

    public String getBucket() {
        return bucket;
    }

    public void setBucket(String bucket) {
        this.bucket = bucket;
    }

    public String getAccessKey() {
        return accessKey;
    }

    public void setAccessKey(String accessKey) {
        this.accessKey = accessKey;
    }

    public String getSecretKey() {
        return secretKey;
    }

    public void setSecretKey(String secretKey) {
        this.secretKey = secretKey;
    }

    public boolean isPathStyleAccess() {
        return pathStyleAccess;
    }

    public void setPathStyleAccess(boolean pathStyleAccess) {
        this.pathStyleAccess = pathStyleAccess;
    }

    public String getKeyPrefix() {
        return keyPrefix;
    }

    public void setKeyPrefix(String keyPrefix) {
        this.keyPrefix = keyPrefix;
    }

    public int getMaxRows() {
        return maxRows;
    }

    public void setMaxRows(int maxRows) {
        this.maxRows = maxRows;
    }

    public int getPageSize() {
        return pageSize;
    }

    public void setPageSize(int pageSize) {
        this.pageSize = pageSize;
    }
}
