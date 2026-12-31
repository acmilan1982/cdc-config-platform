package com.bsoft.cdcconfig.monitor.zookeeper.vo;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;

public class ZooKeeperJobVO {

    private String jobName;
    private String jobPath;
    private String displayName;
    private Boolean running;
    private String statusCode;
    private String statusMessage;
    private String detailInfo;
    private String scn;
    private String scnUpdateTime;
    private Boolean scnStale;
    private Long scnStaleThresholdHours;
    private Long scnStaleDurationSeconds;
    private String readStatus;
    private List<String> warnings;
    private SourceModificationVO sourceModification;

    public String getJobName() {
        return jobName;
    }

    public void setJobName(String jobName) {
        this.jobName = jobName;
    }

    public String getJobPath() {
        return jobPath;
    }

    public void setJobPath(String jobPath) {
        this.jobPath = jobPath;
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public Boolean getRunning() {
        return running;
    }

    public void setRunning(Boolean running) {
        this.running = running;
    }

    public String getStatusCode() {
        return statusCode;
    }

    public void setStatusCode(String statusCode) {
        this.statusCode = statusCode;
    }

    public String getStatusMessage() {
        return statusMessage;
    }

    public void setStatusMessage(String statusMessage) {
        this.statusMessage = statusMessage;
    }

    public String getDetailInfo() {
        return detailInfo;
    }

    public void setDetailInfo(String detailInfo) {
        this.detailInfo = detailInfo;
    }

    public String getScn() {
        return scn;
    }

    public void setScn(String scn) {
        this.scn = scn;
    }

    public String getScnUpdateTime() {
        return scnUpdateTime;
    }

    public void setScnUpdateTime(String scnUpdateTime) {
        this.scnUpdateTime = scnUpdateTime;
    }

    public Boolean getScnStale() {
        return scnStale;
    }

    public void setScnStale(Boolean scnStale) {
        this.scnStale = scnStale;
    }

    public Long getScnStaleThresholdHours() {
        return scnStaleThresholdHours;
    }

    public void setScnStaleThresholdHours(Long scnStaleThresholdHours) {
        this.scnStaleThresholdHours = scnStaleThresholdHours;
    }

    public Long getScnStaleDurationSeconds() {
        return scnStaleDurationSeconds;
    }

    public void setScnStaleDurationSeconds(Long scnStaleDurationSeconds) {
        this.scnStaleDurationSeconds = scnStaleDurationSeconds;
    }

    public String getReadStatus() {
        return readStatus;
    }

    public void setReadStatus(String readStatus) {
        this.readStatus = readStatus;
    }

    public List<String> getWarnings() {
        return warnings;
    }

    public void setWarnings(List<String> warnings) {
        this.warnings = warnings;
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public SourceModificationVO getSourceModification() {
        return sourceModification;
    }

    public void setSourceModification(SourceModificationVO sourceModification) {
        this.sourceModification = sourceModification;
    }

    public void addWarning(String warning) {
        if (this.warnings == null) {
            this.warnings = new ArrayList<>();
        }
        this.warnings.add(warning);
    }
}
