package com.bsoft.cdcconfig.monitor.zookeeper.vo;

import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.ArrayList;
import java.util.List;

/**
 * 订阅表最近修改时间结果对象。status 必填；其他标量无值返回 null；errors 无错误返回空数组。
 * 使用 ALWAYS 以在全局 non_null 配置下仍完整输出空标量与空数组，符合 API 示例。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public class SourceModificationVO {

    private String status;
    private String latestModifiedTime;
    private String queryEndedAt;
    private String failedAt;
    private String reason;
    private String failureStage;
    private String exceptionType;
    private String exceptionMessage;
    private String stackTrace;
    private List<SourceModificationErrorVO> errors;

    public SourceModificationVO() {
        this.errors = new ArrayList<>();
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getLatestModifiedTime() {
        return latestModifiedTime;
    }

    public void setLatestModifiedTime(String latestModifiedTime) {
        this.latestModifiedTime = latestModifiedTime;
    }

    public String getQueryEndedAt() {
        return queryEndedAt;
    }

    public void setQueryEndedAt(String queryEndedAt) {
        this.queryEndedAt = queryEndedAt;
    }

    public String getFailedAt() {
        return failedAt;
    }

    public void setFailedAt(String failedAt) {
        this.failedAt = failedAt;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getFailureStage() {
        return failureStage;
    }

    public void setFailureStage(String failureStage) {
        this.failureStage = failureStage;
    }

    public String getExceptionType() {
        return exceptionType;
    }

    public void setExceptionType(String exceptionType) {
        this.exceptionType = exceptionType;
    }

    public String getExceptionMessage() {
        return exceptionMessage;
    }

    public void setExceptionMessage(String exceptionMessage) {
        this.exceptionMessage = exceptionMessage;
    }

    public String getStackTrace() {
        return stackTrace;
    }

    public void setStackTrace(String stackTrace) {
        this.stackTrace = stackTrace;
    }

    public List<SourceModificationErrorVO> getErrors() {
        return errors;
    }

    public void setErrors(List<SourceModificationErrorVO> errors) {
        this.errors = errors == null ? new ArrayList<>() : errors;
    }
}
