package com.bsoft.cdcconfig.largescreen.stats.kafka.consumer;

import com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm.KafkaBatchAggregationResult;
import com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm.KafkaBatchAggregator;
import com.bsoft.cdcconfig.largescreen.stats.kafka.config.KafkaStatsProperties;
import com.bsoft.cdcconfig.largescreen.stats.kafka.message.KafkaLogMessageParser;
import com.bsoft.cdcconfig.largescreen.stats.kafka.progress.KafkaOffsetConflictException;
import com.bsoft.cdcconfig.largescreen.stats.kafka.progress.KafkaStatsBatchCommitter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.util.Collections;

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
        KafkaStatsProperties props = new KafkaStatsProperties();
        props.setBootstrapServers("mock:9092");
        props.setPollTimeoutMs(10L);
        props.setAlarmIntervalSeconds(0L);
        return new KafkaStatsConsumerEngine(TASK, TOPIC, batchSize, props,
                configs -> c, committer, new KafkaLogMessageParser(new ObjectMapper()),
                new KafkaBatchAggregator(), Clock.systemDefaultZone());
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

    static final class FakeCommitter implements KafkaStatsBatchCommitter {

        Long dbOffset;
        int commits;
        long lastOld = Long.MIN_VALUE;
        long lastNew = Long.MIN_VALUE;
        KafkaBatchAggregationResult lastResult;
        RuntimeException nextFailure;
        boolean failAfterApply;
        Long raceAdvanceTo;

        FakeCommitter(Long initial) {
            this.dbOffset = initial;
        }

        @Override
        public Long readNextOffset(String taskCode, String topic, int partition) {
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
            if (failAfterApply) {
                throw new RuntimeException("commit result unknown");
            }
        }
    }
}
