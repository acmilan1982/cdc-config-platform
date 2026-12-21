package com.bsoft.cdcconfig.largescreen.stats.kafka.consumer;

import com.bsoft.cdcconfig.common.kafka.KafkaClientPropertiesBuilder;
import com.bsoft.cdcconfig.common.kafka.KafkaConnectionProperties;
import com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm.KafkaBatchAggregationResult;
import com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm.KafkaBatchAggregator;
import com.bsoft.cdcconfig.largescreen.stats.kafka.config.KafkaStatsProperties;
import com.bsoft.cdcconfig.largescreen.stats.kafka.message.BadKafkaMessageException;
import com.bsoft.cdcconfig.largescreen.stats.kafka.message.KafkaLogMessageParser;
import com.bsoft.cdcconfig.largescreen.stats.kafka.message.ParsedKafkaLog;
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
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    private String logValue(int code, String targetTime, String insertTime,
                            String src, String tgt) {
        StringBuilder sb = new StringBuilder("{\"resultCode\":").append(code);
        if (targetTime != null) {
            sb.append(",\"targetTime\":\"").append(targetTime).append('"');
        }
        if (insertTime != null) {
            sb.append(",\"insertTime\":\"").append(insertTime).append('"');
        }
        sb.append(",\"sourceDataSourceId\":\"").append(src)
                .append("\",\"targetDataSourceId\":\"").append(tgt).append("\"}");
        return sb.toString();
    }

    private String success(String id) {
        return logValue(0, "2026-01-02 03:04:05", null, "DS" + id, "TD" + id);
    }

    private String failure(String id) {
        return logValue(1, "2026-01-02 03:04:05", null, "DS" + id, "TD" + id);
    }

    private String successSameKey() {
        return logValue(0, "2026-01-02 03:04:05", null, "DS1", "TD1");
    }

    private String failureSameKey() {
        return logValue(1, "2026-01-02 03:04:05", null, "DS1", "TD1");
    }

    private KafkaStatsConsumerEngine engine(RetainingMockConsumer c,
                                            FakeCommitter committer, int batchSize,
                                            FakeMonotonicClock clock) {
        return engine(c, committer, batchSize, clock, 60, 0L, millis -> { },
                new KafkaLogMessageParser(new ObjectMapper()));
    }

    private KafkaStatsConsumerEngine engine(RetainingMockConsumer c,
                                            FakeCommitter committer, int batchSize,
                                            FakeMonotonicClock clock, int flushIntervalSeconds) {
        return engine(c, committer, batchSize, clock, flushIntervalSeconds, 0L,
                millis -> { }, new KafkaLogMessageParser(new ObjectMapper()));
    }

    private KafkaStatsConsumerEngine engine(RetainingMockConsumer c,
                                            FakeCommitter committer, int batchSize,
                                            FakeMonotonicClock clock, int flushIntervalSeconds,
                                            long retryBackoffMs,
                                            KafkaStatsConsumerEngine.Sleeper sleeper) {
        return engine(c, committer, batchSize, clock, flushIntervalSeconds, retryBackoffMs,
                sleeper, new KafkaLogMessageParser(new ObjectMapper()));
    }

    private KafkaStatsConsumerEngine engine(RetainingMockConsumer c,
                                            FakeCommitter committer, int batchSize,
                                            FakeMonotonicClock clock, int flushIntervalSeconds,
                                            long retryBackoffMs,
                                            KafkaStatsConsumerEngine.Sleeper sleeper,
                                            KafkaLogMessageParser parser) {
        KafkaStatsProperties props = new KafkaStatsProperties();
        props.setPollTimeoutMs(10L);
        props.setAlarmIntervalSeconds(0L);
        props.setRetryBackoffMs(retryBackoffMs);
        KafkaConnectionProperties connectionProperties = KafkaConnectionProperties.of(
                "mock:9092", "SASL_PLAINTEXT", "PLAIN", "test-user", "test-pass");
        Map<String, Object> clientProperties =
                new KafkaClientPropertiesBuilder().build(connectionProperties);
        return new KafkaStatsConsumerEngine(TASK, TOPIC, batchSize, flushIntervalSeconds,
                clientProperties, props, configs -> c, committer, parser,
                new KafkaBatchAggregator(), Clock.systemDefaultZone(), clock, sleeper);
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
    void doesNotCommitAtFiftyNineSecondsAndCommitsOnceAtSixtyOrSixtyThree() {
        for (long dueSeconds : new long[]{60L, 63L}) {
            RetainingMockConsumer c = consumer(100, 115);
            for (long offset = 100; offset < 115; offset++) {
                addRecord(c, offset, successSameKey());
            }
            FakeCommitter committer = new FakeCommitter(100L);
            FakeMonotonicClock clock = new FakeMonotonicClock();
            KafkaStatsConsumerEngine engine = engine(c, committer, 10, clock);

            engine.open();
            assertEquals(100L, engine.getCommittedOffset());
            assertEquals(100L, engine.getCurrentOffset());

            clock.advanceSeconds(10);
            engine.processOnce();
            assertEquals(110L, engine.getCurrentOffset());
            assertEquals(100L, engine.getCommittedOffset());
            assertEquals(0, committer.commits);

            clock.advanceSeconds(49);
            engine.processOnce();
            assertEquals(115L, engine.getCurrentOffset());
            assertEquals(100L, engine.getCommittedOffset());
            assertEquals(0, committer.commits);
            assertEquals(100L, committer.dbOffset.longValue());
            assertTrue(committer.calls.isEmpty());

            for (long offset = 115; offset < 120; offset++) {
                addRecord(c, offset, successSameKey());
            }
            c.setEnd(TP, 120);
            clock.advanceSeconds(dueSeconds - 59);
            engine.processOnce();

            assertEquals(120L, engine.getCurrentOffset());
            assertEquals(120L, engine.getCommittedOffset());
            assertEquals(1, committer.commits);
            assertEquals(100L, committer.lastOld);
            assertEquals(120L, committer.lastNew);
            assertEquals(20L, committer.lastResult.getTotalSuccessIncrement());
            assertEquals(0L, committer.lastResult.getTotalErrorIncrement());
            assertEquals(20L, committer.lastResult
                    .getCumulativeIncrements().get(TASK).getSuccess());

            engine.processOnce();
            assertEquals(1, committer.commits);
        }
    }

    @Test
    void timerResetsAfterSuccessfulCommitCompletion() {
        RetainingMockConsumer c = consumer(0, 3);
        addRecord(c, 0, success("1"));
        addRecord(c, 1, success("1"));
        addRecord(c, 2, success("1"));
        FakeCommitter committer = new FakeCommitter(0L);
        FakeMonotonicClock clock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine = engine(c, committer, 2, clock);

        engine.open();
        clock.advanceSeconds(60);
        engine.processOnce();
        assertEquals(2L, engine.getCurrentOffset());
        assertEquals(1, committer.commits);
        assertEquals(2L, committer.lastNew);

        clock.advanceSeconds(59);
        engine.processOnce();
        assertEquals(3L, engine.getCurrentOffset());
        assertEquals(2L, engine.getCommittedOffset());
        assertEquals(1, committer.commits);

        clock.advanceSeconds(1);
        engine.processOnce();
        assertEquals(3L, engine.getCommittedOffset());
        assertEquals(2, committer.commits);
        assertEquals(2L, committer.lastOld);
        assertEquals(3L, committer.lastNew);
        assertEquals(1L, committer.lastResult.getTotalSuccessIncrement());
    }

    @Test
    void tailBatchAtEndDoesNotCommitEarlyAndIdleDoesNotRewrite() {
        RetainingMockConsumer c = consumer(0, 3);
        addRecord(c, 0, success("1"));
        addRecord(c, 1, failure("2"));
        addRecord(c, 2, success("3"));
        FakeCommitter committer = new FakeCommitter(0L);
        FakeMonotonicClock clock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine = engine(c, committer, 100, clock);

        engine.open();
        clock.advanceSeconds(20);
        engine.processOnce();
        assertEquals(3L, engine.getCurrentOffset());
        assertEquals(0L, engine.getCommittedOffset());
        assertEquals(0, committer.commits);

        engine.processOnce();
        assertEquals(KafkaStatsConsumerEngine.State.WAITING_END, engine.getState());
        assertEquals(0, committer.commits);

        clock.advanceSeconds(39);
        engine.processOnce();
        assertEquals(0, committer.commits);

        clock.advanceSeconds(1);
        engine.processOnce();
        assertEquals(1, committer.commits);
        assertEquals(0L, committer.lastOld);
        assertEquals(3L, committer.lastNew);
        assertEquals(2L, committer.lastResult.getTotalSuccessIncrement());
        assertEquals(1L, committer.lastResult.getTotalErrorIncrement());
        assertEquals(3L, engine.getCommittedOffset());
        assertEquals(KafkaStatsConsumerEngine.State.WAITING_END, engine.getState());

        clock.advanceSeconds(60);
        engine.processOnce();
        clock.advanceSeconds(60);
        engine.processOnce();
        assertEquals(1, committer.commits);
        assertEquals(3L, engine.getCurrentOffset());
    }

    @Test
    void threadStartTimingAllowsFirstBatchImmediatelyAfterLongIdle() {
        RetainingMockConsumer c = consumer(0, 1);
        addRecord(c, 0, success("1"));
        FakeCommitter committer = new FakeCommitter(0L);
        FakeMonotonicClock clock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine = engine(c, committer, 100, clock);

        engine.startTiming();
        clock.advanceSeconds(120);
        engine.open();
        assertEquals(0L, engine.getCurrentOffset());
        assertEquals(0, committer.commits);

        engine.processOnce();
        assertEquals(1, committer.commits);
        assertEquals(0L, committer.lastOld);
        assertEquals(1L, committer.lastNew);
    }

    @Test
    void emptyIdleDoesNotWriteOrResetTimerAndFirstBatchCommitsAfterIdle() {
        RetainingMockConsumer c = consumer(0, 5);
        FakeCommitter committer = new FakeCommitter(0L);
        FakeMonotonicClock clock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine = engine(c, committer, 100, clock);

        engine.open();
        for (int i = 0; i < 3; i++) {
            clock.advanceSeconds(30);
            engine.processOnce();
        }
        assertEquals(3, c.getPollCount());
        assertEquals(0, committer.commits);
        assertTrue(committer.calls.isEmpty());
        assertEquals(0L, committer.dbOffset.longValue());

        addRecord(c, 0, success("1"));
        clock.advanceSeconds(29);
        engine.processOnce();
        assertEquals(1, committer.commits);
        assertEquals(0L, committer.lastOld);
        assertEquals(1L, committer.lastNew);
        assertEquals(1L, committer.lastResult.getTotalSuccessIncrement());
    }

    @Test
    void allBadBatchOnlyAdvancesOffsetAtExpiry() {
        RetainingMockConsumer c = consumer(0, 3);
        addRecord(c, 0, "bad-1");
        addRecord(c, 1, "{\"resultCode\":9}");
        addRecord(c, 2, "not-json");
        FakeCommitter committer = new FakeCommitter(0L);
        FakeMonotonicClock clock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine = engine(c, committer, 100, clock);

        engine.open();
        clock.advanceSeconds(60);
        engine.processOnce();

        assertEquals(3L, engine.getCurrentOffset());
        assertEquals(3L, engine.getCommittedOffset());
        assertEquals(1, committer.commits);
        assertEquals(0L, committer.lastOld);
        assertEquals(3L, committer.lastNew);
        assertFalse(committer.lastResult.hasIncrements());
    }

    @Test
    void mixedValidAndBadBatchCoversAllOffsets() {
        RetainingMockConsumer c = consumer(0, 4);
        addRecord(c, 0, "bad-1");
        addRecord(c, 1, success("1"));
        addRecord(c, 2, "{\"resultCode\":4294967296,\"targetTime\":\"2026-01-02 03:04:05\"}");
        addRecord(c, 3, failure("1"));
        FakeCommitter committer = new FakeCommitter(0L);
        FakeMonotonicClock clock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine = engine(c, committer, 100, clock);

        engine.open();
        clock.advanceSeconds(60);
        engine.processOnce();

        assertEquals(4L, engine.getCurrentOffset());
        assertEquals(1, committer.commits);
        assertEquals(0L, committer.lastOld);
        assertEquals(4L, committer.lastNew);
        assertEquals(1L, committer.lastResult.getTotalSuccessIncrement());
        assertEquals(1L, committer.lastResult.getTotalErrorIncrement());
    }

    @Test
    void crossDayOutOfOrderInsertTimeAndDualNullAggregateInOneCommit() {
        RetainingMockConsumer c = consumer(0, 5);
        addRecord(c, 0, logValue(0, "2026-01-02 23:59:59", null, "DS1", "TD1"));
        addRecord(c, 1, logValue(1, "2026-01-03 00:00:01", null, "DS1", "TD1"));
        addRecord(c, 2, logValue(0, null, "2026-01-02 23:30:00", "DS1", "TD1"));
        addRecord(c, 3, logValue(0, "2026-01-02 23:10:00", null, "DS1", "TD1"));
        addRecord(c, 4, logValue(0, null, null, "DS1", "TD1"));
        FakeCommitter committer = new FakeCommitter(0L);
        FakeMonotonicClock clock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine = engine(c, committer, 2, clock);

        engine.open();
        clock.advanceSeconds(10);
        engine.processOnce();
        assertEquals(2L, engine.getCurrentOffset());
        assertEquals(0, committer.commits);

        clock.advanceSeconds(10);
        engine.processOnce();
        assertEquals(4L, engine.getCurrentOffset());
        assertEquals(0, committer.commits);

        clock.advanceSeconds(40);
        engine.processOnce();
        assertEquals(5L, engine.getCurrentOffset());
        assertEquals(1, committer.commits);
        assertEquals(0L, committer.lastOld);
        assertEquals(5L, committer.lastNew);
        KafkaBatchAggregationResult r = committer.lastResult;
        assertEquals(5L, r.getTotalRecords());
        assertEquals(1L, r.getDualNullTimeRecords());
        assertEquals(4L, r.getTotalSuccessIncrement());
        assertEquals(1L, r.getTotalErrorIncrement());
        assertIncrement(r.getCumulativeIncrements(), TASK, 4, 1);
        assertIncrement(r.getDailyIncrements(), TASK + "|2026-01-02", 3, 0);
        assertIncrement(r.getDailyIncrements(), TASK + "|2026-01-03", 0, 1);
        assertIncrement(r.getHourlyIncrements(), TASK + "|2026-01-02 23", 3, 0);
        assertIncrement(r.getHourlyIncrements(), TASK + "|2026-01-03 00", 0, 1);
        assertIncrement(r.getDimCumulativeIncrements(),
                TASK + "|SOURCE_DATA_SOURCE|DS1", 4, 1);
        assertIncrement(r.getDimCumulativeIncrements(),
                TASK + "|TARGET_DB|TD1", 4, 1);
        assertIncrement(r.getDimDailyIncrements(),
                TASK + "|SOURCE_DATA_SOURCE|DS1|2026-01-02", 3, 0);
        assertIncrement(r.getDimDailyIncrements(),
                TASK + "|TARGET_DB|TD1|2026-01-03", 0, 1);

        engine.processOnce();
        assertEquals(1, committer.commits);
    }

    @Test
    void overHalfMillionMessagesDoNotCommitEarlyThenCommitOnce() {
        int batchSize = 10000;
        long total = 500_050L;
        RetainingMockConsumer c = new RetainingMockConsumer();
        c.assign(Collections.singletonList(TP));
        c.setBeginning(TP, 0L);
        c.enableSyntheticRange(TP, total, batchSize, "synthetic");
        FakeCommitter committer = new FakeCommitter(0L);
        FakeMonotonicClock clock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine = engine(c, committer, batchSize, clock, 60, 0L,
                millis -> { }, new FastParser());

        engine.open();
        clock.advanceSeconds(10);
        while (engine.getCurrentOffset() < total) {
            engine.processOnce();
            assertEquals(0, committer.commits);
            assertEquals(0L, engine.getCommittedOffset());
        }
        assertEquals(total, engine.getCurrentOffset());
        assertEquals(51, c.getPollCount());
        assertEquals(0, committer.commits);

        clock.advanceSeconds(50);
        engine.processOnce();
        assertEquals(1, committer.commits);
        assertEquals(0L, committer.lastOld);
        assertEquals(total, committer.lastNew);
        assertEquals(total, committer.lastResult.getTotalRecords());
        assertEquals(total, committer.lastResult.getTotalSuccessIncrement());
        assertEquals(total, committer.lastResult
                .getCumulativeIncrements().get(TASK).getSuccess());
        assertEquals(total, committer.lastResult
                .getDimCumulativeIncrements().get(TASK + "|SOURCE_DATA_SOURCE|DS1").getSuccess());
        assertEquals(total, engine.getCommittedOffset());
        assertEquals(51, c.getPollCount());
    }

    @Test
    void commitFailureDiscardsCacheBacksOffOnReadFailuresAndReplaysOnce() {
        RetainingMockConsumer c = consumer(0, 2);
        addRecord(c, 0, success("1"));
        addRecord(c, 1, success("1"));
        FakeCommitter committer = new FakeCommitter(0L);
        FakeMonotonicClock clock = new FakeMonotonicClock();
        RecordingSleeper sleeper = new RecordingSleeper();
        KafkaStatsConsumerEngine engine = engine(c, committer, 100, clock, 60, 7L, sleeper);

        engine.open();
        clock.advanceSeconds(60);
        committer.nextFailure = new RuntimeException("db down");
        committer.readFailuresRemaining = 2;

        engine.processOnce();
        assertEquals(KafkaStatsConsumerEngine.State.RECOVERING, engine.getState());
        assertEquals(0L, engine.getCurrentOffset());
        assertEquals(0, committer.commits);
        assertEquals(1, committer.commitAttempts);
        assertEquals(1, c.getPollCount());
        assertEquals(Collections.singletonList(7L), sleeper.durations);

        engine.processOnce();
        assertEquals(KafkaStatsConsumerEngine.State.RECOVERING, engine.getState());
        assertEquals(1, c.getPollCount());
        assertEquals(1, committer.commitAttempts);
        assertEquals(2, sleeper.durations.size());
        assertEquals(7L, sleeper.durations.get(1));

        engine.processOnce();
        assertEquals(KafkaStatsConsumerEngine.State.READY, engine.getState());
        assertEquals(1, c.getPollCount());
        assertEquals(0, committer.commits);
        assertEquals(2, sleeper.durations.size());

        engine.processOnce();
        assertEquals(2L, engine.getCurrentOffset());
        assertEquals(2L, engine.getCommittedOffset());
        assertEquals(1, committer.commits);
        assertEquals(2, committer.commitAttempts);
        assertEquals(2, c.getPollCount());
        assertEquals(0L, committer.lastOld);
        assertEquals(2L, committer.lastNew);
        assertEquals(2L, committer.lastResult.getTotalSuccessIncrement());
    }

    @Test
    void unknownCommitResultConfirmsQResetsTimerAndDoesNotDoubleCount() {
        RetainingMockConsumer c = consumer(0, 2);
        addRecord(c, 0, successSameKey());
        addRecord(c, 1, successSameKey());
        FakeCommitter committer = new FakeCommitter(0L);
        FakeMonotonicClock clock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine = engine(c, committer, 100, clock);

        engine.open();
        clock.advanceSeconds(60);
        committer.failAfterApply = true;
        engine.processOnce();

        assertEquals(KafkaStatsConsumerEngine.State.WAITING_END, engine.getState());
        assertEquals(2L, engine.getCurrentOffset());
        assertEquals(2L, engine.getCommittedOffset());
        assertEquals(1, committer.commits);
        assertEquals(1, committer.commitAttempts);

        addRecord(c, 2, successSameKey());
        c.setEnd(TP, 3);
        clock.advanceSeconds(59);
        engine.processOnce();
        assertEquals(3L, engine.getCurrentOffset());
        assertEquals(2L, engine.getCommittedOffset());
        assertEquals(1, committer.commits);

        clock.advanceSeconds(1);
        engine.processOnce();
        assertEquals(2, committer.commits);
        assertEquals(2L, committer.lastOld);
        assertEquals(3L, committer.lastNew);
        assertEquals(1L, committer.lastResult.getTotalSuccessIncrement());
        assertEquals(1L, committer.lastResult
                .getCumulativeIncrements().get(TASK).getSuccess());
        assertEquals(3L, committer.committedTotal.getTotalSuccessIncrement());
        assertEquals(3L, committer.committedTotal
                .getCumulativeIncrements().get(TASK).getSuccess());
    }

    @Test
    void casConflictOnSameTargetQAdoptsCommittedQWithoutDuplicateMerge() {
        RetainingMockConsumer c = consumer(0, 2);
        addRecord(c, 0, successSameKey());
        addRecord(c, 1, successSameKey());
        FakeCommitter committer = new FakeCommitter(0L);
        FakeMonotonicClock clock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine = engine(c, committer, 100, clock);

        engine.open();
        clock.advanceSeconds(60);
        committer.raceAdvanceTo = 2L;
        engine.processOnce();

        assertEquals(KafkaStatsConsumerEngine.State.WAITING_END, engine.getState());
        assertEquals(2L, engine.getCurrentOffset());
        assertEquals(2L, engine.getCommittedOffset());
        assertEquals(0, committer.commits);
        assertEquals(1, committer.commitAttempts);

        addRecord(c, 2, successSameKey());
        c.setEnd(TP, 3);
        clock.advanceSeconds(59);
        engine.processOnce();
        assertEquals(3L, engine.getCurrentOffset());
        assertEquals(0, committer.commits);

        clock.advanceSeconds(1);
        engine.processOnce();
        assertEquals(1, committer.commits);
        assertEquals(2L, committer.lastOld);
        assertEquals(3L, committer.lastNew);
        assertEquals(1L, committer.lastResult.getTotalSuccessIncrement());
        assertEquals(1L, committer.lastResult
                .getCumulativeIncrements().get(TASK).getSuccess());
        assertEquals(1L, committer.lastResult
                .getDimCumulativeIncrements().get(TASK + "|SOURCE_DATA_SOURCE|DS1").getSuccess());
        assertEquals(1, committer.lastResult.getHourlyIncrements().size());
    }

    @Test
    void samePositionRaceRepositionsToCommittedValueAndContinues() {
        RetainingMockConsumer c = consumer(0, 4);
        addRecord(c, 0, success("1"));
        addRecord(c, 1, success("2"));
        FakeCommitter committer = new FakeCommitter(0L);
        FakeMonotonicClock clock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine = engine(c, committer, 100, clock);

        engine.open();
        clock.advanceSeconds(60);
        committer.raceAdvanceTo = 3L;
        engine.processOnce();

        assertEquals(3L, engine.getCurrentOffset());
        assertEquals(3L, engine.getCommittedOffset());
        assertEquals(KafkaStatsConsumerEngine.State.READY, engine.getState());
        assertEquals(0, committer.commits);

        addRecord(c, 3, success("3"));
        engine.processOnce();
        assertEquals(1, committer.commits);
        assertEquals(3L, committer.lastOld);
        assertEquals(4L, committer.lastNew);
        assertEquals(1L, committer.lastResult.getTotalSuccessIncrement());
    }

    @Test
    void aggregateFailureDiscardsPartialPendingAndReplaysWithoutDoubleCount() {
        RetainingMockConsumer c = consumer(0, 2);
        addRecord(c, 0, success("1"));
        addRecord(c, 1, "EXPLODE");
        FakeCommitter committer = new FakeCommitter(0L);
        FakeMonotonicClock clock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine = engine(c, committer, 100, clock, 60, 0L,
                millis -> { }, new FailOnceParser());

        engine.open();
        clock.advanceSeconds(60);
        engine.processOnce();

        assertEquals(KafkaStatsConsumerEngine.State.READY, engine.getState());
        assertEquals(0L, engine.getCurrentOffset());
        assertEquals(0L, engine.getCommittedOffset());
        assertEquals(0, committer.commits);
        assertEquals(0, committer.commitAttempts);
        assertEquals(1, c.getPollCount());

        engine.processOnce();
        assertEquals(2L, engine.getCurrentOffset());
        assertEquals(1, committer.commits);
        assertEquals(0L, committer.lastOld);
        assertEquals(2L, committer.lastNew);
        assertEquals(1L, committer.lastResult.getTotalSuccessIncrement());
        assertEquals(2, c.getPollCount());
    }

    @Test
    void initializationResumesRetentionGapEndAndAboveEndBoundaries() {
        RetainingMockConsumer gap = consumer(100, 200);
        addRecord(gap, 100, success("1"));
        FakeCommitter gapCommitter = new FakeCommitter(80L);
        FakeMonotonicClock gapClock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine gapEngine =
                engine(gap, gapCommitter, 100, gapClock);
        gapEngine.open();
        assertEquals(100L, gapEngine.getCurrentOffset());
        assertEquals(100L, gapEngine.getCommittedOffset());
        assertEquals(1, gapCommitter.calls.size());
        assertCommit(gapCommitter.calls.get(0), 80L, 100L, false);
        gapClock.advanceSeconds(60);
        gapEngine.processOnce();
        assertEquals(101L, gapEngine.getCurrentOffset());
        assertEquals(2, gapCommitter.calls.size());
        assertCommit(gapCommitter.calls.get(1), 100L, 101L, true);
        assertEquals(1L, gapCommitter.calls.get(1).successIncrement);

        RetainingMockConsumer equal = consumer(200, 200);
        FakeCommitter equalCommitter = new FakeCommitter(200L);
        FakeMonotonicClock equalClock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine equalEngine =
                engine(equal, equalCommitter, 100, equalClock);
        equalEngine.open();
        assertEquals(KafkaStatsConsumerEngine.State.WAITING_END, equalEngine.getState());
        assertEquals(200L, equalEngine.getCurrentOffset());
        equalEngine.processOnce();
        assertTrue(equalCommitter.calls.isEmpty());
        assertEquals(0, equalCommitter.commits);

        RetainingMockConsumer above = consumer(100, 200);
        FakeCommitter aboveCommitter = new FakeCommitter(205L);
        FakeMonotonicClock aboveClock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine aboveEngine =
                engine(above, aboveCommitter, 100, aboveClock);
        aboveEngine.open();
        assertEquals(KafkaStatsConsumerEngine.State.OUT_OF_RANGE, aboveEngine.getState());
        aboveEngine.processOnce();
        assertEquals(205L, aboveEngine.getCurrentOffset());
        assertEquals(KafkaStatsConsumerEngine.State.OUT_OF_RANGE, aboveEngine.getState());
        assertTrue(aboveCommitter.calls.isEmpty());
        assertEquals(0, aboveCommitter.commits);
    }

    @Test
    void retentionAdvanceAcrossRoundsAdvancesGapThenConsumesOnce() {
        RetainingMockConsumer c = consumer(0, 10);
        FakeCommitter committer = new FakeCommitter(0L);
        FakeMonotonicClock clock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine = engine(c, committer, 100, clock);
        engine.open();

        c.setBeginning(TP, 5L);
        engine.processOnce();
        assertEquals(0, c.getPollCount());
        assertEquals(1, committer.calls.size());
        assertCommit(committer.calls.get(0), 0L, 5L, false);
        assertEquals(5L, engine.getCurrentOffset());
        assertEquals(KafkaStatsConsumerEngine.State.READY, engine.getState());

        clock.advanceSeconds(60);
        addRecord(c, 5, success("5"));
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
        FakeMonotonicClock clock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine = engine(c, committer, 100, clock);
        engine.open();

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

        addRecord(c, 5, success("5"));
        clock.advanceSeconds(60);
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
        FakeMonotonicClock clock = new FakeMonotonicClock();
        RecordingSleeper sleeper = new RecordingSleeper();
        KafkaStatsConsumerEngine engine = engine(c, committer, 100, clock, 60, 7L, sleeper);
        engine.open();

        c.failNextPollsWithOutOfRange(2);
        engine.processOnce();
        assertEquals(1, c.getPollCount());
        assertEquals(0, committer.commits);
        assertTrue(committer.calls.isEmpty());
        assertEquals(KafkaStatsConsumerEngine.State.READY, engine.getState());
        assertEquals(Collections.singletonList(7L), sleeper.durations);

        engine.processOnce();
        assertEquals(2, c.getPollCount());
        assertEquals(0, committer.commits);
        assertEquals(2, sleeper.durations.size());
        assertEquals(7L, sleeper.durations.get(1));

        clock.advanceSeconds(60);
        engine.processOnce();
        assertEquals(3, c.getPollCount());
        assertEquals(1, committer.commits);
        assertEquals(0L, committer.lastOld);
        assertEquals(3L, committer.lastNew);
        assertEquals(3L, committer.lastResult.getTotalSuccessIncrement());
        assertEquals(3L, engine.getCurrentOffset());

        engine.processOnce();
        assertEquals(1, committer.commits);
    }

    @Test
    void outOfRangeRecoveryReadFailuresBackOffWithoutPollOrWrite() {
        RetainingMockConsumer c = consumer(0, 10);
        FakeCommitter committer = new FakeCommitter(0L);
        FakeMonotonicClock clock = new FakeMonotonicClock();
        RecordingSleeper sleeper = new RecordingSleeper();
        KafkaStatsConsumerEngine engine = engine(c, committer, 100, clock, 60, 7L, sleeper);
        engine.open();

        c.setBeginning(TP, 5L);
        committer.readFailuresRemaining = 2;
        engine.processOnce();

        assertEquals(KafkaStatsConsumerEngine.State.RECOVERING, engine.getState());
        assertEquals(0, c.getPollCount());
        assertTrue(committer.calls.isEmpty());
        assertEquals(Collections.singletonList(7L), sleeper.durations);

        engine.processOnce();
        assertEquals(KafkaStatsConsumerEngine.State.READY, engine.getState());
        assertEquals(0, c.getPollCount());
        assertEquals(1, committer.calls.size());
        assertCommit(committer.calls.get(0), 0L, 5L, false);
        assertEquals(5L, engine.getCurrentOffset());
        assertEquals(5L, engine.getCommittedOffset());
    }

    @Test
    void recoversFromDbPositionAfterAdvanceConflict() {
        RetainingMockConsumer c = consumer(0, 10);
        addRecord(c, 7, success("7"));
        FakeCommitter committer = new FakeCommitter(0L);
        FakeMonotonicClock clock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine = engine(c, committer, 100, clock);
        engine.open();

        c.setBeginning(TP, 5L);
        committer.raceAdvanceTo = 7L;
        engine.processOnce();

        assertEquals(7L, engine.getCurrentOffset());
        assertEquals(7L, engine.getCommittedOffset());
        assertEquals(0, committer.commits);
        assertEquals(KafkaStatsConsumerEngine.State.READY, engine.getState());

        clock.advanceSeconds(60);
        engine.processOnce();
        assertEquals(8L, engine.getCurrentOffset());
        assertEquals(1, committer.commits);
        assertEquals(7L, committer.lastOld);
        assertEquals(8L, committer.lastNew);
        assertEquals(1L, committer.lastResult.getTotalSuccessIncrement());
    }

    @Test
    void pendingCacheIsKeptWhenBeginningPassesPWhileQRemainsValid() {
        RetainingMockConsumer c = consumer(0, 3);
        addRecord(c, 0, successSameKey());
        addRecord(c, 1, successSameKey());
        addRecord(c, 2, successSameKey());
        FakeCommitter committer = new FakeCommitter(0L);
        FakeMonotonicClock clock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine = engine(c, committer, 1, clock);
        engine.open();

        clock.advanceSeconds(10);
        engine.processOnce();
        assertEquals(1L, engine.getCurrentOffset());
        assertEquals(0L, engine.getCommittedOffset());
        assertEquals(0, committer.commits);

        c.setBeginning(TP, 1L);
        clock.advanceSeconds(10);
        engine.processOnce();
        assertEquals(2L, engine.getCurrentOffset());
        assertEquals(0L, engine.getCommittedOffset());
        assertEquals(0, committer.commits);

        c.setBeginning(TP, 2L);
        clock.advanceSeconds(40);
        engine.processOnce();
        assertEquals(3L, engine.getCurrentOffset());
        assertEquals(1, committer.commits);
        assertEquals(0L, committer.lastOld);
        assertEquals(3L, committer.lastNew);
        assertEquals(3L, committer.lastResult.getTotalSuccessIncrement());
    }

    @Test
    void tailPendingIsKeptWhenBeginningPassesPAndQEqualsEnd() {
        RetainingMockConsumer c = consumer(0, 1);
        addRecord(c, 0, successSameKey());
        FakeCommitter committer = new FakeCommitter(0L);
        FakeMonotonicClock clock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine = engine(c, committer, 100, clock);
        engine.open();

        clock.advanceSeconds(10);
        engine.processOnce();
        assertEquals(1L, engine.getCurrentOffset());
        assertEquals(0, committer.commits);

        c.setBeginning(TP, 1L);
        clock.advanceSeconds(49);
        engine.processOnce();
        assertEquals(0, committer.commits);

        clock.advanceSeconds(1);
        engine.processOnce();
        assertEquals(1, committer.commits);
        assertEquals(0L, committer.lastOld);
        assertEquals(1L, committer.lastNew);
        assertEquals(1L, committer.lastResult.getTotalSuccessIncrement());
    }

    @Test
    void outOfRangeDiscardsPendingCacheSoReplayIsNotDoubled() {
        RetainingMockConsumer c = consumer(0, 10);
        addRecord(c, 0, successSameKey());
        addRecord(c, 5, successSameKey());
        FakeCommitter committer = new FakeCommitter(0L);
        FakeMonotonicClock clock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine = engine(c, committer, 1, clock);
        engine.open();

        clock.advanceSeconds(10);
        engine.processOnce();
        assertEquals(1L, engine.getCurrentOffset());
        assertEquals(0, committer.commits);

        c.setBeginning(TP, 5L);
        clock.advanceSeconds(50);
        engine.processOnce();
        assertEquals(5L, engine.getCurrentOffset());
        assertEquals(1, committer.calls.size());
        assertCommit(committer.calls.get(0), 0L, 5L, false);
        assertEquals(5L, engine.getCommittedOffset());

        engine.processOnce();
        assertEquals(6L, engine.getCurrentOffset());
        assertEquals(2, committer.calls.size());
        assertCommit(committer.calls.get(1), 5L, 6L, true);
        assertEquals(1L, committer.calls.get(1).successIncrement);
    }

    @Test
    void resumesFromNonZeroProgressAndRestartResumesCommittedProgress() {
        RetainingMockConsumer c = consumer(100, 200);
        addRecord(c, 150, success("1"));
        FakeCommitter committer = new FakeCommitter(150L);
        FakeMonotonicClock clock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine = engine(c, committer, 100, clock);

        engine.open();
        assertEquals(150L, engine.getCurrentOffset());
        assertEquals(150L, engine.getCommittedOffset());

        clock.advanceSeconds(60);
        engine.processOnce();
        assertEquals(151L, engine.getCurrentOffset());
        assertEquals(150L, committer.lastOld);
        assertEquals(151L, committer.lastNew);

        RetainingMockConsumer second = consumer(0, 2);
        addRecord(second, 0, success("1"));
        addRecord(second, 1, success("2"));
        FakeCommitter restartCommitter = new FakeCommitter(null);
        FakeMonotonicClock restartClock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine first = engine(second, restartCommitter, 100, restartClock);
        first.open();
        restartClock.advanceSeconds(60);
        first.processOnce();
        assertEquals(2L, restartCommitter.dbOffset.longValue());
        assertEquals(1, restartCommitter.commits);

        RetainingMockConsumer third = consumer(0, 2);
        addRecord(third, 0, success("1"));
        addRecord(third, 1, success("2"));
        KafkaStatsConsumerEngine restarted = engine(third, restartCommitter, 100, restartClock);
        restarted.open();
        assertEquals(2L, restarted.getCurrentOffset());
        assertEquals(2L, restarted.getCommittedOffset());
        restarted.processOnce();
        assertEquals(1, restartCommitter.commits);
        assertEquals(2L, restarted.getCurrentOffset());
    }

    @Test
    void restartReplaysUncommittedRangeFromCommittedP() {
        RetainingMockConsumer first = consumer(0, 2);
        addRecord(first, 0, successSameKey());
        addRecord(first, 1, successSameKey());
        FakeCommitter committer = new FakeCommitter(0L);
        FakeMonotonicClock firstClock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine1 = engine(first, committer, 100, firstClock);
        engine1.open();
        firstClock.advanceSeconds(10);
        engine1.processOnce();
        assertEquals(2L, engine1.getCurrentOffset());
        assertEquals(0L, engine1.getCommittedOffset());
        assertEquals(0, committer.commits);
        engine1.close();

        RetainingMockConsumer second = consumer(0, 2);
        addRecord(second, 0, successSameKey());
        addRecord(second, 1, successSameKey());
        FakeMonotonicClock secondClock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine2 = engine(second, committer, 100, secondClock);
        engine2.open();
        assertEquals(0L, engine2.getCurrentOffset());
        secondClock.advanceSeconds(60);
        engine2.processOnce();
        assertEquals(2L, engine2.getCurrentOffset());
        assertEquals(1, committer.commits);
        assertEquals(0L, committer.lastOld);
        assertEquals(2L, committer.lastNew);
        assertEquals(2L, committer.lastResult.getTotalSuccessIncrement());
    }

    @Test
    void closeNeverForceCommitsPendingRange() {
        RetainingMockConsumer c = consumer(0, 2);
        addRecord(c, 0, success("1"));
        addRecord(c, 1, success("2"));
        FakeCommitter committer = new FakeCommitter(0L);
        FakeMonotonicClock clock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine = engine(c, committer, 100, clock);
        engine.open();
        clock.advanceSeconds(10);
        engine.processOnce();
        assertEquals(2L, engine.getCurrentOffset());
        assertEquals(0, committer.commits);

        engine.close();
        assertEquals(KafkaStatsConsumerEngine.State.CLOSED, engine.getState());
        assertTrue(committer.calls.isEmpty());
        assertEquals(0, committer.commits);
        assertEquals(0L, committer.dbOffset.longValue());
    }

    @Test
    void boundedWaitAtEndUsesConfiguredInterval() {
        RetainingMockConsumer c = consumer(200, 200);
        FakeCommitter committer = new FakeCommitter(200L);
        FakeMonotonicClock clock = new FakeMonotonicClock();
        RecordingSleeper sleeper = new RecordingSleeper();
        KafkaStatsConsumerEngine engine = engine(c, committer, 100, clock, 60, 0L, sleeper);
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
        FakeMonotonicClock clock = new FakeMonotonicClock();
        RecordingSleeper sleeper = new RecordingSleeper();
        KafkaStatsConsumerEngine engine = engine(c, committer, 100, clock, 60, 25L, sleeper);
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
        FakeMonotonicClock clock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine = engine(c, committer, 100, clock, 60, 0L,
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
    void truncatesOversizedPollAndSavedOffsetFollowsKafkaOffset() {
        RetainingMockConsumer c = consumer(0, 3);
        addRecord(c, 0, success("1"));
        addRecord(c, 1, success("2"));
        addRecord(c, 2, success("3"));
        FakeCommitter committer = new FakeCommitter(0L);
        FakeMonotonicClock clock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine = engine(c, committer, 2, clock);

        engine.open();
        engine.processOnce();
        assertEquals(2L, engine.getCurrentOffset());
        assertEquals(0, committer.commits);

        engine.processOnce();
        assertEquals(3L, engine.getCurrentOffset());
        assertEquals(0, committer.commits);
        assertEquals(2, c.getPollCount());

        clock.advanceSeconds(60);
        engine.processOnce();
        assertEquals(1, committer.commits);
        assertEquals(0L, committer.lastOld);
        assertEquals(3L, committer.lastNew);
        assertEquals(3L, committer.lastResult.getTotalSuccessIncrement());
        assertEquals(2, c.getPollCount());

        RetainingMockConsumer sparse = consumer(100, 106);
        addRecord(sparse, 100, success("1"));
        addRecord(sparse, 105, success("2"));
        FakeCommitter sparseCommitter = new FakeCommitter(null);
        KafkaStatsConsumerEngine sparseEngine =
                engine(sparse, sparseCommitter, 100, new FakeMonotonicClock());
        sparseEngine.open();
        sparseEngine.processOnce();
        // timer 0 means not due; advance for the commit
        assertEquals(106L, sparseEngine.getCurrentOffset());
        sparseEngine.close();
    }

    @Test
    void savedOffsetFollowsKafkaOffsetNotRecordCount() {
        RetainingMockConsumer c = consumer(100, 106);
        addRecord(c, 100, success("1"));
        addRecord(c, 105, success("2"));
        FakeCommitter committer = new FakeCommitter(null);
        FakeMonotonicClock clock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine = engine(c, committer, 100, clock);

        engine.open();
        clock.advanceSeconds(60);
        engine.processOnce();

        assertEquals(106L, engine.getCurrentOffset());
        assertEquals(106L, committer.lastNew);
        assertEquals(2L, committer.lastResult.getTotalSuccessIncrement());
    }

    @Test
    void singlePollPerRoundRegression() {
        RetainingMockConsumer c = consumer(0, 2);
        addRecord(c, 0, success("1"));
        addRecord(c, 1, success("2"));
        FakeCommitter committer = new FakeCommitter(0L);
        FakeMonotonicClock clock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine = engine(c, committer, 100, clock);
        engine.open();
        clock.advanceSeconds(60);

        engine.processOnce();
        assertEquals(1, c.getPollCount());
        assertEquals(1, committer.commits);

        engine.processOnce();
        assertEquals(1, c.getPollCount());
        assertEquals(1, committer.commits);
    }

    @Test
    void equivalentInputsProduceSameStatsAndOffsetWithFewerCommits() {
        int[][] results = {{0, 1, 2}, {0, 1, 2}};
        RetainingMockConsumer oldConsumer = consumer(0, 5);
        RetainingMockConsumer newConsumer = consumer(0, 5);
        String[] values = {
                logValue(0, "2026-01-02 03:04:05", null, "DS1", "TD1"),
                logValue(1, "2026-01-02 03:04:05", null, "DS1", "TD1"),
                logValue(0, "2026-01-02 04:10:00", null, "DS1", "TD1"),
                logValue(0, "2026-01-03 00:00:01", null, "DS1", "TD1"),
                logValue(1, "2026-01-03 00:10:00", null, "DS1", "TD1")
        };
        for (int i = 0; i < values.length; i++) {
            addRecord(oldConsumer, i, values[i]);
            addRecord(newConsumer, i, values[i]);
        }
        FakeCommitter oldCommitter = new FakeCommitter(0L);
        FakeCommitter newCommitter = new FakeCommitter(0L);
        FakeMonotonicClock oldClock = new FakeMonotonicClock();
        FakeMonotonicClock newClock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine oldEngine =
                engine(oldConsumer, oldCommitter, 2, oldClock, 1);
        KafkaStatsConsumerEngine newEngine =
                engine(newConsumer, newCommitter, 2, newClock, 60);

        oldEngine.open();
        while (oldEngine.getCurrentOffset() < 5L) {
            oldClock.advanceSeconds(1);
            oldEngine.processOnce();
        }
        assertEquals(3, oldCommitter.commits);
        assertEquals(5L, oldEngine.getCommittedOffset());

        newEngine.open();
        newClock.advanceSeconds(10);
        newEngine.processOnce();
        newClock.advanceSeconds(10);
        newEngine.processOnce();
        newClock.advanceSeconds(39);
        newEngine.processOnce();
        assertEquals(5L, newEngine.getCurrentOffset());
        assertEquals(0, newCommitter.commits);
        newClock.advanceSeconds(1);
        newEngine.processOnce();
        assertEquals(1, newCommitter.commits);
        assertEquals(5L, newEngine.getCommittedOffset());

        assertEquals(oldCommitter.dbOffset, newCommitter.dbOffset);
        assertEquals(oldCommitter.committedTotal.getTotalSuccessIncrement(),
                newCommitter.committedTotal.getTotalSuccessIncrement());
        assertEquals(oldCommitter.committedTotal.getTotalErrorIncrement(),
                newCommitter.committedTotal.getTotalErrorIncrement());
        assertEquals(oldCommitter.committedTotal.getTotalRecords(),
                newCommitter.committedTotal.getTotalRecords());
        assertSameMaps(oldCommitter.committedTotal.getCumulativeIncrements(),
                newCommitter.committedTotal.getCumulativeIncrements());
        assertSameMaps(oldCommitter.committedTotal.getDailyIncrements(),
                newCommitter.committedTotal.getDailyIncrements());
        assertSameMaps(oldCommitter.committedTotal.getHourlyIncrements(),
                newCommitter.committedTotal.getHourlyIncrements());
        assertSameMaps(oldCommitter.committedTotal.getDimCumulativeIncrements(),
                newCommitter.committedTotal.getDimCumulativeIncrements());
        assertSameMaps(oldCommitter.committedTotal.getDimDailyIncrements(),
                newCommitter.committedTotal.getDimDailyIncrements());
        assertTrue(oldCommitter.commits > newCommitter.commits);
    }

    private static void assertIncrement(Map<String, KafkaBatchAggregationResult.Increment> map,
                                        String key, long success, long error) {
        KafkaBatchAggregationResult.Increment inc = map.get(key);
        assertNotNull(inc, "missing key " + key);
        assertEquals(success, inc.getSuccess(), "success for " + key);
        assertEquals(error, inc.getError(), "error for " + key);
    }

    private static void assertSameMaps(Map<String, KafkaBatchAggregationResult.Increment> expected,
                                       Map<String, KafkaBatchAggregationResult.Increment> actual) {
        assertEquals(expected.keySet(), actual.keySet());
        for (Map.Entry<String, KafkaBatchAggregationResult.Increment> entry
                : expected.entrySet()) {
            KafkaBatchAggregationResult.Increment right = actual.get(entry.getKey());
            assertNotNull(right, entry.getKey());
            assertEquals(entry.getValue().getSuccess(), right.getSuccess(), entry.getKey());
            assertEquals(entry.getValue().getError(), right.getError(), entry.getKey());
        }
    }

    private static void assertCommit(CommitCall call, long oldOffset, long newOffset,
                                     boolean hasIncrements) {
        assertEquals(oldOffset, call.oldOffset);
        assertEquals(newOffset, call.newOffset);
        assertEquals(hasIncrements, call.hasIncrements);
    }

    static final class FakeMonotonicClock implements KafkaStatsConsumerEngine.MonotonicClock {
        private long nanos;

        @Override
        public long nanoTime() {
            return nanos;
        }

        void advanceSeconds(long seconds) {
            nanos = Math.addExact(nanos, seconds * 1_000_000_000L);
        }
    }

    static final class FailOnceParser extends KafkaLogMessageParser {
        private boolean failed;

        FailOnceParser() {
            super(new ObjectMapper());
        }

        @Override
        public ParsedKafkaLog parse(String value) throws BadKafkaMessageException {
            if (!failed && "EXPLODE".equals(value)) {
                failed = true;
                throw new RuntimeException("aggregate exploded");
            }
            return super.parse(value);
        }
    }

    static final class FastParser extends KafkaLogMessageParser {
        private final ParsedKafkaLog parsed = new ParsedKafkaLog(0,
                LocalDateTime.of(2026, 1, 2, 3, 4, 5), null, "DS1", "TD1");

        FastParser() {
            super(new ObjectMapper());
        }

        @Override
        public ParsedKafkaLog parse(String value) {
            return parsed;
        }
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
        int commitAttempts;
        long lastOld = Long.MIN_VALUE;
        long lastNew = Long.MIN_VALUE;
        KafkaBatchAggregationResult lastResult;
        final KafkaBatchAggregationResult committedTotal = new KafkaBatchAggregationResult();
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
            commitAttempts++;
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
            committedTotal.mergeFrom(result);
            dbOffset = newOffset;
            calls.add(new CommitCall(expectedOldOffset, newOffset,
                    result.hasIncrements(), result.getTotalSuccessIncrement()));
            if (failAfterApply) {
                throw new RuntimeException("commit result unknown");
            }
        }
    }
}
