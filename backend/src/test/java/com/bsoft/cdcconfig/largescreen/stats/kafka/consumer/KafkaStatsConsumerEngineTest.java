package com.bsoft.cdcconfig.largescreen.stats.kafka.consumer;

import com.bsoft.cdcconfig.common.kafka.KafkaClientPropertiesBuilder;
import com.bsoft.cdcconfig.common.kafka.KafkaConnectionProperties;
import com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm.KafkaBatchAggregationResult;
import com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm.KafkaBatchAggregator;
import com.bsoft.cdcconfig.largescreen.stats.kafka.config.KafkaStatsProperties;
import com.bsoft.cdcconfig.largescreen.stats.kafka.message.KafkaLogMessageParser;
import com.bsoft.cdcconfig.largescreen.stats.kafka.progress.KafkaOffsetConflictException;
import com.bsoft.cdcconfig.largescreen.stats.kafka.progress.KafkaStatsBatchCommitter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.config.SaslConfigs;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class KafkaStatsConsumerEngineTest {

    private static final String TASK = "LARGE_SCREEN_KAFKA_STATS";
    private static final String TOPIC = "cdc.sync.server.logs.v1";
    private static final TopicPartition TP = new TopicPartition(TOPIC, 0);

    private RetainingMockConsumer consumer(long beginning, long end) {
        RetainingMockConsumer c = new RetainingMockConsumer();
        c.assign(Collections.singletonList(TP));
        c.setBeginning(TP, beginning);
        c.setEnd(TP, end);
        return c;
    }

    private void addRecord(RetainingMockConsumer c, long offset, String value) {
        c.addRecord(new ConsumerRecord<>(TOPIC, 0, offset, null, value));
    }

    private String success(String id) {
        return "{\"resultCode\":0,\"targetTime\":\"2026-01-02 03:04:05\","
                + "\"sourceDataSourceId\":\"DS" + id + "\",\"targetDataSourceId\":\"TD" + id + "\"}";
    }

    private String failure(String id) {
        return "{\"resultCode\":1,\"targetTime\":\"2026-01-02 03:04:05\","
                + "\"sourceDataSourceId\":\"DS" + id + "\",\"targetDataSourceId\":\"TD" + id + "\"}";
    }

    private KafkaStatsConsumerEngine engine(RetainingMockConsumer c,
                                            FakeCommitter committer, int batchSize) {
        return engine(c, committer, batchSize, 0L, millis -> { });
    }

    private KafkaStatsConsumerEngine engine(RetainingMockConsumer c,
                                            FakeCommitter committer, int batchSize,
                                            KafkaStatsConsumerEngine.Sleeper sleeper) {
        return engine(c, committer, batchSize, 0L, sleeper);
    }

    private KafkaStatsConsumerEngine engine(RetainingMockConsumer c,
                                            FakeCommitter committer, int batchSize,
                                            long retryBackoffMs,
                                            KafkaStatsConsumerEngine.Sleeper sleeper) {
        KafkaStatsProperties props = new KafkaStatsProperties();
        props.setPollTimeoutMs(10L);
        props.setAlarmIntervalSeconds(0L);
        props.setRetryBackoffMs(retryBackoffMs);
        KafkaConnectionProperties connectionProperties = KafkaConnectionProperties.of(
                "mock:9092", "SASL_PLAINTEXT", "PLAIN", "test-user", "test-pass");
        Map<String, Object> clientProperties =
                new KafkaClientPropertiesBuilder().build(connectionProperties);
        return new KafkaStatsConsumerEngine(TASK, TOPIC, batchSize, clientProperties, props,
                configs -> c, committer, new KafkaLogMessageParser(new ObjectMapper()),
                new KafkaBatchAggregator(), Clock.systemDefaultZone(), sleeper);
    }

    @Test
    @SuppressWarnings("unchecked")
    void copiesClientPropertiesAndAppendsDedicatedSettings() {
        RetainingMockConsumer c = consumer(0, 0);
        FakeCommitter committer = new FakeCommitter(0L);
        KafkaStatsProperties props = new KafkaStatsProperties();
        props.setClientId("client-x");
        props.setPollTimeoutMs(10L);
        props.setRetryBackoffMs(3L);
        Map<String, Object> supplied = new HashMap<>();
        supplied.put(CommonClientConfigs.BOOTSTRAP_SERVERS_CONFIG, "mock:9092");
        supplied.put(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG, "SASL_PLAINTEXT");
        supplied.put(SaslConfigs.SASL_MECHANISM, "PLAIN");
        supplied.put(SaslConfigs.SASL_JAAS_CONFIG, "jaas");
        Map<String, Object>[] captured = new Map[1];
        KafkaStatsConsumerEngine engine = new KafkaStatsConsumerEngine(
                TASK, TOPIC, 7, supplied, props,
                configs -> { captured[0] = configs; return c; },
                committer, new KafkaLogMessageParser(new ObjectMapper()),
                new KafkaBatchAggregator(), Clock.systemUTC());
        supplied.put("post-construction", "mutated");
        supplied.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG, 999);

        engine.open();

        assertNotNull(captured[0]);
        assertNotSame(supplied, captured[0]);
        assertFalse(captured[0].containsKey("post-construction"));
        assertEquals("mock:9092", captured[0].get(CommonClientConfigs.BOOTSTRAP_SERVERS_CONFIG));
        assertEquals("SASL_PLAINTEXT",
                captured[0].get(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG));
        assertEquals("PLAIN", captured[0].get(SaslConfigs.SASL_MECHANISM));
        assertEquals("jaas", captured[0].get(SaslConfigs.SASL_JAAS_CONFIG));
        assertEquals("client-x", captured[0].get(ConsumerConfig.CLIENT_ID_CONFIG));
        assertEquals(Boolean.FALSE, captured[0].get(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG));
        assertEquals("none", captured[0].get(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG));
        assertEquals(StringDeserializer.class.getName(),
                captured[0].get(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG));
        assertEquals(StringDeserializer.class.getName(),
                captured[0].get(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG));
        assertEquals(7, captured[0].get(ConsumerConfig.MAX_POLL_RECORDS_CONFIG));
        engine.close();
    }

    @Test
    void initializesFromBeginningAndCommitsOffsets() {
        RetainingMockConsumer c = consumer(0, 2);
        addRecord(c, 0, success("1"));
        addRecord(c, 1, failure("2"));
        FakeCommitter committer = new FakeCommitter(null);
        KafkaStatsConsumerEngine engine = engine(c, committer, 100);

        engine.open();
        assertEquals(0L, engine.getCurrentOffset());
        assertEquals(0L, committer.dbOffset);

        engine.processOnce();

        assertEquals(2L, engine.getCurrentOffset());
        assertEquals(1, committer.commits);
        assertEquals(0L, committer.lastOld);
        assertEquals(2L, committer.lastNew);
        assertEquals(1L, committer.lastResult.getTotalSuccessIncrement());
        assertEquals(1L, committer.lastResult.getTotalErrorIncrement());
    }

    @Test
    void resumesFromNonZeroProgress() {
        RetainingMockConsumer c = consumer(100, 200);
        addRecord(c, 150, success("1"));
        FakeCommitter committer = new FakeCommitter(150L);
        KafkaStatsConsumerEngine engine = engine(c, committer, 100);

        engine.open();
        assertEquals(150L, engine.getCurrentOffset());

        engine.processOnce();

        assertEquals(151L, engine.getCurrentOffset());
        assertEquals(150L, committer.lastOld);
        assertEquals(151L, committer.lastNew);
    }

    @Test
    void advancesToBeginningWhenProgressIsBehindRetention() {
        RetainingMockConsumer c = consumer(100, 200);
        addRecord(c, 100, success("1"));
        FakeCommitter committer = new FakeCommitter(80L);
        KafkaStatsConsumerEngine engine = engine(c, committer, 100);

        engine.open();

        assertEquals(100L, engine.getCurrentOffset());
        assertEquals(1, committer.commits);
        assertEquals(80L, committer.lastOld);
        assertEquals(100L, committer.lastNew);
        assertFalse(committer.lastResult.hasIncrements());

        engine.processOnce();
        assertEquals(101L, engine.getCurrentOffset());
        assertEquals(100L, committer.lastOld);
        assertEquals(101L, committer.lastNew);
    }

    @Test
    void waitsAtEndThenConsumesNewRecord() {
        RetainingMockConsumer c = consumer(200, 200);
        FakeCommitter committer = new FakeCommitter(200L);
        KafkaStatsConsumerEngine engine = engine(c, committer, 100);

        engine.open();
        assertEquals(KafkaStatsConsumerEngine.State.WAITING_END, engine.getState());
        engine.processOnce();
        assertEquals(0, committer.commits);

        addRecord(c, 200, success("1"));
        c.setEnd(TP, 201L);

        engine.processOnce();
        assertEquals(201L, engine.getCurrentOffset());
        assertEquals(1, committer.commits);
        assertEquals(200L, committer.lastOld);
        assertEquals(201L, committer.lastNew);
    }

    @Test
    void pausesWhenProgressExceedsEnd() {
        RetainingMockConsumer c = consumer(100, 200);
        FakeCommitter committer = new FakeCommitter(205L);
        KafkaStatsConsumerEngine engine = engine(c, committer, 100);

        engine.open();
        assertEquals(KafkaStatsConsumerEngine.State.OUT_OF_RANGE, engine.getState());

        engine.processOnce();
        assertEquals(205L, engine.getCurrentOffset());
        assertEquals(0, committer.commits);
    }

    @Test
    void truncatesOversizedPollAndReReadsRemainder() {
        RetainingMockConsumer c = consumer(0, 3);
        addRecord(c, 0, success("1"));
        addRecord(c, 1, success("2"));
        addRecord(c, 2, success("3"));
        FakeCommitter committer = new FakeCommitter(null);
        KafkaStatsConsumerEngine engine = engine(c, committer, 2);

        engine.open();
        engine.processOnce();
        assertEquals(2L, engine.getCurrentOffset());
        assertEquals(2L, committer.lastNew);

        engine.processOnce();
        assertEquals(3L, engine.getCurrentOffset());
        assertEquals(2L, committer.lastOld);
        assertEquals(3L, committer.lastNew);
        assertEquals(2, committer.commits);
    }

    @Test
    void savedOffsetFollowsKafkaOffsetNotRecordCount() {
        RetainingMockConsumer c = consumer(100, 106);
        addRecord(c, 100, success("1"));
        addRecord(c, 105, success("2"));
        FakeCommitter committer = new FakeCommitter(null);
        KafkaStatsConsumerEngine engine = engine(c, committer, 100);

        engine.open();
        engine.processOnce();

        assertEquals(106L, engine.getCurrentOffset());
        assertEquals(106L, committer.lastNew);
    }

    @Test
    void skipsBadMessageButAdvancesPastIt() {
        RetainingMockConsumer c = consumer(0, 2);
        addRecord(c, 0, "not-json");
        addRecord(c, 1, success("1"));
        FakeCommitter committer = new FakeCommitter(null);
        KafkaStatsConsumerEngine engine = engine(c, committer, 100);

        engine.open();
        engine.processOnce();

        assertEquals(2L, engine.getCurrentOffset());
        assertEquals(2L, committer.lastNew);
        assertEquals(1L, committer.lastResult.getTotalSuccessIncrement());
    }

    @Test
    void allSkippedBatchOnlyAdvancesProgress() {
        RetainingMockConsumer c = consumer(0, 2);
        addRecord(c, 0, "bad-1");
        addRecord(c, 1, "{\"resultCode\":9}");
        FakeCommitter committer = new FakeCommitter(null);
        KafkaStatsConsumerEngine engine = engine(c, committer, 100);

        engine.open();
        engine.processOnce();

        assertEquals(2L, engine.getCurrentOffset());
        assertEquals(1, committer.commits);
        assertEquals(2L, committer.lastNew);
        assertFalse(committer.lastResult.hasIncrements());
    }

    @Test
    void emptyPollWritesNothing() {
        RetainingMockConsumer c = consumer(0, 5);
        FakeCommitter committer = new FakeCommitter(0L);
        KafkaStatsConsumerEngine engine = engine(c, committer, 100);

        engine.open();
        engine.processOnce();

        assertEquals(0L, engine.getCurrentOffset());
        assertEquals(0, committer.commits);
    }

    @Test
    void commitFailureReReadsProgressAndRetriesSameBatch() {
        RetainingMockConsumer c = consumer(0, 2);
        addRecord(c, 0, success("1"));
        addRecord(c, 1, success("2"));
        FakeCommitter committer = new FakeCommitter(0L);
        committer.nextFailure = new RuntimeException("db down");
        KafkaStatsConsumerEngine engine = engine(c, committer, 100);

        engine.open();
        engine.processOnce();
        assertEquals(0L, engine.getCurrentOffset());
        assertEquals(0, committer.commits);

        engine.processOnce();
        assertEquals(2L, engine.getCurrentOffset());
        assertEquals(1, committer.commits);
    }

    @Test
    void unknownCommitResultDoesNotDoubleCount() {
        RetainingMockConsumer c = consumer(0, 2);
        addRecord(c, 0, success("1"));
        addRecord(c, 1, success("2"));
        FakeCommitter committer = new FakeCommitter(0L);
        committer.failAfterApply = true;
        KafkaStatsConsumerEngine engine = engine(c, committer, 100);

        engine.open();
        engine.processOnce();

        // applied on the DB side; recovery adopts the committed offset
        assertEquals(2L, engine.getCurrentOffset());
        assertEquals(1, committer.commits);

        engine.processOnce();
        assertEquals(2L, engine.getCurrentOffset());
        assertEquals(1, committer.commits);
    }

    @Test
    void restartResumesFromCommittedProgress() {
        RetainingMockConsumer first = consumer(0, 2);
        addRecord(first, 0, success("1"));
        addRecord(first, 1, success("2"));
        FakeCommitter committer = new FakeCommitter(null);

        KafkaStatsConsumerEngine engine1 = engine(first, committer, 100);
        engine1.open();
        engine1.processOnce();
        assertEquals(2L, committer.dbOffset);
        assertEquals(1, committer.commits);

        RetainingMockConsumer second = consumer(0, 2);
        addRecord(second, 0, success("1"));
        addRecord(second, 1, success("2"));
        KafkaStatsConsumerEngine engine2 = engine(second, committer, 100);
        engine2.open();
        engine2.processOnce();

        assertEquals(2L, engine2.getCurrentOffset());
        assertEquals(1, committer.commits);
    }

    @Test
    void samePositionRaceRepositionsToCommittedValue() {
        RetainingMockConsumer c = consumer(0, 5);
        addRecord(c, 0, success("1"));
        addRecord(c, 1, success("2"));
        FakeCommitter committer = new FakeCommitter(0L);
        committer.raceAdvanceTo = 3L;
        KafkaStatsConsumerEngine engine = engine(c, committer, 100);

        engine.open();
        engine.processOnce();

        assertEquals(3L, engine.getCurrentOffset());
        assertEquals(0, committer.commits);
    }

    @Test
    void rechecksBeginningWhenRetentionAdvancesAfterOpen() {
        RetainingMockConsumer c = consumer(0, 10);
        addRecord(c, 5, success("5"));
        FakeCommitter committer = new FakeCommitter(0L);
        KafkaStatsConsumerEngine engine = engine(c, committer, 100);
        engine.open();
        assertEquals(0L, engine.getCurrentOffset());

        // retention advances the earliest readable offset while the consumer is running
        c.setBeginning(TP, 5L);

        // round 1: out-of-range handling only advances the gap, no poll this round
        engine.processOnce();
        assertEquals(0, c.getPollCount());
        assertEquals(1, committer.calls.size());
        assertCommit(committer.calls.get(0), 0L, 5L, false);
        assertEquals(5L, engine.getCurrentOffset());

        // round 2: now in range, consume the first record
        engine.processOnce();
        assertEquals(1, c.getPollCount());
        assertEquals(2, committer.calls.size());
        assertCommit(committer.calls.get(1), 5L, 6L, true);
        assertEquals(1L, committer.calls.get(1).successIncrement);
        assertEquals(6L, engine.getCurrentOffset());
        assertEquals(KafkaStatsConsumerEngine.State.READY, engine.getState());
    }

    @Test
    void consecutiveRetentionAdvanceOnlyAdvancesProgressAcrossRounds() {
        RetainingMockConsumer c = consumer(0, 10);
        FakeCommitter committer = new FakeCommitter(0L);
        KafkaStatsConsumerEngine engine = engine(c, committer, 100);
        engine.open();

        // retention keeps advancing; each round advances only the gap, never polls
        c.setBeginning(TP, 3L);
        engine.processOnce();
        assertEquals(0, c.getPollCount());
        assertEquals(1, committer.calls.size());
        assertCommit(committer.calls.get(0), 0L, 3L, false);

        c.setBeginning(TP, 5L);
        engine.processOnce();
        assertEquals(0, c.getPollCount());
        assertEquals(2, committer.calls.size());
        assertCommit(committer.calls.get(1), 3L, 5L, false);

        // once in range, the next round consumes; the skipped gap is not counted as success
        addRecord(c, 5, success("5"));
        engine.processOnce();
        assertEquals(1, c.getPollCount());
        assertEquals(3, committer.calls.size());
        assertCommit(committer.calls.get(2), 5L, 6L, true);
        assertEquals(1L, committer.calls.get(2).successIncrement);
        assertEquals(6L, engine.getCurrentOffset());
    }

    @Test
    void consecutiveOutOfRangeEndsRoundBeforeRetryAndAppliesOnce() {
        RetainingMockConsumer c = consumer(0, 3);
        addRecord(c, 0, success("1"));
        addRecord(c, 1, success("2"));
        addRecord(c, 2, success("3"));
        FakeCommitter committer = new FakeCommitter(0L);
        RecordingSleeper sleeper = new RecordingSleeper();
        KafkaStatsConsumerEngine engine = engine(c, committer, 100, 7L, sleeper);
        engine.open();

        // two polls report offset-out-of-range even after repositioning to the committed 0
        c.failNextPollsWithOutOfRange(2);

        engine.processOnce();
        assertEquals(1, c.getPollCount());
        assertEquals(0, committer.commits);
        assertEquals(KafkaStatsConsumerEngine.State.READY, engine.getState());
        assertEquals(1, sleeper.durations.size());
        assertEquals(7L, sleeper.durations.get(0));

        engine.processOnce();
        assertEquals(2, c.getPollCount());
        assertEquals(0, committer.commits);
        assertEquals(2, sleeper.durations.size());
        assertEquals(7L, sleeper.durations.get(1));

        // range recovers: the first record is consumed exactly once
        engine.processOnce();
        assertEquals(3, c.getPollCount());
        assertEquals(1, committer.commits);
        assertEquals(0L, committer.lastOld);
        assertEquals(3L, committer.lastNew);
        assertEquals(3L, committer.lastResult.getTotalSuccessIncrement());
        assertEquals(3L, engine.getCurrentOffset());

        // no duplicate delivery on the following round
        engine.processOnce();
        assertEquals(1, committer.commits);
    }

    @Test
    void recoversFromDbPositionAfterAdvanceConflict() {
        RetainingMockConsumer c = consumer(0, 10);
        addRecord(c, 7, success("7"));
        FakeCommitter committer = new FakeCommitter(0L);
        KafkaStatsConsumerEngine engine = engine(c, committer, 100);
        engine.open();

        c.setBeginning(TP, 5L);
        committer.raceAdvanceTo = 7L;

        engine.processOnce();

        assertEquals(7L, engine.getCurrentOffset());
        assertEquals(0, committer.commits);
        assertEquals(KafkaStatsConsumerEngine.State.READY, engine.getState());

        engine.processOnce();
        assertEquals(8L, engine.getCurrentOffset());
        assertEquals(1, committer.commits);
        assertEquals(7L, committer.lastOld);
        assertEquals(8L, committer.lastNew);
        assertEquals(1L, committer.lastResult.getTotalSuccessIncrement());
    }

    @Test
    void recoveryRetriesDbReadWithoutPollingUntilSuccess() {
        RetainingMockConsumer c = consumer(0, 2);
        addRecord(c, 0, success("1"));
        addRecord(c, 1, success("2"));
        FakeCommitter committer = new FakeCommitter(0L);
        KafkaStatsConsumerEngine engine = engine(c, committer, 100);
        engine.open();

        committer.nextFailure = new RuntimeException("commit result unknown");
        committer.readFailuresRemaining = 1;

        engine.processOnce();
        assertEquals(KafkaStatsConsumerEngine.State.RECOVERING, engine.getState());
        int pollsAfterFailure = c.getPollCount();
        assertEquals(0L, engine.getCurrentOffset());
        assertEquals(0, committer.commits);

        engine.processOnce();
        assertEquals(KafkaStatsConsumerEngine.State.READY, engine.getState());
        assertEquals(pollsAfterFailure, c.getPollCount());
        assertEquals(0L, engine.getCurrentOffset());

        engine.processOnce();
        assertEquals(2L, engine.getCurrentOffset());
        assertEquals(1, committer.commits);
        assertEquals(2L, committer.lastResult.getTotalSuccessIncrement());
    }

    @Test
    void boundedWaitAtEndUsesConfiguredInterval() {
        RetainingMockConsumer c = consumer(200, 200);
        FakeCommitter committer = new FakeCommitter(200L);
        RecordingSleeper sleeper = new RecordingSleeper();
        KafkaStatsConsumerEngine engine = engine(c, committer, 100, sleeper);
        engine.open();

        engine.processOnce();

        assertEquals(KafkaStatsConsumerEngine.State.WAITING_END, engine.getState());
        assertEquals(Collections.singletonList(10L), sleeper.durations);
        assertEquals(200L, engine.getCurrentOffset());
        assertEquals(0, committer.commits);
    }

    @Test
    void outOfRangeRechecksAtControlledInterval() {
        RetainingMockConsumer c = consumer(100, 200);
        FakeCommitter committer = new FakeCommitter(205L);
        RecordingSleeper sleeper = new RecordingSleeper();
        KafkaStatsConsumerEngine engine = engine(c, committer, 100, 25L, sleeper);
        engine.open();

        engine.processOnce();

        assertEquals(KafkaStatsConsumerEngine.State.OUT_OF_RANGE, engine.getState());
        assertEquals(Collections.singletonList(25L), sleeper.durations);
        assertEquals(205L, engine.getCurrentOffset());
        assertEquals(0, committer.commits);
    }

    @Test
    void interruptExitsBoundedWait() {
        RetainingMockConsumer c = consumer(200, 200);
        FakeCommitter committer = new FakeCommitter(200L);
        KafkaStatsConsumerEngine engine = engine(c, committer, 100,
                millis -> { throw new InterruptedException("stop"); });
        engine.open();
        try {
            engine.processOnce();

            assertTrue(Thread.currentThread().isInterrupted());
            assertEquals(KafkaStatsConsumerEngine.State.WAITING_END, engine.getState());
            assertEquals(0, committer.commits);
        } finally {
            Thread.interrupted();
        }
    }

    @Test
    void skipsOversizedResultCodeAsBadMessage() {
        RetainingMockConsumer c = consumer(0, 2);
        addRecord(c, 0, "{\"resultCode\":4294967296,\"targetTime\":\"2026-01-02 03:04:05\"}");
        addRecord(c, 1, success("1"));
        FakeCommitter committer = new FakeCommitter(0L);
        KafkaStatsConsumerEngine engine = engine(c, committer, 100);

        engine.open();
        engine.processOnce();

        assertEquals(2L, engine.getCurrentOffset());
        assertEquals(2L, committer.lastNew);
        assertEquals(1L, committer.lastResult.getTotalSuccessIncrement());
    }

    private static void assertCommit(CommitCall call, long oldOffset, long newOffset,
                                     boolean hasIncrements) {
        assertEquals(oldOffset, call.oldOffset);
        assertEquals(newOffset, call.newOffset);
        assertEquals(hasIncrements, call.hasIncrements);
    }

    static final class RecordingSleeper implements KafkaStatsConsumerEngine.Sleeper {
        final List<Long> durations = new ArrayList<>();

        @Override
        public void sleep(long millis) {
            durations.add(millis);
        }
    }

    static final class CommitCall {
        final long oldOffset;
        final long newOffset;
        final boolean hasIncrements;
        final long successIncrement;

        CommitCall(long oldOffset, long newOffset, boolean hasIncrements, long successIncrement) {
            this.oldOffset = oldOffset;
            this.newOffset = newOffset;
            this.hasIncrements = hasIncrements;
            this.successIncrement = successIncrement;
        }
    }

    static final class FakeCommitter implements KafkaStatsBatchCommitter {

        Long dbOffset;
        int commits;
        long lastOld = Long.MIN_VALUE;
        long lastNew = Long.MIN_VALUE;
        KafkaBatchAggregationResult lastResult;
        RuntimeException nextFailure;
        boolean failAfterApply;
        Long raceAdvanceTo;
        int readFailuresRemaining;
        final List<CommitCall> calls = new ArrayList<>();

        FakeCommitter(Long initial) {
            this.dbOffset = initial;
        }

        @Override
        public Long readNextOffset(String taskCode, String topic, int partition) {
            if (readFailuresRemaining > 0) {
                readFailuresRemaining--;
                throw new RuntimeException("simulated read failure");
            }
            return dbOffset;
        }

        @Override
        public long initializeOffset(String taskCode, String topic, int partition,
                                     long beginningOffset) {
            if (dbOffset == null) {
                dbOffset = beginningOffset;
            }
            return dbOffset;
        }

        @Override
        public void commitBatch(String taskCode, String topic, int partition,
                                long expectedOldOffset, long newOffset,
                                KafkaBatchAggregationResult result) {
            if (nextFailure != null) {
                RuntimeException failure = nextFailure;
                nextFailure = null;
                throw failure;
            }
            if (raceAdvanceTo != null) {
                dbOffset = raceAdvanceTo;
                raceAdvanceTo = null;
                throw new KafkaOffsetConflictException("simulated race");
            }
            if (dbOffset == null || dbOffset != expectedOldOffset) {
                throw new KafkaOffsetConflictException(
                        "expected " + expectedOldOffset + " but was " + dbOffset);
            }
            commits++;
            lastOld = expectedOldOffset;
            lastNew = newOffset;
            lastResult = result;
            dbOffset = newOffset;
            calls.add(new CommitCall(expectedOldOffset, newOffset,
                    result.hasIncrements(), result.getTotalSuccessIncrement()));
            if (failAfterApply) {
                throw new RuntimeException("commit result unknown");
            }
        }
    }
}
