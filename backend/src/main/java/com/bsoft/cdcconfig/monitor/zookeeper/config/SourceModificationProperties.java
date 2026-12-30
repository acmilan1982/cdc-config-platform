package com.bsoft.cdcconfig.monitor.zookeeper.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import javax.validation.constraints.Min;

/**
 * 订阅表最近修改时间异步任务固定配置（DESIGN §4）。仅作用于本功能异步源库任务，
 * 不支持环境变量占位符或热更新，修改后重启生效。
 */
@Component
@Validated
@ConfigurationProperties(prefix = "cdc.monitor.source-modification")
public class SourceModificationProperties {

    @Min(1)
    private int poolSize = 10;

    @Min(1)
    private int queueCapacity = 200;

    @Min(1)
    private long connectTimeoutMs = 5000;

    @Min(1)
    private long readTimeoutMs = 10000;

    @Min(1)
    private int queryTimeoutSeconds = 5;

    @Min(1)
    private int tableBatchSize = 500;

    public int getPoolSize() {
        return poolSize;
    }

    public void setPoolSize(int poolSize) {
        this.poolSize = poolSize;
    }

    public int getQueueCapacity() {
        return queueCapacity;
    }

    public void setQueueCapacity(int queueCapacity) {
        this.queueCapacity = queueCapacity;
    }

    public long getConnectTimeoutMs() {
        return connectTimeoutMs;
    }

    public void setConnectTimeoutMs(long connectTimeoutMs) {
        this.connectTimeoutMs = connectTimeoutMs;
    }

    public long getReadTimeoutMs() {
        return readTimeoutMs;
    }

    public void setReadTimeoutMs(long readTimeoutMs) {
        this.readTimeoutMs = readTimeoutMs;
    }

    public int getQueryTimeoutSeconds() {
        return queryTimeoutSeconds;
    }

    public void setQueryTimeoutSeconds(int queryTimeoutSeconds) {
        this.queryTimeoutSeconds = queryTimeoutSeconds;
    }

    public int getTableBatchSize() {
        return tableBatchSize;
    }

    public void setTableBatchSize(int tableBatchSize) {
        this.tableBatchSize = tableBatchSize;
    }
}
