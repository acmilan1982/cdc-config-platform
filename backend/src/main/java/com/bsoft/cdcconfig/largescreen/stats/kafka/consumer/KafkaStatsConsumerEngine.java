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
 * 单实例独占消费者的 poll/seek 主循环，按时间把跨 poll 增量一次性写入 Oracle。
 * 只消费配置 Topic 的分区 0；关闭自动提交与自动重置。
 * P 为 Oracle 已提交的下一位置，Q 为内存下一待读位置；未提交区间 [P,Q) 的增量
 * 只保存在内存，正常统计仅在到期检查点以 CAS P->Q 与五表增量同事务提交。
 */
public class KafkaStatsConsumerEngine implements AutoCloseable {

    private static final Logger log = LoggerFactory.getLogger(KafkaStatsConsumerEngine.class);

    public static final int PARTITION = 0;

    private static final int DEFAULT_FLUSH_INTERVAL_SECONDS = 60;

    public enum State { CLOSED, READY, WAITING_END, OUT_OF_RANGE, RECOVERING }

    /** 可中断的等待抽象，便于测试控制等待时长与中断行为。 */
    @FunctionalInterface
    public interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    /** 可注入的单调时间源，生产使用 System.nanoTime() 的差值。 */
    @FunctionalInterface
    public interface MonotonicClock {
        long nanoTime();
    }

    private final String taskCode;
    private final String topic;
    private final int batchSize;
    private final int flushIntervalSeconds;
    private final long flushIntervalNanos;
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
    private final MonotonicClock monotonicClock;
    private final Sleeper sleeper;

