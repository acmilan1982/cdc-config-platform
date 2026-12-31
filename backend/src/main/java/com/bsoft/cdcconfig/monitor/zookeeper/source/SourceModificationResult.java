package com.bsoft.cdcconfig.monitor.zookeeper.source;

import com.bsoft.cdcconfig.monitor.zookeeper.vo.SourceModificationErrorVO;
import com.bsoft.cdcconfig.monitor.zookeeper.vo.SourceModificationVO;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 源库订阅表最近修改时间的不可变终态或占位结果。
 * FAILED 携带失败阶段；实际捕获异常时按 API §3 保留完整类名、原始消息与完整堆栈。
 */
public final class SourceModificationResult {

    public static final String STATUS_PENDING = "PENDING";
    public static final String STATUS_NO_SUBSCRIPTION = "NO_SUBSCRIPTION";
    public static final String STATUS_SUCCESS = "SUCCESS";
    public static final String STATUS_PARSE_FAILED = "PARSE_FAILED";
    public static final String STATUS_FAILED = "FAILED";

    public static final String FAILURE_STAGE_CONFIG = "CONFIG";
    public static final String FAILURE_STAGE_SUBMIT = "SUBMIT";
    public static final String FAILURE_STAGE_CONNECT = "CONNECT";
    public static final String FAILURE_STAGE_QUERY = "QUERY";
    public static final String FAILURE_STAGE_UNKNOWN = "UNKNOWN";

    private final String status;
    private final String latestModifiedTime;
    private final String queryEndedAt;
    private final String failedAt;
    private final String reason;
    private final String failureStage;
    private final String exceptionType;
    private final String exceptionMessage;
    private final String stackTrace;
    private final List<SourceModificationErrorVO> errors;

    private SourceModificationResult(String status, String latestModifiedTime, String queryEndedAt,
                                     String failedAt, String reason, String failureStage,
                                     String exceptionType, String exceptionMessage, String stackTrace,
                                     List<SourceModificationErrorVO> errors) {
        this.status = status;
        this.latestModifiedTime = latestModifiedTime;
        this.queryEndedAt = queryEndedAt;
        this.failedAt = failedAt;
        this.reason = reason;
        this.failureStage = failureStage;
        this.exceptionType = exceptionType;
        this.exceptionMessage = exceptionMessage;
        this.stackTrace = stackTrace;
        this.errors = errors == null
                ? Collections.<SourceModificationErrorVO>emptyList()
                : Collections.unmodifiableList(new ArrayList<>(errors));
    }

    public static SourceModificationResult pending() {
        return new SourceModificationResult(STATUS_PENDING, null, null, null, null,
                null, null, null, null, null);
    }

    public static SourceModificationResult noSubscription() {
        return new SourceModificationResult(STATUS_NO_SUBSCRIPTION, null, null, null, null,
                null, null, null, null, null);
    }

    public static SourceModificationResult success(String latestModifiedTime, String queryEndedAt) {
        return new SourceModificationResult(STATUS_SUCCESS, latestModifiedTime, queryEndedAt, null, null,
                null, null, null, null, null);
    }

    public static SourceModificationResult parseFailed(String failedAt, List<SourceModificationErrorVO> errors) {
        return new SourceModificationResult(STATUS_PARSE_FAILED, null, null, failedAt, null,
                null, null, null, null, errors);
    }

    public static SourceModificationResult failedAttempted(String failureStage, String reason,
                                                           String queryEndedAt, Throwable exception) {
        return new SourceModificationResult(STATUS_FAILED, null, queryEndedAt, null, reason,
                failureStage,
                exceptionType(exception),
                exceptionMessage(exception),
                stackTrace(exception),
                null);
    }

    public static SourceModificationResult failedPreAttempt(String failureStage, String reason,
                                                            String failedAt, Throwable exception) {
        return new SourceModificationResult(STATUS_FAILED, null, null, failedAt, reason,
                failureStage,
                exceptionType(exception),
                exceptionMessage(exception),
                stackTrace(exception),
                null);
    }

    private static String exceptionType(Throwable exception) {
        return exception == null ? null : exception.getClass().getName();
    }

    private static String exceptionMessage(Throwable exception) {
        return exception == null ? null : exception.getMessage();
    }

    private static String stackTrace(Throwable exception) {
        if (exception == null) {
            return null;
        }
        StringWriter writer = new StringWriter();
        exception.printStackTrace(new PrintWriter(writer));
        return writer.toString();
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

    public String getFailureStage() {
        return failureStage;
    }

    public String getExceptionType() {
        return exceptionType;
    }

    public String getExceptionMessage() {
        return exceptionMessage;
    }

    public String getStackTrace() {
        return stackTrace;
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
        vo.setFailureStage(failureStage);
        vo.setExceptionType(exceptionType);
        vo.setExceptionMessage(exceptionMessage);
        vo.setStackTrace(stackTrace);
        vo.setErrors(new ArrayList<>(errors));
        return vo;
    }
}
