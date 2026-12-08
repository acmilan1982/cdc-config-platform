package com.bsoft.cdcconfig.largescreen.stats.kafka.message;

import java.time.LocalDateTime;

/**
 * 已校验的同步日志消息。时间为上海本地时间，缺失时为 null。
 */
public final class ParsedKafkaLog {

    private final int resultCode;
    private final LocalDateTime targetTime;
    private final LocalDateTime insertTime;
    private final String sourceDataSourceId;
    private final String targetDataSourceId;

    public ParsedKafkaLog(int resultCode, LocalDateTime targetTime, LocalDateTime insertTime,
                          String sourceDataSourceId, String targetDataSourceId) {
        this.resultCode = resultCode;
        this.targetTime = targetTime;
        this.insertTime = insertTime;
        this.sourceDataSourceId = sourceDataSourceId;
        this.targetDataSourceId = targetDataSourceId;
    }

    public int getResultCode() { return resultCode; }

    public LocalDateTime getTargetTime() { return targetTime; }

    public LocalDateTime getInsertTime() { return insertTime; }

    public String getSourceDataSourceId() { return sourceDataSourceId; }

    public String getTargetDataSourceId() { return targetDataSourceId; }

    public LocalDateTime effectiveTime() {
        return targetTime != null ? targetTime : insertTime;
    }
}