    private final TopicPartition topicPartition;
    private Consumer<String, String> consumer;
    private long committedOffset;
    private long nextOffset;
    private KafkaBatchAggregationResult pending = new KafkaBatchAggregationResult();
    private long timerStartNanos;
    private boolean timingStarted;
    private Long failedCommitP;
    private Long failedCommitQ;
    private Long lastAlarmMillis;
    private boolean recovering;
    private boolean replayBackoffPending;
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
        this(taskCode, topic, batchSize, DEFAULT_FLUSH_INTERVAL_SECONDS, clientProperties,
                properties, consumerFactory, committer, parser, aggregator, clock,
                System::nanoTime, Thread::sleep);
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
        this(taskCode, topic, batchSize, DEFAULT_FLUSH_INTERVAL_SECONDS, clientProperties,
                properties, consumerFactory, committer, parser, aggregator, clock,
                System::nanoTime, sleeper);
    }

    public KafkaStatsConsumerEngine(String taskCode,
                                    String topic,
                                    int batchSize,
                                    int flushIntervalSeconds,
                                    Map<String, Object> clientProperties,
                                    KafkaStatsProperties properties,
                                    KafkaConsumerFactory consumerFactory,
                                    KafkaStatsBatchCommitter committer,
                                    KafkaLogMessageParser parser,
                                    KafkaBatchAggregator aggregator,
                                    Clock clock,
                                    MonotonicClock monotonicClock) {
        this(taskCode, topic, batchSize, flushIntervalSeconds, clientProperties, properties,
                consumerFactory, committer, parser, aggregator, clock, monotonicClock,
                Thread::sleep);
    }

    public KafkaStatsConsumerEngine(String taskCode,
                                    String topic,
                                    int batchSize,
                                    int flushIntervalSeconds,
                                    Map<String, Object> clientProperties,
                                    KafkaStatsProperties properties,
                                    KafkaConsumerFactory consumerFactory,
                                    KafkaStatsBatchCommitter committer,
                                    KafkaLogMessageParser parser,
                                    KafkaBatchAggregator aggregator,
                                    Clock clock,
                                    MonotonicClock monotonicClock,
                                    Sleeper sleeper) {
        if (clientProperties == null || clientProperties.isEmpty()) {
            throw new KafkaClientConfigurationException(
                    "Kafka 客户端连接属性缺失，请检查 cdc.kafka 配置后重启");
        }
        if (batchSize < 1) {
            throw new IllegalArgumentException("batchSize must be positive");
        }
        if (flushIntervalSeconds < 1) {
            throw new IllegalArgumentException("flushIntervalSeconds must be positive");
        }
        this.taskCode = taskCode;
        this.topic = topic;
        this.batchSize = batchSize;
        this.flushIntervalSeconds = flushIntervalSeconds;
        this.flushIntervalNanos = flushIntervalSeconds * 1_000_000_000L;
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
        this.monotonicClock = monotonicClock;
        this.sleeper = sleeper;
        this.topicPartition = new TopicPartition(topic, PARTITION);
    }

    /**
     * 消费线程开始运行时调用，记录首次计时起点；重复调用不重置。
     */
    public synchronized void startTiming() {
        ensureTimingStarted();
    }

    /**
     * 打开消费者并以库内进度定位；库无进度时以最早位置初始化。
     * 允许重复调用：已在运行状态时直接返回。首次定位和过期缺口修正不刷新计时。
     */
    public synchronized void open() {
        ensureTimingStarted();
        if (consumer != null) {
            return;
        }
        Consumer<String, String> created = consumerFactory.create(buildConsumerProperties());
        this.consumer = created;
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
            committedOffset = start;
            nextOffset = start;
            pending = new KafkaBatchAggregationResult();

            if (start < beginning) {
                log.warn("Kafka 进度 {} 早于最早可读位置 {}（缺口 {} 条无法补算），条件推进到可读起点",
                        start, beginning, beginning - start);
                try {
                    committer.commitBatch(taskCode, topic, PARTITION, start, beginning,
                            new KafkaBatchAggregationResult());
                } catch (RuntimeException e) {
                    log.warn("首次过期缺口推进冲突，按库内已提交位置恢复，异常类型：{}",
                            e.getClass().getSimpleName());
                    enterRecovery("OPEN_GAP_COMMIT", null, null, e);
                    return;
                }
                committedOffset = beginning;
                nextOffset = beginning;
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
        } catch (RuntimeException e) {
            closeQuietly(created);
            this.consumer = null;
            state = State.CLOSED;
            throw e;
        }
    }

    /**
     * 执行一轮：恢复中只重读库内位点和分区边界；否则刷新起止边界并决定消费或越界处理。
     * 每轮最多一次 poll；批后、空 poll 和追平共用到期检查点。
     */
    public synchronized void processOnce() {
        ensureTimingStarted();
        if (consumer == null) {
            open();
        }
        if (recovering) {
            attemptRecovery();
            return;
        }
        if (replayBackoffPending) {
            if (!pause(retryBackoffMs)) {
                return;
            }
            replayBackoffPending = false;
        }

        long beginning = beginningOffset(consumer);
        long end = endOffset(consumer);

        if (nextOffset < beginning || nextOffset > end) {
            handleOutOfRange();
            return;
        }
        if (nextOffset == end) {
            if (!checkExpiryAndCommit()) {
                return;
            }
            state = State.WAITING_END;
            consumer.seek(topicPartition, nextOffset);
            pause(pollTimeoutMs);
            return;
        }

        readBatch();
    }

    /**
     * 位点越界：废弃内存未确认增量，独立重读库内进度与分区边界后再定位。
     * 处理完即结束本轮，不在本方法内 poll；恢复或补位失败时按退避重读。
     */
    private void handleOutOfRange() {
        pending = new KafkaBatchAggregationResult();
        failedCommitP = null;
        failedCommitQ = null;
        replayBackoffPending = false;

        Long stored;
        try {
            stored = committer.readNextOffset(taskCode, topic, PARTITION);
        } catch (RuntimeException e) {
            enterRecovery("OUT_OF_RANGE_READ", null, null, e);
            return;
        }
        long beginning;
        long end;
        try {
            beginning = beginningOffset(consumer);
            end = endOffset(consumer);
        } catch (RuntimeException boundaryError) {
            if (isTerminalConsumerFailure(boundaryError)) {
                throw boundaryError;
            }
            log.error("越界处理时读取 Kafka 分区边界失败，保持恢复状态，{}ms 后重试，异常类型：{}",
                    retryBackoffMs, boundaryError.getClass().getSimpleName());
            enterRecoveryState("OUT_OF_RANGE_BOUNDARY", null, null, boundaryError);
            pause(retryBackoffMs);
            return;
        }

        long base;
        if (stored == null) {
            try {
                base = committer.initializeOffset(taskCode, topic, PARTITION, beginning);
            } catch (RuntimeException e) {
                enterRecovery("OUT_OF_RANGE_INIT", null, null, e);
                return;
            }
        } else {
            base = stored;
        }
        committedOffset = base;
        nextOffset = base;
        recovering = false;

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
                enterRecovery("OUT_OF_RANGE_GAP_COMMIT", null, null, e);
                return;
            }
            committedOffset = beginning;
            nextOffset = beginning;
            state = State.READY;
            consumer.seek(topicPartition, beginning);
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
        consumer.seek(topicPartition, nextOffset);
        ConsumerRecords<String, String> fetched;
        try {
            fetched = consumer.poll(Duration.ofMillis(pollTimeoutMs));
        } catch (OffsetOutOfRangeException e) {
            handleOutOfRange();
            return;
        }
        List<ConsumerRecord<String, String>> records = fetched.records(topicPartition);
        if (records.isEmpty()) {
            checkExpiryAndCommit();
            return;
        }

        int limit = Math.min(records.size(), batchSize);
        List<ConsumerRecord<String, String>> slice = records.subList(0, limit);

        List<ParsedKafkaLog> valid = new ArrayList<>(slice.size());
        long lastProcessedOffset = nextOffset - 1;
        try {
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
            long newOffset = Math.addExact(lastProcessedOffset, 1L);
            KafkaBatchAggregationResult pollResult = aggregator.aggregate(taskCode, valid);
            pending.mergeFrom(pollResult);
            nextOffset = newOffset;
        } catch (RuntimeException e) {
            enterRecovery("AGGREGATE", null, null, e);
            return;
        }

        checkExpiryAndCommit();
    }

    /**
     * 到期检查点：存在待提交进度且距计时起点达到间隔时，整个 [P,Q) 区间只提交一次。
     * 提交成功后置 P=Q、清空增量并从完成时刻重新计时。
     */
    private boolean checkExpiryAndCommit() {
        if (nextOffset <= committedOffset) {
            return true;
        }
        long now = monotonicClock.nanoTime();
        if (now - timerStartNanos < flushIntervalNanos) {
            return true;
        }
        long expectedP = committedOffset;
        long targetQ = nextOffset;
        try {
            committer.commitBatch(taskCode, topic, PARTITION, expectedP, targetQ, pending);
        } catch (RuntimeException e) {
            enterRecovery("COMMIT", expectedP, targetQ, e);
            return false;
        }
        committedOffset = targetQ;
        pending = new KafkaBatchAggregationResult();
        replayBackoffPending = false;
        timerStartNanos = monotonicClock.nanoTime();
        return true;
    }

    /**
     * 提交失败、结果未知、CAS 冲突、聚合完整性异常或越界异常：废弃未确认缓存并进入恢复。
     * 重读库内进度成功前不 poll、不解析、不重提批次。
     */
    private void enterRecovery(String phase, Long attemptP, Long attemptQ, RuntimeException cause) {
        enterRecoveryState(phase, attemptP, attemptQ, cause);
        attemptRecovery();
    }

    private void enterRecoveryState(String phase, Long attemptP, Long attemptQ,
                                    RuntimeException cause) {
        log.warn("Kafka 待提交区间异常，废弃未确认增量并重读库内进度：phase={} oldP={} targetQ={} "
                        + "异常类型={}",
                phase, attemptP != null ? attemptP : committedOffset,
                attemptQ != null ? attemptQ : nextOffset, cause.getClass().getSimpleName());
        pending = new KafkaBatchAggregationResult();
        nextOffset = committedOffset;
        recovering = true;
        state = State.RECOVERING;
        replayBackoffPending = false;
        if (attemptP != null) {
            failedCommitP = attemptP;
            failedCommitQ = attemptQ;
        } else {
            failedCommitP = null;
            failedCommitQ = null;
        }
    }

    /**
     * 独立重读 Oracle 已提交位点与分区边界，再按库内位置定位。
     * 读取失败时按退避间隔等待并保持恢复状态，期间不 poll、不写入。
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

        long beginning;
        long end;
        try {
            beginning = beginningOffset(consumer);
            end = endOffset(consumer);
        } catch (RuntimeException boundaryError) {
            if (isTerminalConsumerFailure(boundaryError)) {
                throw boundaryError;
            }
            log.error("恢复时读取 Kafka 分区边界失败，保持恢复状态，{}ms 后重试，异常类型：{}",
                    retryBackoffMs, boundaryError.getClass().getSimpleName());
            pause(retryBackoffMs);
            return;
        }

        long base;
        if (stored == null) {
            try {
                base = committer.initializeOffset(taskCode, topic, PARTITION, beginning);
            } catch (RuntimeException initError) {
                log.error("恢复时重新建立 Kafka 进度失败，保持恢复状态，{}ms 后重试，异常类型：{}",
                        retryBackoffMs, initError.getClass().getSimpleName());
                pause(retryBackoffMs);
                return;
            }
        } else {
            base = stored;
        }

        boolean confirmedCommit = stored != null && failedCommitP != null && failedCommitQ != null
                && base == failedCommitQ.longValue()
                && failedCommitQ.longValue() > failedCommitP.longValue();
        boolean replayAtOriginalP = !confirmedCommit && stored != null
                && failedCommitP != null && failedCommitQ != null
                && base == failedCommitP.longValue()
                && failedCommitQ.longValue() > failedCommitP.longValue();
        committedOffset = base;
        nextOffset = base;
        pending = new KafkaBatchAggregationResult();
        recovering = false;
        replayBackoffPending = false;
        failedCommitP = null;
        failedCommitQ = null;
        if (confirmedCommit) {
            timerStartNanos = monotonicClock.nanoTime();
            log.info("恢复确认上次统计事务已提交：task={} topic={} partition={} P=Q={}，重新计时",
                    taskCode, topic, PARTITION, base);
        }

        if (base < beginning) {
            log.warn("恢复后 Kafka 进度低于最早可读位置，仅推进进度并跳过缺口 task={} topic={} "
                            + "partition={} 旧位点={} 起点={} 跳过区间=[{}, {}) 共{}条",
                    taskCode, topic, PARTITION, base, beginning, base, beginning, beginning - base);
            try {
                committer.commitBatch(taskCode, topic, PARTITION, base, beginning,
                        new KafkaBatchAggregationResult());
            } catch (RuntimeException e) {
                log.warn("恢复后越界推进冲突，保持恢复状态，{}ms 后重试，异常类型：{}",
                        retryBackoffMs, e.getClass().getSimpleName());
                recovering = true;
                state = State.RECOVERING;
                pause(retryBackoffMs);
                return;
            }
            committedOffset = beginning;
            nextOffset = beginning;
            state = State.READY;
            consumer.seek(topicPartition, beginning);
            log.info("Kafka 进度恢复完成，按库内位置 {} 继续消费", beginning);
            return;
        }
        if (base > end) {
            enterOutOfRange(base, end);
            return;
        }
        if (base == end) {
            state = State.WAITING_END;
            consumer.seek(topicPartition, base);
            log.info("Kafka 进度恢复完成，按库内位置 {} 继续消费", base);
            return;
        }
        state = State.READY;
        if (replayAtOriginalP) {
            replayBackoffPending = true;
        }
        consumer.seek(topicPartition, base);
        log.info("Kafka 进度恢复完成，按库内位置 {} 继续消费", base);
    }

    private boolean isTerminalConsumerFailure(RuntimeException error) {
        return KafkaConsumerFailureClassifier.classify(error)
                != KafkaConsumerFailureClassifier.Category.TRANSIENT;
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

    private void ensureTimingStarted() {
        if (!timingStarted) {
            timingStarted = true;
            timerStartNanos = monotonicClock.nanoTime();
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
        log.info("Kafka 消费位点就绪：task={} topic={} partition={} state={} offset={} "
                        + "flushIntervalSeconds={}",
                taskCode, topic, PARTITION, state, nextOffset, flushIntervalSeconds);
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
        pending = new KafkaBatchAggregationResult();
        replayBackoffPending = false;
        state = State.CLOSED;
    }

    /** 内存下一待读位置 Q。 */
    public synchronized long getCurrentOffset() { return nextOffset; }

    /** Oracle 已提交的下一位置 P。 */
    public synchronized long getCommittedOffset() { return committedOffset; }

    public synchronized State getState() { return state; }

    public synchronized boolean isOpen() { return consumer != null; }
}
