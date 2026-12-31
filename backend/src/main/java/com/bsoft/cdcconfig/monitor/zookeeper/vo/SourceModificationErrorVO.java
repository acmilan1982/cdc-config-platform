package com.bsoft.cdcconfig.monitor.zookeeper.vo;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 订阅表清单解析异常项（E24、E27～E29）。position 为原清单位置（从 1 开始），
 * 整条清单为空时为 null；excerpt 为原始错误项或原始清单原文，可为 null。
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public class SourceModificationErrorVO {

    private String sourceId;
    private String subscriptionId;
    private String field;
    private Integer position;
    private String code;
    private String excerpt;
    private String reason;

    public SourceModificationErrorVO() {
    }

    public SourceModificationErrorVO(String sourceId, String subscriptionId, String field,
                                     Integer position, String code, String excerpt, String reason) {
        this.sourceId = sourceId;
        this.subscriptionId = subscriptionId;
        this.field = field;
        this.position = position;
        this.code = code;
        this.excerpt = excerpt;
        this.reason = reason;
    }

    public String getSourceId() {
        return sourceId;
    }

    public void setSourceId(String sourceId) {
        this.sourceId = sourceId;
    }

    public String getSubscriptionId() {
        return subscriptionId;
    }

    public void setSubscriptionId(String subscriptionId) {
        this.subscriptionId = subscriptionId;
    }

    public String getField() {
        return field;
    }

    public void setField(String field) {
        this.field = field;
    }

    public Integer getPosition() {
        return position;
    }

    public void setPosition(Integer position) {
        this.position = position;
    }

    public String getCode() {
        return code;
    }

    public void setCode(String code) {
        this.code = code;
    }

    public String getExcerpt() {
        return excerpt;
    }

    public void setExcerpt(String excerpt) {
        this.excerpt = excerpt;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }
}
