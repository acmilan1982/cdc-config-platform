package com.bsoft.cdcconfig.largescreen.stats.kafka.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 大屏 Kafka 消费的基础连接与节奏参数，来自 application.yml。
 * bootstrap-servers 为空表示不连接任何默认 broker，仅记录原因并暂停消费。
 */
@Component
@ConfigurationProperties(prefix = "cdc.large-screen.kafka")
public class KafkaStatsProperties {

    private String bootstrapServers = "";
    private String clientId = "cdc-config-large-screen-stats";
    private long pollTimeoutMs = 1000L;
    private long alarmIntervalSeconds = 60L;
    private long retryBackoffMs = 5000L;

    public String getBootstrapServers() { return bootstrapServers; }

    public void setBootstrapServers(String bootstrapServers) {
        this.bootstrapServers = bootstrapServers;
    }

    public String getClientId() { return clientId; }

    public void setClientId(String clientId) { this.clientId = clientId; }

    public long getPollTimeoutMs() { return pollTimeoutMs; }

    public void setPollTimeoutMs(long pollTimeoutMs) { this.pollTimeoutMs = pollTimeoutMs; }

    public long getAlarmIntervalSeconds() { return alarmIntervalSeconds; }

    public void setAlarmIntervalSeconds(long alarmIntervalSeconds) {
        this.alarmIntervalSeconds = alarmIntervalSeconds;
    }

    public long getRetryBackoffMs() { return retryBackoffMs; }

    public void setRetryBackoffMs(long retryBackoffMs) { this.retryBackoffMs = retryBackoffMs; }

    public boolean isBootstrapConfigured() {
        return bootstrapServers != null && !bootstrapServers.trim().isEmpty();
    }
}
