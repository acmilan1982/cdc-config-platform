package com.bsoft.cdcconfig.monitor.zookeeper.source;

import com.bsoft.cdcconfig.monitor.zookeeper.vo.SourceModificationErrorVO;
import com.bsoft.cdcconfig.monitor.zookeeper.vo.SourceModificationVO;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 源库订阅表最近修改时间的不可变终态或占位结果。
 */
public final class SourceModificationResult {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_NO_SUBSCRIPTION = "NO_SUBSCRIPTION";
    public static final String STATUS_SUCCESS = "SUCCESS";
    public static final String STATUS_PARSE_FAILED = "PARSE_FAILED";
    public static final String STATUS_FAILED = "FAILED";

    private final String status;
    private final String latestModifiedTime;
    private final String queryEndedAt;
    private final String failedAt;
    private final String reason;
    private final List<SourceModificationErrorVO> errors;

    private SourceModificationResult(String status, String latestModifiedTime, String queryEndedAt,
                                     String failedAt, String reason, List<SourceModificationErrorVO> errors) {
        this.status = status;
        this.latestModifiedTime = latestModifiedTime;
        this.queryEndedAt = queryEndedAt;
        this.failedAt = failedAt;
        this.reason = reason;
        this.errors = errors == null
                ? Collections.<SourceModificationErrorVO>emptyList()
                : Collections.unmodifiableList(new ArrayList<>(errors));
    }

    public static SourceModificationResult pending() {
        return new SourceModificationResult(STATUS_PENDING, null, null, null, null, null);
    }

    public static SourceModificationResult noSubscription() {
        return new SourceModificationResult(STATUS_NO_SUBSCRIPTION, null, null, null, null, null);
    }

    public static SourceModificationResult success(String latestModifiedTime, String queryEndedAt) {
        return new SourceModificationResult(STATUS_SUCCESS, latestModifiedTime, queryEndedAt, null, null, null);
    }

    public static SourceModificationResult parseFailed(String failedAt, List<SourceModificationErrorVO> errors) {
        return new SourceModificationResult(STATUS_PARSE_FAILED, null, null, failedAt, null, errors);
    }

    public static SourceModificationResult failedAttempted(String reason, String queryEndedAt) {
        return new SourceModificationResult(STATUS_FAILED, null, queryEndedAt, null, reason, null);
    }

    public static SourceModificationResult failedPreAttempt(String reason, String failedAt) {
        return new SourceModificationResult(STATUS_FAILED, null, null, failedAt, reason, null);
    }

    public String getStatus() {
        return status;
    }

    public String getLatestModifiedTime() {
        return latestModifiedTime;
    }

    public String getQueryEndedAt() {
        return queryEndedAt;
    }

    public String getFailedAt() {
        return failedAt;
    }

    public String getReason() {
        return reason;
    }

    public List<SourceModificationErrorVO> getErrors() {
        return errors;
    }

    public SourceModificationVO toVO() {
        SourceModificationVO vo = new SourceModificationVO();
        vo.setStatus(status);
        vo.setLatestModifiedTime(latestModifiedTime);
        vo.setQueryEndedAt(queryEndedAt);
        vo.setFailedAt(failedAt);
        vo.setReason(reason);
        vo.setErrors(new ArrayList<>(errors));
        return vo;
    }
}
