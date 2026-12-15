package com.bsoft.cdcconfig.largescreen.stats.kafka.consumer;

import com.bsoft.cdcconfig.common.kafka.KafkaClientConfigurationException;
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
import org.apache.kafka.clients.consumer.OffsetOutOfRangeException;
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
 *
 * 运行中每轮重新核对 Kafka 起止边界；位点越界时先重读 Oracle 已提交进度再决定
 * 推进/等待/暂停。提交失败或结果未知时丢弃内存批次，重读库内位点成功前不 poll、
 * 不解析、不重提。追平和越界时以可中断的有界间隔复查，避免紧循环。
 */
public class KafkaStatsConsumerEngine implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(KafkaStatsConsumerEngine.class);

    public static final int PARTITION = 0;

    public enum State { CLOSED, READY, WAITING_END, OUT_OF_RANGE, RECOVERING }

    /** 可中断的等待抽象，便于测试控制等待时长与中断行为。 */
    @FunctionalInterface
    public interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    private final String taskCode;
    private final String topic;
    private final int batchSize;
    private final Map<String, Object> clientProperties;
    private final String clientId;
    private final long pollTimeoutMs;
    private final long alarmIntervalSeconds;
    private final long retryBackoffMs;
    private final KafkaConsumerFactory consumerFactory;
    private final KafkaStatsBatchCommitter committer;
    private final KafkaLogMessageParser parser;
    private final KafkaBatchAggregator aggregator;
    private final Clock clock;
    private final Sleeper sleeper;

    private final TopicPartition topicPartition;
    private Consumer<String, String> consumer;
    private long currentOffset;
    private Long lastAlarmMillis;
    private boolean recovering;
    private State state = State.CLOSED;

    public KafkaStatsConsumerEngine(String taskCode,
                                    String topic,
                                    int batchSize,
                                    Map<String, Object> clientProperties,
                                    KafkaStatsProperties properties,
                                    KafkaConsumerFactory consumerFactory,
                                    KafkaStatsBatchCommitter committer,
                                    KafkaLogMessageParser parser,
                                    KafkaBatchAggregator aggregator,
                                    Clock clock) {
        this(taskCode, topic, batchSize, clientProperties, properties, consumerFactory,
                committer, parser, aggregator, clock, Thread::sleep);
    }

    public KafkaStatsConsumerEngine(String taskCode,
                                    String topic,
                                    int batchSize,
                                    Map<String, Object> clientProperties,
                                    KafkaStatsProperties properties,
                                    KafkaConsumerFactory consumerFactory,
                                    KafkaStatsBatchCommitter committer,
                                    KafkaLogMessageParser parser,
                                    KafkaBatchAggregator aggregator,
                                    Clock clock,
                                    Sleeper sleeper) {
        if (clientProperties == null || clientProperties.isEmpty()) {
            throw new KafkaClientConfigurationException(
                    "Kafka 客户端连接属性缺失，请检查 cdc.kafka 配置后重启");
        }
        this.taskCode = taskCode;
        this.topic = topic;
        this.batchSize = batchSize;
        this.clientProperties = Collections.unmodifiableMap(new HashMap<>(clientProperties));
        this.clientId = properties.getClientId();
        this.pollTimeoutMs = properties.getPollTimeoutMs();
        this.alarmIntervalSeconds = properties.getAlarmIntervalSeconds();
        this.retryBackoffMs = properties.getRetryBackoffMs();
        this.consumerFactory = consumerFactory;
        this.committer = committer;
        this.parser = parser;
        this.aggregator = aggregator;
        this.clock = clock;
        this.sleeper = sleeper;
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
            log.info("Kafka 认证及分区边界读取成功：task={} topic={} partition={} beginning={} end={}",
                    taskCode, topic, PARTITION, beginning, end);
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
                logOffsetReady();
            } else if (start > end) {
                enterOutOfRange(start, end);
            } else if (start == end) {
                state = State.WAITING_END;
                created.seek(topicPartition, start);
                logOffsetReady();
            } else {
                state = State.READY;
                created.seek(topicPartition, start);
                logOffsetReady();
            }
            this.consumer = created;
        } catch (RuntimeException e) {
            closeQuietly(created);
            state = State.CLOSED;
            throw e;
        }
    }

    /**
     * 执行一轮：恢复中只重读库内位点；否则刷新起止边界并决定等待/告警/消费。
     * 空 poll 不写任何结果；全部跳过的批次只推进进度。
     */
    public synchronized void processOnce() {
        if (consumer == null) {
            open();
        }
        if (recovering) {
            attemptRecovery();
            return;
        }

        long beginning = beginningOffset(consumer);
        long end = endOffset(consumer);

        if (currentOffset < beginning || currentOffset > end) {
            handleOutOfRange(beginning, end);
            return;
        }
        if (currentOffset == end) {
            state = State.WAITING_END;
            consumer.seek(topicPartition, currentOffset);
            pause(pollTimeoutMs);
            return;
        }

        readBatch();
    }

    /**
     * 位点越界：先重读 Oracle 已提交的 NEXT_OFFSET，再按 Kafka 起止边界决定推进缺口、
     * 等待还是暂停告警。处理完即结束本轮，由外层循环调度下一轮，本方法不再 poll；
     * 保证每轮最多一次 poll，避免越界异常在轮内递归重试绕过退避。
     */
    private void handleOutOfRange(long beginning, long end) {
        Long stored;
        try {
            stored = committer.readNextOffset(taskCode, topic, PARTITION);
        } catch (RuntimeException e) {
            enterRecovery(e);
            return;
        }
        long base = stored != null ? stored : currentOffset;
        currentOffset = base;

        if (base < beginning) {
            log.warn("Kafka 进度低于最早可读位置，仅推进进度并跳过缺口 task={} topic={} partition={} "
                            + "旧位点={} 起点={} 跳过区间=[{}, {}) 共{}条",
                    taskCode, topic, PARTITION, base, beginning, base, beginning, beginning - base);
            try {
                committer.commitBatch(taskCode, topic, PARTITION, base, beginning,
                        new KafkaBatchAggregationResult());
            } catch (RuntimeException e) {
                log.warn("越界推进冲突，按库内已提交位置恢复，异常类型：{}",
                        e.getClass().getSimpleName());
                enterRecovery(e);
                return;
            }
            currentOffset = beginning;
            state = State.READY;
            consumer.seek(topicPartition, currentOffset);
            pause(retryBackoffMs);
            return;
        }
        if (base > end) {
            enterOutOfRange(base, end);
            pause(retryBackoffMs);
            return;
        }
        if (base == end) {
            state = State.WAITING_END;
            consumer.seek(topicPartition, base);
            pause(pollTimeoutMs);
            return;
        }

        // 库内位点落在可读区间内：重新定位后结束本轮，下一轮再消费，不在本轮继续 poll。
        state = State.READY;
        consumer.seek(topicPartition, base);
        pause(retryBackoffMs);
    }

    private void readBatch() {
        state = State.READY;
        consumer.seek(topicPartition, currentOffset);
        ConsumerRecords<String, String> fetched;
        try {
            fetched = consumer.poll(Duration.ofMillis(pollTimeoutMs));
        } catch (OffsetOutOfRangeException e) {
            handleOutOfRange(beginningOffset(consumer), endOffset(consumer));
            return;
        }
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
            enterRecovery(e);
        }
    }

    /**
     * 提交失败或结果未知：丢弃内存批次并进入恢复状态。
     * 重读库内位点成功前不 poll、不解析、不重提批次。
     */
    private void enterRecovery(RuntimeException cause) {
        log.warn("Kafka 批次提交结果未知或失败，丢弃内存批次并重新读取库内已提交进度，异常类型：{}",
                cause.getClass().getSimpleName());
        recovering = true;
        state = State.RECOVERING;
        attemptRecovery();
    }

    /**
     * 重读 Oracle 已提交位点；失败时按回退间隔等待，保持恢复状态待下一轮。
     */
    private void attemptRecovery() {
        Long stored;
        try {
            stored = committer.readNextOffset(taskCode, topic, PARTITION);
        } catch (RuntimeException readError) {
            log.error("重新读取 Kafka 进度失败，保持恢复状态，{}ms 后重试，异常类型：{}",
                    retryBackoffMs, readError.getClass().getSimpleName());
            pause(retryBackoffMs);
            return;
        }

        if (stored == null) {
            long beginning = beginningOffset(consumer);
            currentOffset = committer.initializeOffset(taskCode, topic, PARTITION, beginning);
        } else {
            currentOffset = stored;
        }
        recovering = false;
        state = State.READY;
        consumer.seek(topicPartition, currentOffset);
        log.info("Kafka 进度恢复完成，按库内位置 {} 继续消费", currentOffset);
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

    /**
     * 可中断的有界等待；被中断时恢复中断标记并由调用方退出本轮。
     */
    private boolean pause(long millis) {
        if (millis <= 0) {
            return true;
        }
        try {
            sleeper.sleep(millis);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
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

    private void logOffsetReady() {
        log.info("Kafka 消费位点就绪：task={} topic={} partition={} state={} offset={}",
                taskCode, topic, PARTITION, state, currentOffset);
    }

    private Map<String, Object> buildConsumerProperties() {
        Map<String, Object> props = new HashMap<>(clientProperties);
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
            log.debug("关闭 Kafka 消费者失败，异常类型：{}", e.getClass().getSimpleName());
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
