package com.bsoft.cdcconfig.largescreen.stats.kafka.consumer;

import com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm.KafkaBatchAggregationResult;
import com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm.KafkaBatchAggregator;
import com.bsoft.cdcconfig.largescreen.stats.kafka.config.KafkaStatsProperties;
import com.bsoft.cdcconfig.largescreen.stats.kafka.message.BadKafkaMessageException;
import com.bsoft.cdcconfig.largescreen.stats.kafka.message.KafkaLogMessageParser;
import com.bsoft.cdcconfig.largescreen.stats.kafka.message.ParsedKafkaLog;
import com.bsoft.cdcconfig.largescreen.stats.kafka.progress.KafkaStatsBatchCommitter;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 单实例独占消费者的 poll/seek 主循环。
 * 只消费配置 Topic 的分区 0；关闭自动提交与自动重置；
 * 以库内进度为唯一起点，保存位置取本批最后一条记录 offset + 1。
 */
public class KafkaStatsConsumerEngine implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(KafkaStatsConsumerEngine.class);

    public static final int PARTITION = 0;

    public enum State { CLOSED, READY, WAITING_END, OUT_OF_RANGE }

    private final String taskCode;
    private final String topic;
    private final int batchSize;
    private final String bootstrapServers;
    private final String clientId;
    private final long pollTimeoutMs;
    private final long alarmIntervalSeconds;
    private final KafkaConsumerFactory consumerFactory;
    private final KafkaStatsBatchCommitter committer;
    private final KafkaLogMessageParser parser;
    private final KafkaBatchAggregator aggregator;
    private final Clock clock;

    private final TopicPartition topicPartition;
    private Consumer<String, String> consumer;
    private long currentOffset;
    private Long lastAlarmMillis;
    private State state = State.CLOSED;

    public KafkaStatsConsumerEngine(String taskCode,
                                    String topic,
                                    int batchSize,
                                    KafkaStatsProperties properties,
                                    KafkaConsumerFactory consumerFactory,
                                    KafkaStatsBatchCommitter committer,
                                    KafkaLogMessageParser parser,
                                    KafkaBatchAggregator aggregator,
                                    Clock clock) {
        this.taskCode = taskCode;
        this.topic = topic;
        this.batchSize = batchSize;
        this.bootstrapServers = properties.getBootstrapServers();
        this.clientId = properties.getClientId();
        this.pollTimeoutMs = properties.getPollTimeoutMs();
        this.alarmIntervalSeconds = properties.getAlarmIntervalSeconds();
        this.consumerFactory = consumerFactory;
        this.committer = committer;
        this.parser = parser;
        this.aggregator = aggregator;
        this.clock = clock;
        this.topicPartition = new TopicPartition(topic, PARTITION);
    }

    /**
     * 打开消费者并以库内进度定位；库无进度时以最早位置初始化。
     * 允许重复调用：已在运行状态时直接返回。
     */
    public synchronized void open() {
        if (consumer != null) {
            return;
        }
        Consumer<String, String> created = consumerFactory.create(buildConsumerProperties());
        try {
            created.assign(Collections.singletonList(topicPartition));

            long beginning = beginningOffset(created);
            long end = endOffset(created);
            Long stored = committer.readNextOffset(taskCode, topic, PARTITION);
            long start;
            if (stored == null) {
                start = committer.initializeOffset(taskCode, topic, PARTITION, beginning);
                log.info("Kafka 进度表无记录，以最早位置 {} 初始化任务 {}", start, taskCode);
            } else {
                start = stored;
            }
            currentOffset = start;

            if (start < beginning) {
                log.warn("Kafka 进度 {} 早于最早可读位置 {}（缺口 {} 条无法补算），条件推进到可读起点",
                        start, beginning, beginning - start);
                committer.commitBatch(taskCode, topic, PARTITION, start, beginning,
                        new KafkaBatchAggregationResult());
                currentOffset = beginning;
                state = State.READY;
                created.seek(topicPartition, beginning);
            } else if (start > end) {
                enterOutOfRange(start, end);
            } else if (start == end) {
                state = State.WAITING_END;
                created.seek(topicPartition, start);
            } else {
                state = State.READY;
                created.seek(topicPartition, start);
            }
            this.consumer = created;
        } catch (RuntimeException e) {
            closeQuietly(created);
            state = State.CLOSED;
            throw e;
        }
    }

    /**
     * 执行一轮：刷新末尾位置、按边界决定等待/告警/消费。
     * 空 poll 不写任何结果；全部跳过的批次只推进进度。
     */
    public synchronized void processOnce() {
        if (consumer == null) {
            open();
        }
        long end = endOffset(consumer);

        if (currentOffset > end) {
            enterOutOfRange(currentOffset, end);
            return;
        }
        if (currentOffset == end) {
            state = State.WAITING_END;
            consumer.seek(topicPartition, currentOffset);
            return;
        }

        state = State.READY;
        consumer.seek(topicPartition, currentOffset);
        ConsumerRecords<String, String> fetched = consumer.poll(Duration.ofMillis(pollTimeoutMs));
        List<ConsumerRecord<String, String>> records = fetched.records(topicPartition);
        if (records.isEmpty()) {
            return;
        }

        int limit = Math.min(records.size(), batchSize);
        List<ConsumerRecord<String, String>> slice = records.subList(0, limit);

        List<ParsedKafkaLog> valid = new ArrayList<>(slice.size());
        long lastProcessedOffset = currentOffset - 1;
        for (ConsumerRecord<String, String> record : slice) {
            long offset = record.offset();
            try {
                valid.add(parser.parse(record.value()));
            } catch (BadKafkaMessageException e) {
                log.warn("跳过无法处理的 Kafka 日志消息 topic={} partition={} offset={} 原因={}",
                        topic, PARTITION, offset, e.getMessage());
            }
            lastProcessedOffset = Math.max(lastProcessedOffset, offset);
        }
        long newOffset = lastProcessedOffset + 1;

        KafkaBatchAggregationResult result = aggregator.aggregate(taskCode, valid);
        try {
            committer.commitBatch(taskCode, topic, PARTITION, currentOffset, newOffset, result);
            currentOffset = newOffset;
        } catch (RuntimeException e) {
            recoverAfterCommitFailure(e);
        }
    }

    private void recoverAfterCommitFailure(RuntimeException cause) {
        log.warn("Kafka 批次提交失败，丢弃内存批次并重新读取库内已提交进度: {}", cause.toString());
        Long stored;
        try {
            stored = committer.readNextOffset(taskCode, topic, PARTITION);
        } catch (RuntimeException readError) {
            log.error("重新读取 Kafka 进度失败，保持内存位置 {} 等待下一轮", currentOffset, readError);
            return;
        }
        if (stored == null) {
            long beginning = beginningOffset(consumer);
            currentOffset = committer.initializeOffset(taskCode, topic, PARTITION, beginning);
        } else {
            currentOffset = stored;
        }
        consumer.seek(topicPartition, currentOffset);
    }

    private void enterOutOfRange(long offset, long end) {
        state = State.OUT_OF_RANGE;
        long now = clock.millis();
        if (lastAlarmMillis == null
                || now - lastAlarmMillis >= alarmIntervalSeconds * 1000L) {
            log.warn("Kafka 进度 {} 超出末尾位置 {}，暂停大屏消费并等待人工核对", offset, end);
            lastAlarmMillis = now;
        }
    }

    private long beginningOffset(Consumer<String, String> target) {
        Long value = target.beginningOffsets(Collections.singletonList(topicPartition))
                .get(topicPartition);
        return value != null ? value : 0L;
    }

    private long endOffset(Consumer<String, String> target) {
        Long value = target.endOffsets(Collections.singletonList(topicPartition))
                .get(topicPartition);
        return value != null ? value : 0L;
    }

    private Map<String, Object> buildConsumerProperties() {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers);
        props.put(ConsumerConfig.CLIENT_ID_CONFIG, clientId);
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG, false);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "none");
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class.getName());
        props.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, batchSize);
        return props;
    }

    private void closeQuietly(Consumer<String, String> target) {
        try {
            target.close();
        } catch (Exception e) {
            log.debug("关闭 Kafka 消费者失败: {}", e.toString());
        }
    }

    @Override
    public synchronized void close() {
        if (consumer != null) {
            closeQuietly(consumer);
            consumer = null;
        }
        state = State.CLOSED;
    }

    public synchronized long getCurrentOffset() { return currentOffset; }

    public synchronized State getState() { return state; }

    public synchronized boolean isOpen() { return consumer != null; }
}
