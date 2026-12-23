package com.bsoft.cdcconfig.largescreen.stats.kafka;

import com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm.KafkaBatchAggregationResult;
import com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm.KafkaBatchAggregator;
import com.bsoft.cdcconfig.largescreen.stats.kafka.config.KafkaStatsProperties;
import com.bsoft.cdcconfig.largescreen.stats.kafka.consumer.KafkaConsumerFactory;
import com.bsoft.cdcconfig.largescreen.stats.kafka.consumer.KafkaStatsConsumerEngine;
import com.bsoft.cdcconfig.largescreen.stats.kafka.progress.KafkaStatsBatchCommitter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.ibatis.exceptions.PersistenceException;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.MyBatisSystemException;
import org.junit.jupiter.api.Timeout;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 离线验证 A03FlushDriver 与共用断言：使用本地假 broker/consumer 与假事务存储
 * 驱动真实 KafkaStatsConsumerEngine，不连接任何数据库、Kafka 或 ZooKeeper。
 */
public class A03FlushDriverTest {

    private static final long POLL_TIMEOUT_MS = 1000L;
    private static final long RETRY_BACKOFF_MS = 50L;
    private static final int FLUSH_INTERVAL_SECONDS = 60;
    private static final String BATCH_TIME = "2026-12-17 12:00:00";
    private static final String REUSED_SID = "FAKE-REUSED-27";
    private static final DateTimeFormatter HOUR_KEY_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH");
    private static final DateTimeFormatter STAT_HOUR_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Test
    @Timeout(30)
    void firstRoundEmptyShortBatchTailCommitAndIdleTail() {
        OfflineRig rig = new OfflineRig("first-empty-short", "TASK_OFF_01", 2, 10L, 1, 0L);
        rig.open();
        A03FlushDriver driver = rig.driver;

        List<A03FlushDriver.BatchEvidence> batches = driver.accumulateTo("P1-acc", 13L);
        assertEquals(2, batches.size(), "P1 must observe two non-empty batches after empty poll");
        A03ExpectedLedger.BatchPlan plan = driver.previewPendingPlan("P1-preview");
        assertEquals(Arrays.asList(10L, 11L, 12L), plan.getOffsets());
        assertEquals(2, plan.getValidCount());
        assertEquals(1, plan.getInvalidCount());
        assertEquals(8, plan.getWrites().size());
        assertEquals(3, rig.broker.pollCount(), "P1 must record one empty poll plus two batches");

        rig.advanceSeconds(FLUSH_INTERVAL_SECONDS);
        A03ExpectedLedger.BatchPlan committed = driver.commitDueRound("P1-tail-commit", false, false);
        assertEquals(plan.getOffsets(), committed.getOffsets());
        assertEquals(13L, rig.engine.getCommittedOffset());
        assertEquals(KafkaStatsConsumerEngine.State.WAITING_END, rig.engine.getState());
        assertEquals(Collections.singletonList(POLL_TIMEOUT_MS), rig.sleeper.getSleeps());

        driver.idleTailExpiryRound("P1-tail-idle");
        assertEquals(Collections.singletonList(POLL_TIMEOUT_MS), rig.sleeper.getSleeps().subList(1, 2));
        assertEquals(3, rig.broker.pollCount(), "idle tail must not poll");
        A03ExpectedLedger.ExpectedSnapshot snapshot = rig.store.currentSnapshot();
        assertEquals(13L, snapshot.getNextOffset());
        assertEquals(7, snapshot.totalStatRows());
        assertEquals(1L, snapshot.getCumulativeSuccess());
        assertEquals(1L, snapshot.getCumulativeError());
    }

    @Test
    @Timeout(30)
    void dueBatchPollCommitsOnceAndIdleEmptyPollDoesNotCommit() {
        OfflineRig rig = new OfflineRig("due-poll-commit", "TASK_OFF_02", 2, 10L, 0, 0L);
        rig.open();
        A03FlushDriver driver = rig.driver;

        rig.advanceSeconds(FLUSH_INTERVAL_SECONDS);
        A03ExpectedLedger.BatchPlan plan = driver.commitDueRound("P2-due-poll", false, false);
        assertEquals(10L, plan.getOldOffset());
        assertEquals(12L, plan.getNewOffset());
        assertEquals(8, plan.getWrites().size());
        assertEquals(1, rig.committer.getCommitCallCount());
        assertEquals(KafkaStatsConsumerEngine.State.READY, rig.engine.getState());
        assertEquals(12L, rig.engine.getCurrentOffset());
        assertEquals(12L, rig.engine.getCommittedOffset());
        assertTrue(rig.sleeper.getSleeps().isEmpty(), "poll-based due commit must not sleep");
        assertEquals(7, rig.store.currentSnapshot().totalStatRows());

        rig.broker.setSuppressAllPolls(true);
        driver.idleEmptyPollExpiryRound("P2-idle-empty");
        assertEquals(1, rig.committer.getCommitCallCount(), "empty poll must not commit");
        assertEquals(12L, rig.store.currentSnapshot().getNextOffset());
        assertEquals(7, rig.store.currentSnapshot().totalStatRows());
    }

    @Test
    @Timeout(30)
    void continuousEmptyPollsStopAtMaxRoundsWithDiagnostics() {
        OfflineRig rig = new OfflineRig("max-rounds", "TASK_OFF_03", 1, 10L, 0, 0L);
        rig.open();
        rig.broker.setSuppressAllPolls(true);
        A03FlushDriver driver = rig.driver;

        AssertionError error = assertThrows(AssertionError.class,
                () -> driver.accumulateTo("P3-acc", 11L, 3, 10_000L));
        String message = error.getMessage();
        assertTrue(message.contains("exceeded maxRounds=3"), message);
        assertTrue(message.contains("scenario=max-rounds"), message);
        assertTrue(message.contains("P=10"), message);
        assertTrue(message.contains("Q=10"), message);
        assertTrue(message.contains("pendingQ=10"), message);
        assertTrue(message.contains("target=11"), message);
        assertTrue(message.contains("actualRounds=3"), message);
        assertFalse(message.contains("exceeded timeout="), message);
        assertTrue(message.endsWith(", elapsedMs=0"), message);
        assertEquals(3, rig.broker.pollCount(), "each bounded round performs exactly one poll");
        assertEquals(0, rig.store.writeCount());
        assertEquals(0, rig.committer.getCommitCallCount());
        assertEquals(0, rig.parser.getTotalCalls());
        assertEquals(0L, rig.monotonicClock.nanoTime());
    }

    @Test
    @Timeout(30)
    void continuousEmptyPollsStopAtWallTimeoutWithDiagnostics() {
        OfflineRig rig = new OfflineRig("wall-timeout", "TASK_OFF_04", 1, 10L, 0, 2000L);
        rig.open();
        rig.broker.setSuppressAllPolls(true);
        A03FlushDriver driver = rig.driver;

        AssertionError error = assertThrows(AssertionError.class,
                () -> driver.accumulateTo("P4-acc", 11L, 10, 1500L));
        String message = error.getMessage();
        assertTrue(message.contains("exceeded timeout=1500ms"), message);
        assertTrue(message.contains("scenario=wall-timeout"), message);
        assertTrue(message.contains("P=10"), message);
        assertTrue(message.contains("Q=10"), message);
        assertTrue(message.contains("pendingQ=10"), message);
        assertTrue(message.contains("target=11"), message);
        assertTrue(message.contains("actualRounds=1"), message);
        assertFalse(message.contains("exceeded maxRounds="), message);
        assertTrue(message.endsWith(", elapsedMs=2000"), message);
        assertEquals(1, rig.broker.pollCount());
        assertEquals(0, rig.store.writeCount());
    }

    @Test
    @Timeout(30)
    void accumulateElapsedBoundaryUsesNanosecondsAtTenThousandMillisLimit() {
        long[] acceptedMillis = {184L, 9999L, 10_000L};
        for (long boundaryMillis : acceptedMillis) {
            String scenario = "acc-boundary-" + boundaryMillis;
            OfflineRig rig = new OfflineRig(scenario, "TASK_OFF_25A", 1, 10L, 1,
                    boundaryMillis);
            rig.open();
            List<A03FlushDriver.BatchEvidence> batches =
                    rig.driver.accumulateTo("P25A-" + boundaryMillis, 11L, 10, 10_000L);
            assertEquals(1, batches.size(), scenario + ": must continue and poll data");
            assertEquals(2, rig.broker.pollCount(),
                    scenario + ": one empty first poll plus one data poll");
            assertEquals(0, rig.store.writeCount(), scenario + ": accumulate must not write");
            assertEquals(0, rig.committer.getCommitCallCount(),
                    scenario + ": accumulate must not commit");
            assertEquals(11L, rig.engine.getCurrentOffset(), scenario + ": Q must reach target");
            assertEquals(10L, rig.engine.getCommittedOffset(),
                    scenario + ": P must stay at baseline");
            assertEquals(0L, rig.monotonicClock.nanoTime(),
                    scenario + ": business clock must stay unchanged");
        }

        String scenario = "acc-boundary-10001";
        OfflineRig rig = new OfflineRig(scenario, "TASK_OFF_25B", 1, 10L, 1, 10_001L);
        rig.open();
        AssertionError error = assertThrows(AssertionError.class,
                () -> rig.driver.accumulateTo("P25B", 11L, 10, 10_000L));
        assertEquals("P25B: accumulate exceeded timeout=10000ms; scenario=" + scenario
                        + ", P=10, Q=10, pendingQ=10, target=11, actualRounds=1, elapsedMs=10001",
                error.getMessage());
        assertEquals(1, rig.broker.pollCount(),
                "P25B must stop before the next poll after the timeout check");
        assertEquals(0, rig.store.writeCount());
        assertEquals(0, rig.committer.getCommitCallCount());
        assertEquals(0, rig.parser.getTotalCalls());
        assertEquals(10L, rig.engine.getCurrentOffset());
        assertEquals(10L, rig.engine.getCommittedOffset());
        assertEquals(0L, rig.monotonicClock.nanoTime());
    }

    @Test
    @Timeout(30)
    void commitToTargetElapsedBoundaryUsesNanosecondsAtTenThousandMillisLimit() {
        long[] acceptedMillis = {184L, 9999L, 10_000L};
        for (long boundaryMillis : acceptedMillis) {
            String scenario = "commit-boundary-" + boundaryMillis;
            OfflineRig rig = new OfflineRig(scenario, "TASK_OFF_25C", 1, 10L, 1,
                    boundaryMillis);
            rig.open();
            rig.advanceSeconds(FLUSH_INTERVAL_SECONDS);
            List<A03ExpectedLedger.BatchPlan> plans =
                    rig.driver.commitToTarget("P25C-" + boundaryMillis, 11L, 10,
                            10_000L, false);
            assertEquals(1, plans.size(), scenario + ": must continue and commit once");
            assertEquals(10L, plans.get(0).getOldOffset());
            assertEquals(11L, plans.get(0).getNewOffset());
            assertEquals(2, rig.broker.pollCount(),
                    scenario + ": one empty first poll plus one data poll");
            assertEquals(1, rig.committer.getCommitCallCount(), scenario + ": one commit");
            assertEquals(11L, rig.engine.getCommittedOffset());
            assertEquals(11L, rig.engine.getCurrentOffset());
        }

        String scenario = "commit-boundary-10001";
        OfflineRig rig = new OfflineRig(scenario, "TASK_OFF_25D", 1, 10L, 1, 10_001L);
        rig.open();
        rig.advanceSeconds(FLUSH_INTERVAL_SECONDS);
        AssertionError error = assertThrows(AssertionError.class,
                () -> rig.driver.commitToTarget("P25D", 11L, 10, 10_000L, false));
        assertEquals("P25D: commitToTarget exceeded timeout=10000ms; scenario=" + scenario
                        + ", P=10, Q=10, pendingQ=10, target=11, actualRounds=1, elapsedMs=10001",
                error.getMessage());
        assertEquals(1, rig.broker.pollCount(),
                "P25D must stop before the next poll after the timeout check");
        assertEquals(0, rig.store.writeCount());
        assertEquals(0, rig.committer.getCommitCallCount());
        assertEquals(0, rig.parser.getTotalCalls());
        assertEquals(10L, rig.engine.getCurrentOffset());
        assertEquals(10L, rig.engine.getCommittedOffset());
    }

    @Test
    @Timeout(30)
    void crossBatchPreconditionRejectsSingleBatchOrSingleValidBatch() {
        OfflineRig singlePoll = new OfflineRig("single-poll", "TASK_OFF_05A", 3, 10L, 0, 0L);
        singlePoll.open();
        A03FlushDriver driverA = singlePoll.driver;
        driverA.accumulateTo("P5A-acc", 13L);
        A03ExpectedLedger.BatchPlan planA = driverA.previewPendingPlan("P5A-preview");
        AssertionError errorA = assertThrows(AssertionError.class,
                () -> driverA.assertCrossBatchBeforeExpiry("P5A-cross", planA));
        assertTrue(errorA.getMessage().contains("at least two non-empty polls"),
                errorA.getMessage());
        assertTrue(errorA.getMessage().contains("actual=1"), errorA.getMessage());

        OfflineRig singleValid = new OfflineRig("single-valid", "TASK_OFF_05B", 2, 10L, 0, 0L);
        singleValid.open();
        A03FlushDriver driverB = singleValid.driver;
        driverB.accumulateTo("P5B-acc", 13L);
        A03ExpectedLedger.BatchPlan planB = driverB.previewPendingPlan("P5B-preview");
        AssertionError errorB = assertThrows(AssertionError.class,
                () -> driverB.assertCrossBatchBeforeExpiry("P5B-cross", planB));
        assertTrue(errorB.getMessage().contains(
                "at least two batches with valid contributions"), errorB.getMessage());
        assertTrue(errorB.getMessage().contains("actual=1"), errorB.getMessage());
    }

    @Test
    @Timeout(30)
    void pollSliceRejectsSkippedOrDuplicateOffsets() {
        OfflineRig skipped = new OfflineRig("skipped-offset", "TASK_OFF_06A", 1, 10L, 0, 0L);
        skipped.open();
        skipped.broker.skipOffset(11L);
        AssertionError skipError = assertThrows(AssertionError.class,
                () -> skipped.driver.accumulateTo("P6A-acc", 13L));
        assertTrue(skipError.getMessage().contains("contiguous"), skipError.getMessage());
        assertTrue(skipError.getMessage().contains("expected=11"), skipError.getMessage());

        OfflineRig duplicate = new OfflineRig("duplicate-offset", "TASK_OFF_06B", 2, 10L, 0, 0L);
        duplicate.open();
        duplicate.broker.duplicateOffset(10L);
        AssertionError dupError = assertThrows(AssertionError.class,
                () -> duplicate.driver.accumulateTo("P6B-acc", 13L));
        assertTrue(dupError.getMessage().contains("contiguous"), dupError.getMessage());
        assertTrue(dupError.getMessage().contains("actual=10"), dupError.getMessage());
    }

    @Test
    @Timeout(30)
    void a58RollbackPrefixesAfterCasFirstMergeAndAllWritesThenReplayOnce() {
        for (int prefix : new int[]{1, 2, 8}) {
            OfflineRig rig = new OfflineRig("a58-prefix-" + prefix,
                    "TASK_OFF_07_" + prefix, 1, 10L, 0, 0L);
            rig.open();
            A03FlushDriver driver = rig.driver;

            driver.accumulateTo("P7-" + prefix + "-acc", 13L);
            A03ExpectedLedger.BatchPlan plan =
                    driver.previewPendingPlan("P7-" + prefix + "-preview");
            driver.assertCrossBatchBeforeExpiry("P7-" + prefix + "-cross", plan);
            assertEquals(8, plan.getWrites().size());
            assertEquals(3, rig.broker.pollCount());

            rig.store.failAfterWrites = prefix;
            int writesBefore = rig.port.writeCount();
            rig.advanceSeconds(FLUSH_INTERVAL_SECONDS);
            A03ExpectedLedger.BatchPlan failed =
                    driver.triggerFaultCommit("P7-" + prefix, plan, prefix, false);
            assertEquals(plan.getOffsets(), failed.getOffsets());

            List<A03FlushDriver.WriteView> prefixWrites =
                    rig.store.writesSince(writesBefore);
            assertEquals(prefix, prefixWrites.size());
            assertEquals(plan.getExpectedStatementIds().subList(0, prefix),
                    statementIds(prefixWrites),
                    "P7-" + prefix + ": write prefix statement sequence mismatch");
            if (prefix == 1) {
                assertEquals(Collections.singletonList(A03ExpectedLedger.STMT_CAS),
                        statementIds(prefixWrites));
            } else if (prefix == 2) {
                assertEquals(Arrays.asList(A03ExpectedLedger.STMT_CAS,
                                A03ExpectedLedger.STMT_CUMULATIVE),
                        statementIds(prefixWrites));
            } else {
                assertEquals(plan.getExpectedStatementIds(), statementIds(prefixWrites));
            }
            assertEquals(1, rig.committer.getCommitCallCount());
            assertEquals(3, rig.broker.pollCount(), "fault commit round must not poll");
            assertEquals(10L, rig.store.currentSnapshot().getNextOffset());
            assertEquals(0, rig.store.currentSnapshot().totalStatRows());

            rig.store.failAfterWrites = -1;
            driver.syncAfterRecovery("P7-" + prefix + "-sync");
            List<A03ExpectedLedger.BatchPlan> replayPlans = driver.commitToTarget(
                    "P7-" + prefix + "-replay", 13L, 20, 10_000L, true);
            assertEquals(3, replayPlans.size(), "P7-" + prefix + ": replay must commit each poll once");
            assertEquals(13L, rig.ledger.expectedNextOffset());
            assertEquals(13L, rig.engine.getCurrentOffset());
            assertEquals(13L, rig.engine.getCommittedOffset());
            assertEquals(KafkaStatsConsumerEngine.State.READY, rig.engine.getState());
            rig.parser.assertCounts(6, 4, 2);
            driver.assertParserCounts("P7-" + prefix + "-parser");
            assertEquals(4, rig.committer.getCommitCallCount(),
                    "P7-" + prefix + ": one failed commit plus three replay commits");
            assertEquals(1, countCommitFailures(rig.committer));
            assertEquals(2, rig.committer.getReadCallCount());
            assertEquals(0, rig.committer.getInjectedReadFailureCount());
            assertEquals(0, rig.committer.getInitializeCallCount());
            assertEquals(0, rig.committer.getPostCommitHookInvocationCount());
            assertEquals(Collections.singletonList(RETRY_BACKOFF_MS),
                    rig.sleeper.getSleeps());
            rig.port.verifyPersisted("P7-" + prefix + "-final", rig.ledger.expectedSnapshot());
            A03ExpectedLedger.ExpectedSnapshot snapshot = rig.store.currentSnapshot();
            assertEquals(13L, snapshot.getNextOffset());
            assertEquals(7, snapshot.totalStatRows());
            assertEquals(1L, snapshot.getCumulativeSuccess());
            assertEquals(1L, snapshot.getCumulativeError());
            assertEquals(2L, snapshot.getCumulativeTotal());
        }
    }

    @Test
    @Timeout(30)
    void frameworkWrappedInjectedFaultCommitIsAccepted() {
        assertWrappedInjectedFaultCommitAccepted("a58-wrapper-mybatis",
                "TASK_OFF_07W", FaultWrapper.MYBATIS_SYSTEM, "MyBatisSystemException");
    }

    @Test
    @Timeout(30)
    void multiLayerWrappedInjectedFaultCommitIsAccepted() {
        assertWrappedInjectedFaultCommitAccepted("a58-wrapper-multi",
                "TASK_OFF_07W2", FaultWrapper.MULTI_LAYER, "MyBatisSystemException");
    }

    private static void assertWrappedInjectedFaultCommitAccepted(String scenario,
                                                                  String taskCode,
                                                                  FaultWrapper wrapper,
                                                                  String expectedTopLevelClass) {
        OfflineRig rig = new OfflineRig(scenario, taskCode, 1, 10L, 0, 0L);
        rig.open();
        A03FlushDriver driver = rig.driver;

        driver.accumulateTo("P7W-acc", 13L);
        A03ExpectedLedger.BatchPlan plan = driver.previewPendingPlan("P7W-preview");
        driver.assertCrossBatchBeforeExpiry("P7W-cross", plan);
        assertEquals(8, plan.getWrites().size());
        assertEquals(3, rig.broker.pollCount());

        rig.store.failAfterWrites = 1;
        rig.store.faultWrapper = wrapper;
        int writesBefore = rig.port.writeCount();
        rig.advanceSeconds(FLUSH_INTERVAL_SECONDS);
        A03ExpectedLedger.BatchPlan failed =
                driver.triggerFaultCommit("P7W", plan, 1, false);
        assertEquals(plan.getOffsets(), failed.getOffsets());

        List<A03FlushDriver.WriteView> prefixWrites = rig.store.writesSince(writesBefore);
        assertEquals(1, prefixWrites.size());
        assertEquals(Collections.singletonList(A03ExpectedLedger.STMT_CAS),
                statementIds(prefixWrites));
        A03CommitBoundaryCommitter.CallRecord commit = rig.committer.getLastCommit();
        assertNotNull(commit);
        assertEquals(expectedTopLevelClass, commit.getExceptionClass(),
                "wrapped failure must retain the top-level diagnostic type");
        assertEquals("InjectedFaultException", commit.getRootCauseClass());
        assertEquals(1, commit.getInjectedFaultHits());
        assertTrue(commit.exceptionChainContains(
                A03MyBatisFaultInterceptor.InjectedFaultException.class));
        assertEquals(10L, rig.store.currentSnapshot().getNextOffset());
        assertEquals(0, rig.store.currentSnapshot().totalStatRows());
        assertEquals(1, rig.committer.getCommitCallCount());
        assertEquals(3, rig.broker.pollCount(), "fault commit round must not poll");

        rig.store.failAfterWrites = -1;
        driver.syncAfterRecovery("P7W-sync");
        List<A03ExpectedLedger.BatchPlan> replayPlans = driver.commitToTarget(
                "P7W-replay", 13L, 20, 10_000L, true);
        assertEquals(3, replayPlans.size(), "wrapped failure replay must commit each poll once");
        assertEquals(13L, rig.ledger.expectedNextOffset());
        assertEquals(13L, rig.engine.getCurrentOffset());
        assertEquals(KafkaStatsConsumerEngine.State.READY, rig.engine.getState());
        assertEquals(4, rig.committer.getCommitCallCount());
        assertEquals(1, countCommitFailures(rig.committer));
        rig.port.verifyPersisted("P7W-final", rig.ledger.expectedSnapshot());
        A03ExpectedLedger.ExpectedSnapshot snapshot = rig.store.currentSnapshot();
        assertEquals(13L, snapshot.getNextOffset());
        assertEquals(7, snapshot.totalStatRows());
    }

    @Test
    @Timeout(30)
    void sharedAssertionRejectsMissingOrMalformedInjectedFaultChains() {
        A03MyBatisFaultInterceptor.InjectedFaultException cyclicInjected =
                new A03MyBatisFaultInterceptor.InjectedFaultException("do-not-print-cyclic");
        RuntimeException cyclicWrapper = new RuntimeException(
                "do-not-print-cyclic-outer", cyclicInjected);
        cyclicInjected.initCause(cyclicWrapper);

        A03MyBatisFaultInterceptor.InjectedFaultException truncatedInjected =
                new A03MyBatisFaultInterceptor.InjectedFaultException(
                        "do-not-print-truncated",
                        new IllegalStateException("do-not-print-hidden-deeper-cause"));
        Throwable truncated = truncatedInjected;
        for (int layer = 0; layer < 31; layer++) {
            truncated = new RuntimeException("do-not-print-layer-" + layer, truncated);
        }

        Throwable[] cases = {
                new MyBatisSystemException(
                        new IllegalStateException("do-not-print-no-injection")),
                new MyBatisSystemException(
                        new InjectedFaultException("do-not-print-same-simple-name")),
                new MyBatisSystemException(
                        new IllegalStateException("InjectedFaultException")),
                new MyBatisSystemException(
                        new A03MyBatisFaultInterceptor.InjectedFaultException(
                                "do-not-print-duplicate-outer",
                                new A03MyBatisFaultInterceptor.InjectedFaultException(
                                        "do-not-print-duplicate-inner"))),
                new MyBatisSystemException(
                        new A03MyBatisFaultInterceptor.InjectedFaultException(
                                "do-not-print-wrong-root",
                                new IllegalStateException("do-not-print-downstream"))),
                new IllegalStateException("do-not-print-verification-outer",
                        new AssertionError("do-not-print-verification",
                                new A03MyBatisFaultInterceptor.InjectedFaultException(
                                        "do-not-print-verification-injected"))),
                cyclicWrapper,
                truncated
        };
        String[] names = {"no-injection", "same-simple-name", "text-only",
                "duplicate-injection", "wrong-root-cause", "verification-failure-mixed",
                "cyclic-chain", "truncated-chain"};
        for (int i = 0; i < cases.length; i++) {
            final A03CommitBoundaryCommitter.CallRecord recorded = recordCommitFailure(cases[i]);
            final String label = names[i];
            AssertionError error = assertThrows(AssertionError.class,
                    () -> A03FlushDriver.assertInjectedFaultCommitRecord(label, recorded));
            String message = error.getMessage();
            assertNotNull(message);
            assertTrue(message.contains("top="), message);
            assertTrue(message.contains("chain="), message);
            assertTrue(message.contains("hits="), message);
            assertTrue(message.contains("chainComplete="), message);
            assertTrue(message.contains("verificationFailure="), message);
            assertFalse(message.contains("do-not-print"),
                    "failure diagnostics must not print original exception messages: " + message);
        }
    }

    private static A03CommitBoundaryCommitter.CallRecord recordCommitFailure(Throwable failure) {
        A03CommitBoundaryCommitter committer = new A03CommitBoundaryCommitter(
                new ThrowingCommitter(failure));
        try {
            committer.commitBatch("TASK_OFF_CHAIN", "offline.topic", 0, 1L, 2L,
                    new KafkaBatchAggregationResult());
        } catch (RuntimeException | Error expected) {
            A03CommitBoundaryCommitter.CallRecord record = committer.getLastCommit();
            assertNotNull(record, "committer must record failed commit");
            assertTrue(record.isFailed(), "committer must mark failed commit");
            return record;
        }
        throw new AssertionError("offline commit failure was not propagated");
    }

    @Test
    @Timeout(30)
    void a58RecoveryReadFailsTwiceWithoutPollOrWriteThenReplay() {
        OfflineRig rig = new OfflineRig("a58-read-failures", "TASK_OFF_08", 1, 10L, 0, 0L);
        rig.open();
        A03FlushDriver driver = rig.driver;

        driver.accumulateTo("P8-acc", 13L);
        A03ExpectedLedger.BatchPlan plan = driver.previewPendingPlan("P8-preview");
        driver.assertCrossBatchBeforeExpiry("P8-cross", plan);

        rig.store.failAfterWrites = 2;
        rig.committer.armRecoveryReadFailures(2);
        rig.advanceSeconds(FLUSH_INTERVAL_SECONDS);
        driver.triggerFaultCommit("P8-fault", plan, 2, true);

        assertEquals(KafkaStatsConsumerEngine.State.RECOVERING, rig.engine.getState());
        assertEquals(10L, rig.engine.getCurrentOffset());
        assertEquals(10L, rig.engine.getCommittedOffset());
        assertEquals(2, rig.committer.getReadCallCount());
        assertEquals(1, rig.committer.getInjectedReadFailureCount());
        assertEquals(Collections.singletonList(RETRY_BACKOFF_MS), rig.sleeper.getSleeps());
        assertEquals(0, rig.store.currentSnapshot().totalStatRows());

        int pollsBefore = rig.broker.pollCount();
        int writesBefore = rig.store.writeCount();
        int parsesBefore = rig.parser.getTotalCalls();
        int commitsBefore = rig.committer.getCommitCallCount();

        rig.engine.processOnce();
        assertEquals(KafkaStatsConsumerEngine.State.RECOVERING, rig.engine.getState());
        assertEquals(10L, rig.engine.getCurrentOffset());
        assertEquals(3, rig.committer.getReadCallCount());
        assertEquals(2, rig.committer.getInjectedReadFailureCount());
        assertEquals(Arrays.asList(RETRY_BACKOFF_MS, RETRY_BACKOFF_MS),
                rig.sleeper.getSleeps());
        assertEquals(pollsBefore, rig.broker.pollCount());
        assertEquals(writesBefore, rig.store.writeCount());
        assertEquals(parsesBefore, rig.parser.getTotalCalls());
        assertEquals(commitsBefore, rig.committer.getCommitCallCount());

        rig.engine.processOnce();
        assertEquals(KafkaStatsConsumerEngine.State.READY, rig.engine.getState());
        assertEquals(10L, rig.engine.getCurrentOffset());
        assertEquals(10L, rig.engine.getCommittedOffset());
        assertEquals(4, rig.committer.getReadCallCount());
        assertEquals(2, rig.committer.getInjectedReadFailureCount());
        A03CommitBoundaryCommitter.CallRecord read4 = rig.committer.getLastRead();
        assertNotNull(read4);
        assertTrue(read4.isSucceeded());
        assertFalse(read4.isFailed());
        assertFalse(read4.isInjected());
        assertEquals(10L, read4.getReturnedOffset().longValue());
        assertEquals(Arrays.asList(RETRY_BACKOFF_MS, RETRY_BACKOFF_MS),
                rig.sleeper.getSleeps());
        assertEquals(pollsBefore, rig.broker.pollCount());
        assertEquals(writesBefore, rig.store.writeCount());
        assertEquals(parsesBefore, rig.parser.getTotalCalls());
        assertEquals(commitsBefore, rig.committer.getCommitCallCount());
        assertEquals(0, rig.store.currentSnapshot().totalStatRows());

        rig.store.failAfterWrites = -1;
        driver.syncAfterRecovery("P8-sync");
        List<A03ExpectedLedger.BatchPlan> replayPlans = driver.commitToTarget(
                "P8-replay", 13L, 20, 10_000L, true);
        assertEquals(3, replayPlans.size());
        assertEquals(13L, rig.ledger.expectedNextOffset());
        assertEquals(13L, rig.engine.getCurrentOffset());
        assertEquals(KafkaStatsConsumerEngine.State.READY, rig.engine.getState());
        rig.parser.assertCounts(6, 4, 2);
        driver.assertParserCounts("P8-parser");
        assertEquals(4, rig.committer.getCommitCallCount());
        assertEquals(4, rig.committer.getReadCallCount());
        assertEquals(2, rig.committer.getInjectedReadFailureCount());
        assertEquals(0, rig.committer.getInitializeCallCount());
        assertEquals(0, rig.committer.getPostCommitHookInvocationCount());
        assertEquals(Arrays.asList(RETRY_BACKOFF_MS, RETRY_BACKOFF_MS, RETRY_BACKOFF_MS),
                rig.sleeper.getSleeps());
        rig.port.verifyPersisted("P8-final", rig.ledger.expectedSnapshot());
        A03ExpectedLedger.ExpectedSnapshot snapshot = rig.store.currentSnapshot();
        assertEquals(13L, snapshot.getNextOffset());
        assertEquals(7, snapshot.totalStatRows());
        assertEquals(1L, snapshot.getCumulativeSuccess());
        assertEquals(1L, snapshot.getCumulativeError());
    }

    @Test
    @Timeout(30)
    void a59PostCommitHookSeesIndependentSnapshotAndFollowUpAddsOnce() {
        OfflineRig rig = new OfflineRig("a59-post-commit", "TASK_OFF_09", 1, 10L, 0, 0L);
        rig.open();
        A03FlushDriver driver = rig.driver;

        driver.accumulateTo("P9-acc", 13L);
        A03ExpectedLedger.BatchPlan initialPlan = driver.previewPendingPlan("P9-preview");
        driver.assertCrossBatchBeforeExpiry("P9-cross", initialPlan);
        assertEquals(8, initialPlan.getWrites().size());
        int writesBase = rig.port.writeCount();
        List<A03ExpectedLedger.BatchPlan> capturedPlan = new ArrayList<>();
        List<String> capturedTxSid = new ArrayList<>();
        List<String> capturedSnapshotSid = new ArrayList<>();

        rig.committer.setPostCommitHook(() -> {
            A03ExpectedLedger.BatchPlan plan = initialPlan;
            List<A03FlushDriver.WriteView> hookWrites = rig.port.writesSince(writesBase);
            assertEquals(plan.getWrites().size(), hookWrites.size(),
                    "P9 hook must observe eight committed writes");
            for (int i = 0; i < hookWrites.size(); i++) {
                A03FlushDriver.assertWriteMatchesExpected("P9-hook-write#" + (i + 1),
                        hookWrites.get(i), plan.getWrites().get(i));
            }
            A03FlushDriver.assertWritePrefixConsistency("P9-hook-prefix",
                    hookWrites, 0, hookWrites.size());
            String txSid = hookWrites.get(0).getConnectionSid();
            assertEquals(plan.getNewOffset(), rig.store.currentSnapshot().getNextOffset(),
                    "P9 hook must observe committed Q");
            A03ExpectedLedger.ExpectedSnapshot expected =
                    rig.ledger.batchExpectedSnapshot(plan, plan.getNewOffset());
            assertEquals(7, expected.totalStatRows());
            assertSnapshotEquals("P9-hook-independent", expected,
                    rig.store.currentSnapshot());
            String snapshotSid = rig.port.verifyPersisted("P9-hook-independent", expected);
            assertNotNull(snapshotSid, "P9 hook snapshot SID must be recorded");
            assertFalse(snapshotSid.trim().isEmpty(), "P9 hook snapshot SID must be non-blank");
            capturedPlan.add(plan);
            capturedTxSid.add(txSid);
            capturedSnapshotSid.add(snapshotSid);
            throw new A03CommitBoundaryCommitter.PostCommitInjectedException(
                    "P9 simulated caller-observed failure after commit");
        });

        rig.advanceSeconds(FLUSH_INTERVAL_SECONDS);
        A03ExpectedLedger.BatchPlan committed =
                driver.commitDueRound("P9-expiry-commit", true, false);
        assertEquals(initialPlan.getOffsets(), committed.getOffsets());
        assertEquals(initialPlan.getNewOffset(), committed.getNewOffset());
        assertEquals(1, rig.committer.getPostCommitHookInvocationCount());
        assertEquals(1, capturedPlan.size());
        assertNotNull(capturedTxSid.get(0));
        assertNotNull(capturedSnapshotSid.get(0));
        A03CommitBoundaryCommitter.CallRecord commit = rig.committer.getLastCommit();
        assertNotNull(commit);
        assertTrue(commit.isSucceeded());
        assertFalse(commit.isFailed());
        assertEquals("PostCommitInjectedException",
                commit.getPostCommitHookExceptionClass());
        assertEquals("PostCommitInjectedException",
                commit.getPostCommitHookRootCauseClass());
        assertEquals(0, commit.getPostCommitHookInjectedFaultHits());
        assertFalse(commit.isPostCommitHookVerificationFailure());
        assertEquals(2, rig.committer.getReadCallCount(),
                "P9 must perform open read plus one recovery read");
        assertEquals(initialPlan.getNewOffset(),
                rig.committer.getLastRead().getReturnedOffset().longValue());
        assertEquals(KafkaStatsConsumerEngine.State.WAITING_END, rig.engine.getState());
        assertEquals(initialPlan.getNewOffset(), rig.engine.getCurrentOffset());
        assertEquals(initialPlan.getNewOffset(), rig.engine.getCommittedOffset());
        assertTrue(rig.sleeper.getSleeps().isEmpty());
        assertEquals(1, rig.committer.getCommitCallCount());

        driver.idleTailExpiryRound("P9-tail-reread");
        assertEquals(1, rig.committer.getCommitCallCount(),
                "re-reading committed Q must not merge again");
        assertEquals(7, rig.store.currentSnapshot().totalStatRows());
        assertEquals(13L, rig.store.currentSnapshot().getNextOffset());
        assertEquals(1L, rig.store.currentSnapshot().getCumulativeSuccess());
        assertEquals(1L, rig.store.currentSnapshot().getCumulativeError());

        A03TestMessages.Message followUp = A03TestMessages.fuMessage(rig.topic, 915101L);
        rig.addMessage(13L, followUp);
        rig.advanceSeconds(FLUSH_INTERVAL_SECONDS);
        A03ExpectedLedger.BatchPlan fuPlan = driver.commitDueRound("P9-follow-up", false, false);
        assertEquals(13L, fuPlan.getOldOffset());
        assertEquals(14L, fuPlan.getNewOffset());
        assertEquals(14L, rig.ledger.expectedNextOffset());
        assertEquals(14L, rig.engine.getCurrentOffset());
        assertEquals(KafkaStatsConsumerEngine.State.READY, rig.engine.getState());
        rig.parser.assertCounts(4, 3, 1);
        driver.assertParserCounts("P9-final-parser");
        assertEquals(1, rig.committer.getPostCommitHookInvocationCount(),
                "P9 post-commit hook must remain one-shot");
        assertEquals(2, rig.committer.getReadCallCount(),
                "P9 follow-up commit must not need recovery read");
        assertEquals(2, rig.committer.getCommitCallCount());
        rig.port.verifyPersisted("P9-final", rig.ledger.expectedSnapshot());
        A03ExpectedLedger.ExpectedSnapshot finalSnapshot = rig.store.currentSnapshot();
        assertEquals(14L, finalSnapshot.getNextOffset());
        assertEquals(12, finalSnapshot.totalStatRows());
        assertEquals(2L, finalSnapshot.getCumulativeSuccess());
        assertEquals(1L, finalSnapshot.getCumulativeError());
        assertEquals(3L, finalSnapshot.getCumulativeTotal());
        String fuTxSid = rig.store.getWrites().get(8).getConnectionSid();
        assertNotNull(fuTxSid, "P9 follow-up transaction SID must be recorded");
        assertFalse(fuTxSid.trim().isEmpty(), "P9 follow-up transaction SID must be non-blank");
    }

    @Test
    @Timeout(30)
    void reusedSidAcrossSequentialSnapshotsAndTransactionsIsAccepted() {
        OfflineRig commit = new OfflineRig("sid-reuse-commit", "TASK_OFF_26A", 1, 10L, 0, 0L);
        commit.port.forcedSnapshotSid = REUSED_SID;
        commit.store.forcedTransactionSid = REUSED_SID;
        commit.open();
        A03FlushDriver driver = commit.driver;

        driver.accumulateTo("P26A-acc", 13L);
        driver.previewPendingPlan("P26A-preview");
        commit.advanceSeconds(FLUSH_INTERVAL_SECONDS);
        A03ExpectedLedger.BatchPlan first =
                driver.commitDueRound("P26A-commit", false, false);
        assertEquals(10L, first.getOldOffset());
        assertEquals(13L, first.getNewOffset());
        assertEquals(8, first.getWrites().size());
        assertEquals(1, commit.committer.getCommitCallCount());
        assertEquals(13L, commit.store.currentSnapshot().getNextOffset());
        assertEquals(7, commit.store.currentSnapshot().totalStatRows());
        List<A03FlushDriver.WriteView> firstWrites = commit.store.getWrites();
        assertEquals(8, firstWrites.size());
        for (A03FlushDriver.WriteView write : firstWrites) {
            assertEquals(REUSED_SID, write.getConnectionSid());
        }
        String commitEvidence = commit.evidence.toString();
        int firstCommitSidAt = commitEvidence.indexOf("sid=" + REUSED_SID);
        assertTrue(firstCommitSidAt >= 0, commitEvidence);
        assertTrue(commitEvidence.indexOf("sid=" + REUSED_SID, firstCommitSidAt + 1) >= 0,
                "reused SID must appear in multiple snapshot diagnostics");

        commit.addMessage(13L, A03TestMessages.fuMessage(commit.topic, 900201L));
        commit.advanceSeconds(FLUSH_INTERVAL_SECONDS);
        A03ExpectedLedger.BatchPlan followUp =
                driver.commitDueRound("P26A-follow-up", false, false);
        assertEquals(13L, followUp.getOldOffset());
        assertEquals(14L, followUp.getNewOffset());
        assertEquals(8, followUp.getWrites().size());
        assertEquals(2, commit.committer.getCommitCallCount());
        assertEquals(14L, commit.store.currentSnapshot().getNextOffset());
        assertEquals(12, commit.store.currentSnapshot().totalStatRows());
        List<A03FlushDriver.WriteView> allWrites = commit.store.getWrites();
        assertEquals(16, allWrites.size());
        for (int i = 8; i < 16; i++) {
            assertEquals(REUSED_SID, allWrites.get(i).getConnectionSid());
        }
        assertEquals(firstWrites.get(0).getConnectionSid(),
                allWrites.get(8).getConnectionSid(),
                "different transactions may reuse the same session SID");
        int pollsBeforeIdle = commit.broker.pollCount();
        driver.idleTailExpiryRound("P26A-tail-idle");
        assertEquals(2, commit.committer.getCommitCallCount());
        assertEquals(16, commit.store.writeCount());
        assertEquals(pollsBeforeIdle, commit.broker.pollCount());

        OfflineRig rollback = new OfflineRig("sid-reuse-rollback",
                "TASK_OFF_26B", 1, 10L, 0, 0L);
        rollback.port.forcedSnapshotSid = REUSED_SID;
        rollback.store.forcedTransactionSid = REUSED_SID;
        rollback.open();
        A03FlushDriver rollbackDriver = rollback.driver;
        rollbackDriver.accumulateTo("P26B-acc", 13L);
        A03ExpectedLedger.BatchPlan plan =
                rollbackDriver.previewPendingPlan("P26B-preview");
        rollback.store.failAfterWrites = 2;
        rollback.advanceSeconds(FLUSH_INTERVAL_SECONDS);
        A03ExpectedLedger.BatchPlan failed =
                rollbackDriver.triggerFaultCommit("P26B-fault", plan, 2, false);
        assertEquals(plan.getOffsets(), failed.getOffsets());
        assertEquals(1, rollback.committer.getCommitCallCount());
        assertEquals(2, rollback.store.writeCount());
        assertEquals(10L, rollback.store.currentSnapshot().getNextOffset());
        assertEquals(0, rollback.store.currentSnapshot().totalStatRows());
        assertEquals(KafkaStatsConsumerEngine.State.READY, rollback.engine.getState());
        for (A03FlushDriver.WriteView write : rollback.store.getWrites()) {
            assertEquals(REUSED_SID, write.getConnectionSid());
        }

        rollback.store.failAfterWrites = -1;
        rollbackDriver.syncAfterRecovery("P26B-sync");
        List<A03ExpectedLedger.BatchPlan> replayPlans = rollbackDriver.commitToTarget(
                "P26B-replay", 13L, 20, 10_000L, true);
        assertEquals(3, replayPlans.size());
        assertEquals(13L, rollback.ledger.expectedNextOffset());
        assertEquals(13L, rollback.engine.getCurrentOffset());
        assertEquals(13L, rollback.engine.getCommittedOffset());
        assertEquals(KafkaStatsConsumerEngine.State.READY, rollback.engine.getState());
        assertEquals(13L, rollback.store.currentSnapshot().getNextOffset());
        assertEquals(7, rollback.store.currentSnapshot().totalStatRows());
        assertEquals(4, rollback.committer.getCommitCallCount());
        assertEquals(1, countCommitFailures(rollback.committer));
        for (A03FlushDriver.WriteView write : rollback.store.getWrites()) {
            assertEquals(REUSED_SID, write.getConnectionSid());
        }
    }

    @Test
    @Timeout(30)
    void reusedSidDoesNotMaskWrongDataOffsetOrRollbackResidue() {
        OfflineRig wrongData = new OfflineRig("sid-reuse-wrong-data",
                "TASK_OFF_27A", 1, 10L, 0, 0L);
        wrongData.port.forcedSnapshotSid = REUSED_SID;
        wrongData.store.forcedTransactionSid = REUSED_SID;
        wrongData.open();
        wrongData.driver.accumulateTo("P27A-acc", 13L);
        wrongData.driver.previewPendingPlan("P27A-preview");
        wrongData.store.doubleApplyIncrements = true;
        wrongData.advanceSeconds(FLUSH_INTERVAL_SECONDS);
        AssertionError dataError = assertThrows(AssertionError.class,
                () -> wrongData.driver.commitDueRound("P27A-commit", false, false));
        assertTrue(dataError.getMessage().contains("cumulative success mismatch"),
                dataError.getMessage());
        assertEquals(13L, wrongData.store.currentSnapshot().getNextOffset());
        assertEquals(7, wrongData.store.currentSnapshot().totalStatRows());

        OfflineRig wrongOffset = new OfflineRig("sid-reuse-wrong-offset",
                "TASK_OFF_27B", 1, 10L, 0, 0L);
        wrongOffset.port.forcedSnapshotSid = REUSED_SID;
        wrongOffset.store.forcedTransactionSid = REUSED_SID;
        wrongOffset.open();
        wrongOffset.driver.accumulateTo("P27B-acc", 13L);
        wrongOffset.driver.previewPendingPlan("P27B-preview");
        wrongOffset.store.committedOffsetDelta = 1L;
        wrongOffset.advanceSeconds(FLUSH_INTERVAL_SECONDS);
        AssertionError offsetError = assertThrows(AssertionError.class,
                () -> wrongOffset.driver.commitDueRound("P27B-commit", false, false));
        assertTrue(offsetError.getMessage().contains("nextOffset mismatch"),
                offsetError.getMessage());
        assertEquals(14L, wrongOffset.store.currentSnapshot().getNextOffset());

        OfflineRig residue = new OfflineRig("sid-reuse-rollback-residue",
                "TASK_OFF_27C", 1, 10L, 0, 0L);
        residue.port.forcedSnapshotSid = REUSED_SID;
        residue.store.forcedTransactionSid = REUSED_SID;
        residue.open();
        residue.driver.accumulateTo("P27C-acc", 13L);
        A03ExpectedLedger.BatchPlan residuePlan =
                residue.driver.previewPendingPlan("P27C-preview");
        residue.store.failAfterWrites = 2;
        residue.store.leaveResidueOnInjectedFailure = true;
        residue.advanceSeconds(FLUSH_INTERVAL_SECONDS);
        AssertionError rollbackError = assertThrows(AssertionError.class,
                () -> residue.driver.triggerFaultCommit("P27C-fault", residuePlan, 2, false));
        assertTrue(rollbackError.getMessage().contains("cumulative presence mismatch"),
                rollbackError.getMessage());
        assertEquals(10L, residue.store.currentSnapshot().getNextOffset());
        assertTrue(residue.store.currentSnapshot().totalStatRows() > 0);
    }

    @Test
    @Timeout(30)
    void missingOrDuplicateWriteIsRejected() {
        OfflineRig missing = new OfflineRig("missing-write", "TASK_OFF_10A", 1, 10L, 0, 0L);
        missing.open();
        missing.driver.accumulateTo("P10A-acc", 13L);
        missing.driver.previewPendingPlan("P10A-preview");
        missing.store.skipEmitOrdinal = 2;
        missing.advanceSeconds(FLUSH_INTERVAL_SECONDS);
        AssertionError missingError = assertThrows(AssertionError.class,
                () -> missing.driver.commitDueRound("P10A-commit", false, false));
        assertTrue(missingError.getMessage().contains("committed write count mismatch"),
                missingError.getMessage());
        assertTrue(missingError.getMessage().contains("expected=8"), missingError.getMessage());
        assertTrue(missingError.getMessage().contains("actual=7"), missingError.getMessage());
        assertEquals(7, missing.store.writeCount());

        OfflineRig duplicate = new OfflineRig("duplicate-write", "TASK_OFF_10B", 1, 10L, 0, 0L);
        duplicate.open();
        duplicate.driver.accumulateTo("P10B-acc", 13L);
        duplicate.driver.previewPendingPlan("P10B-preview");
        duplicate.store.duplicateEmitOrdinal = 2;
        duplicate.advanceSeconds(FLUSH_INTERVAL_SECONDS);
        AssertionError duplicateError = assertThrows(AssertionError.class,
                () -> duplicate.driver.commitDueRound("P10B-commit", false, false));
        assertTrue(duplicateError.getMessage().contains("committed write count mismatch"),
                duplicateError.getMessage());
        assertTrue(duplicateError.getMessage().contains("expected=8"),
                duplicateError.getMessage());
        assertTrue(duplicateError.getMessage().contains("actual=9"),
                duplicateError.getMessage());
        assertEquals(9, duplicate.store.writeCount());
    }

    @Test
    @Timeout(30)
    void doubleApplyOrMissingPersistIsRejected() {
        OfflineRig doubled = new OfflineRig("double-apply", "TASK_OFF_11A", 1, 10L, 0, 0L);
        doubled.open();
        doubled.driver.accumulateTo("P11A-acc", 13L);
        doubled.driver.previewPendingPlan("P11A-preview");
        doubled.store.doubleApplyIncrements = true;
        doubled.advanceSeconds(FLUSH_INTERVAL_SECONDS);
        AssertionError doubleError = assertThrows(AssertionError.class,
                () -> doubled.driver.commitDueRound("P11A-commit", false, false));
        assertTrue(doubleError.getMessage().contains("cumulative success mismatch"),
                doubleError.getMessage());
        A03ExpectedLedger.ExpectedSnapshot doubledSnapshot = doubled.store.currentSnapshot();
        assertEquals(2L, doubledSnapshot.getCumulativeSuccess());
        assertEquals(2L, doubledSnapshot.getCumulativeError());
        assertEquals(7, doubledSnapshot.totalStatRows());

        OfflineRig missing = new OfflineRig("missing-commit", "TASK_OFF_11B", 1, 10L, 0, 0L);
        missing.open();
        missing.driver.accumulateTo("P11B-acc", 13L);
        missing.driver.previewPendingPlan("P11B-preview");
        missing.store.noPersistCommit = true;
        missing.advanceSeconds(FLUSH_INTERVAL_SECONDS);
        AssertionError missingError = assertThrows(AssertionError.class,
                () -> missing.driver.commitDueRound("P11B-commit", false, false));
        assertTrue(missingError.getMessage().contains("committed write count mismatch"),
                missingError.getMessage());
        assertTrue(missingError.getMessage().contains("actual=0"),
                missingError.getMessage());
        assertEquals(0, missing.store.writeCount());
        assertEquals(10L, missing.store.currentSnapshot().getNextOffset());
        assertEquals(0, missing.store.currentSnapshot().totalStatRows());
    }

    @Test
    @Timeout(30)
    void earlyCommitBeforeExpiryIsRejected() {
        OfflineRig rig = new OfflineRig("early-commit", "TASK_OFF_12", 1, 10L, 0, 0L);
        rig.open();
        rig.advanceSeconds(FLUSH_INTERVAL_SECONDS);
        AssertionError error = assertThrows(AssertionError.class,
                () -> rig.driver.accumulateTo("P12-acc", 13L));
        assertTrue(error.getMessage().contains("before expiry"), error.getMessage());
        assertEquals(1, rig.committer.getCommitCallCount());
        assertEquals(8, rig.store.writeCount());
        assertEquals(11L, rig.store.currentSnapshot().getNextOffset());
        assertEquals(1, rig.parser.getTotalCalls());
        assertEquals(1, rig.parser.getValidCalls());
        assertEquals(0, rig.parser.getInvalidCalls());
    }

    @Test
    @Timeout(30)
    void sharedWriteAssertionsAcceptValidPrefixAndRejectViolations() {
        Map<String, Object> expectedParams = new LinkedHashMap<>();
        expectedParams.put("taskCode", "TASK_OFF_13");
        expectedParams.put("topic", "offline.a03.shared");
        expectedParams.put("partition", 0L);
        expectedParams.put("oldOffset", 10L);
        expectedParams.put("newOffset", 11L);
        A03ExpectedLedger.WriteExpectation expected =
                new A03ExpectedLedger.WriteExpectation(
                        A03ExpectedLedger.STMT_CAS, expectedParams);
        A03FlushDriver.WriteView valid = validWriteView(expectedParams, "FAKE-TX-1", BATCH_TIME);
        assertDoesNotThrow(() -> A03FlushDriver.assertWriteMatchesExpected(
                "P13-positive", valid, expected));

        String userId = A03IndependentSnapshotVerifier.EXPECTED_USER;
        Map<String, Object> missingBatchTime = new LinkedHashMap<>(expectedParams);
        Map<String, Object> blankBatchTime = new LinkedHashMap<>(expectedParams);
        blankBatchTime.put("batchTime", "   ");
        Map<String, Object> extraKey = new LinkedHashMap<>(expectedParams);
        extraKey.put("extraKey", "x");
        extraKey.put("batchTime", BATCH_TIME);
        Map<String, Object> wrongValue = new LinkedHashMap<>(expectedParams);
        wrongValue.put("newOffset", 12L);
        wrongValue.put("batchTime", BATCH_TIME);

        assertWriteAssertionFails("null-view",
                null, expected, "write event is null");
        assertWriteAssertionFails("wrong-statement",
                new A03FlushDriver.WriteView(A03ExpectedLedger.STMT_CUMULATIVE,
                        withBatchTime(expectedParams), 1, true, "FAKE-TX-1",
                        userId, userId, userId),
                expected, "statementId mismatch");
        assertWriteAssertionFails("rows",
                new A03FlushDriver.WriteView(A03ExpectedLedger.STMT_CAS,
                        withBatchTime(expectedParams), 2, true, "FAKE-TX-1",
                        userId, userId, userId),
                expected, "affected rows must be 1");
        assertWriteAssertionFails("tx-inactive",
                new A03FlushDriver.WriteView(A03ExpectedLedger.STMT_CAS,
                        withBatchTime(expectedParams), 1, false, "FAKE-TX-1",
                        userId, userId, userId),
                expected, "active transaction");
        assertWriteAssertionFails("user",
                new A03FlushDriver.WriteView(A03ExpectedLedger.STMT_CAS,
                        withBatchTime(expectedParams), 1, true, "FAKE-TX-1",
                        "OTHER", userId, userId),
                expected, "USER mismatch");
        assertWriteAssertionFails("session-user",
                new A03FlushDriver.WriteView(A03ExpectedLedger.STMT_CAS,
                        withBatchTime(expectedParams), 1, true, "FAKE-TX-1",
                        userId, "OTHER", userId),
                expected, "SESSION_USER mismatch");
        assertWriteAssertionFails("schema",
                new A03FlushDriver.WriteView(A03ExpectedLedger.STMT_CAS,
                        withBatchTime(expectedParams), 1, true, "FAKE-TX-1",
                        userId, userId, "OTHER"),
                expected, "CURRENT_SCHEMA mismatch");
        assertWriteAssertionFails("null-sid",
                new A03FlushDriver.WriteView(A03ExpectedLedger.STMT_CAS,
                        withBatchTime(expectedParams), 1, true, null,
                        userId, userId, userId),
                expected, "null write connection SID");
        assertWriteAssertionFails("blank-sid",
                new A03FlushDriver.WriteView(A03ExpectedLedger.STMT_CAS,
                        withBatchTime(expectedParams), 1, true, "   ",
                        userId, userId, userId),
                expected, "blank write connection SID");
        assertWriteAssertionFails("missing-batch-time",
                new A03FlushDriver.WriteView(A03ExpectedLedger.STMT_CAS,
                        missingBatchTime, 1, true, "FAKE-TX-1",
                        userId, userId, userId),
                expected, "bound parameter key set mismatch");
        assertWriteAssertionFails("blank-batch-time",
                new A03FlushDriver.WriteView(A03ExpectedLedger.STMT_CAS,
                        blankBatchTime, 1, true, "FAKE-TX-1",
                        userId, userId, userId),
                expected, "batchTime parameter missing or blank");
        assertWriteAssertionFails("extra-key",
                new A03FlushDriver.WriteView(A03ExpectedLedger.STMT_CAS,
                        extraKey, 1, true, "FAKE-TX-1",
                        userId, userId, userId),
                expected, "bound parameter key set mismatch");
        assertWriteAssertionFails("wrong-value",
                new A03FlushDriver.WriteView(A03ExpectedLedger.STMT_CAS,
                        wrongValue, 1, true, "FAKE-TX-1",
                        userId, userId, userId),
                expected, "parameter newOffset mismatch");

        A03FlushDriver.WriteView secondSame = validWriteView(
                expectedParams, "FAKE-TX-1", BATCH_TIME);
        assertDoesNotThrow(() -> A03FlushDriver.assertWritePrefixConsistency(
                "P13-prefix-positive", Arrays.asList(valid, secondSame), 0, 2));
        A03FlushDriver.WriteView otherSid = validWriteView(
                expectedParams, "FAKE-TX-2", BATCH_TIME);
        AssertionError sidError = assertThrows(AssertionError.class,
                () -> A03FlushDriver.assertWritePrefixConsistency(
                        "P13-prefix-sid", Arrays.asList(valid, otherSid), 0, 2));
        assertTrue(sidError.getMessage().contains("write SID must be identical"),
                sidError.getMessage());
        A03FlushDriver.WriteView otherTime = validWriteView(
                expectedParams, "FAKE-TX-1", "2027-01-01 00:00:00");
        AssertionError timeError = assertThrows(AssertionError.class,
                () -> A03FlushDriver.assertWritePrefixConsistency(
                        "P13-prefix-time", Arrays.asList(valid, otherTime), 0, 2));
        assertTrue(timeError.getMessage().contains("batchTime must be identical"),
                timeError.getMessage());
    }

    @Test
    @Timeout(30)
    void t01StagesUseSharedCumulativeAssertionAndControlledExpiryCommitsOnce() {
        String scenario = "t01-stages";
        String topic = "offline.a03." + scenario;
        OfflineRig rig = new OfflineRig(scenario, "TASK_OFF_20", 1, 10L, 1, 0L,
                A03TestMessages.t01Messages(topic));
        rig.open();
        A03FlushDriver driver = rig.driver;

        List<A03FlushDriver.BatchEvidence> stage0Batches =
                driver.accumulateTo("T01OFF-acc-0", 12L);
        assertEquals(2, stage0Batches.size(), "T01OFF stage0 must poll two valid messages");
        assertEquals(3, rig.broker.pollCount(), "T01OFF stage0 includes one initial empty poll");
        assertTrue(rig.sleeper.getSleeps().isEmpty());
        assertEquals(0, rig.store.writeCount());
        assertEquals(0, rig.committer.getCommitCallCount());
        A03ExpectedLedger.BatchPlan stage0 =
                driver.assertPendingStage("T01OFF-stage-0", 10L, 12L, 2, 0);
        assertEquals(Arrays.asList(10L, 11L), stage0.getOffsets());
        A03ExpectedLedger.ExpectedSnapshot stage0Snapshot = rig.store.currentSnapshot();
        assertEquals(10L, stage0Snapshot.getNextOffset());
        assertEquals(0, stage0Snapshot.totalStatRows());

        rig.advanceSeconds(59L);
        List<A03FlushDriver.BatchEvidence> stage59Batches =
                driver.accumulateTo("T01OFF-acc-59", 14L);
        assertEquals(2, stage59Batches.size(), "T01OFF 59s must poll two more valid messages");
        assertEquals(5, rig.broker.pollCount());
        rig.parser.assertCounts(4, 4, 0);
        driver.assertParserCounts("T01OFF-parser-59");
        assertTrue(rig.sleeper.getSleeps().isEmpty());
        assertEquals(0, rig.store.writeCount());
        assertEquals(0, rig.committer.getCommitCallCount());
        A03ExpectedLedger.BatchPlan stage59 =
                driver.assertPendingStage("T01OFF-stage-59", 10L, 14L, 4, 0);
        assertEquals(Arrays.asList(10L, 11L, 12L, 13L), stage59.getOffsets());
        assertEquals(14, stage59.getWrites().size());
        A03ExpectedLedger.ExpectedSnapshot stage59Snapshot = rig.store.currentSnapshot();
        assertEquals(10L, stage59Snapshot.getNextOffset());
        assertEquals(0, stage59Snapshot.totalStatRows());

        rig.advanceSeconds(1L);
        A03ExpectedLedger.BatchPlan expiry =
                driver.commitDueRound("T01OFF-expiry", false, false);
        assertEquals(10L, expiry.getOldOffset());
        assertEquals(15L, expiry.getNewOffset());
        assertEquals(Arrays.asList(10L, 11L, 12L, 13L, 14L), expiry.getOffsets());
        assertEquals(4, expiry.getValidCount());
        assertEquals(1, expiry.getInvalidCount());
        assertEquals(2L, expiry.getBatchSuccess());
        assertEquals(2L, expiry.getBatchError());
        assertEquals(14, expiry.getWrites().size());
        assertEquals(1, rig.committer.getCommitCallCount());
        assertEquals(KafkaStatsConsumerEngine.State.READY, rig.engine.getState());
        assertEquals(15L, rig.engine.getCurrentOffset());
        assertEquals(15L, rig.engine.getCommittedOffset());
        rig.parser.assertCounts(5, 4, 1);
        driver.assertParserCounts("T01OFF-parser-final");
        assertEquals(6, rig.broker.pollCount());
        assertTrue(rig.sleeper.getSleeps().isEmpty());
        assertEquals(1, rig.committer.getReadCallCount());
        A03ExpectedLedger.ExpectedSnapshot committed = rig.store.currentSnapshot();
        assertEquals(15L, committed.getNextOffset());
        assertEquals(13, committed.totalStatRows());
        assertEquals(2L, committed.getCumulativeSuccess());
        assertEquals(2L, committed.getCumulativeError());
        assertEquals(4L, committed.getCumulativeTotal());

        driver.idleTailExpiryRound("T01OFF-tail-idle");
        assertEquals(1, rig.committer.getCommitCallCount(),
                "T01OFF idle tail must not re-commit");
        assertEquals(6, rig.broker.pollCount(), "T01OFF idle tail must not poll");
        assertEquals(Collections.singletonList(POLL_TIMEOUT_MS), rig.sleeper.getSleeps());
        assertSnapshotEquals("T01OFF-tail-idle-snapshot", committed,
                rig.store.currentSnapshot());
    }

    @Test
    @Timeout(30)
    void t01ExpiryEmptyPollCommitsPrefixThenRemainingOffsetOnlyOnce() {
        String scenario = "t01-expiry-empty";
        String topic = "offline.a03." + scenario;
        OfflineRig rig = new OfflineRig(scenario, "TASK_OFF_21", 1, 10L, 0, 0L,
                A03TestMessages.t01Messages(topic));
        rig.open();
        A03FlushDriver driver = rig.driver;

        driver.accumulateTo("T01EMPTY-acc", 14L);
        assertEquals(4, rig.broker.pollCount());
        A03ExpectedLedger.BatchPlan stage =
                driver.assertPendingStage("T01EMPTY-stage", 10L, 14L, 4, 0);
        assertEquals(Arrays.asList(10L, 11L, 12L, 13L), stage.getOffsets());

        rig.advanceSeconds(FLUSH_INTERVAL_SECONDS);
        rig.broker.setSuppressAllPolls(true);
        A03ExpectedLedger.BatchPlan emptyExpiry =
                driver.commitDueRound("T01EMPTY-empty-expiry", false, false);
        assertEquals(10L, emptyExpiry.getOldOffset());
        assertEquals(14L, emptyExpiry.getNewOffset());
        assertEquals(Arrays.asList(10L, 11L, 12L, 13L), emptyExpiry.getOffsets());
        assertEquals(4, emptyExpiry.getValidCount());
        assertEquals(0, emptyExpiry.getInvalidCount());
        assertEquals(2L, emptyExpiry.getBatchSuccess());
        assertEquals(2L, emptyExpiry.getBatchError());
        assertTrue(emptyExpiry.isHasIncrements());
        assertEquals(14, emptyExpiry.getWrites().size());
        assertEquals(1, rig.committer.getCommitCallCount());
        assertEquals(KafkaStatsConsumerEngine.State.READY, rig.engine.getState());
        assertEquals(14L, rig.engine.getCurrentOffset());
        assertEquals(14L, rig.engine.getCommittedOffset());
        rig.parser.assertCounts(4, 4, 0);
        assertEquals(5, rig.broker.pollCount());
        assertTrue(rig.sleeper.getSleeps().isEmpty());
        assertEquals(1, rig.committer.getReadCallCount());
        A03ExpectedLedger.ExpectedSnapshot afterPrefix = rig.store.currentSnapshot();
        assertEquals(14L, afterPrefix.getNextOffset());
        assertEquals(13, afterPrefix.totalStatRows());
        assertEquals(2L, afterPrefix.getCumulativeSuccess());
        assertEquals(2L, afterPrefix.getCumulativeError());

        rig.broker.setSuppressAllPolls(false);
        rig.broker.setInitialEmptyPolls(2);
        assertEquals(14L, rig.engine.getCommittedOffset(),
                "T01EMPTY remaining stage must start at committed P+4");
        assertEquals(14L, rig.engine.getCurrentOffset(),
                "T01EMPTY remaining stage must start at in-memory P+4");
        rig.advanceSeconds(FLUSH_INTERVAL_SECONDS);
        // 前缀提交后先经历连续两次空 poll，才返回末条无效消息；
        // 空轮期间不重复写入、不重置计时，由有界驱动完成唯一剩余提交计划
        List<A03ExpectedLedger.BatchPlan> remainingPlans = driver.commitToTarget(
                "T01EMPTY-remaining-expiry", 15L,
                A03FlushDriver.DEFAULT_MAX_ROUNDS,
                A03FlushDriver.DEFAULT_MAX_ELAPSED_MILLIS, false);
        assertEquals(1, remainingPlans.size(),
                "T01EMPTY remaining stage must commit exactly one remaining plan");
        A03ExpectedLedger.BatchPlan remaining = remainingPlans.get(0);
        assertEquals(14L, remaining.getOldOffset());
        assertEquals(15L, remaining.getNewOffset());
        assertEquals(Collections.singletonList(14L), remaining.getOffsets());
        assertEquals(0, remaining.getValidCount());
        assertEquals(1, remaining.getInvalidCount());
        assertEquals(0L, remaining.getBatchSuccess());
        assertEquals(0L, remaining.getBatchError());
        assertFalse(remaining.isHasIncrements(),
                "T01EMPTY invalid-only remaining batch must not have increments");
        assertEquals(Collections.singletonList(A03ExpectedLedger.STMT_CAS),
                remaining.getExpectedStatementIds());
        assertEquals(1, remaining.getWrites().size());
        assertEquals(2, rig.committer.getCommitCallCount());
        assertEquals(KafkaStatsConsumerEngine.State.READY, rig.engine.getState());
        assertEquals(15L, rig.engine.getCurrentOffset());
        assertEquals(15L, rig.engine.getCommittedOffset());
        rig.parser.assertCounts(5, 4, 1);
        driver.assertParserCounts("T01EMPTY-parser-final");
        assertEquals(8, rig.broker.pollCount(),
                "T01EMPTY remaining stage must include two empty expiry polls plus one trailing message poll");
        assertEquals(15, rig.store.writeCount(),
                "T01EMPTY consecutive empty polls must not duplicate writes");
        assertTrue(rig.sleeper.getSleeps().isEmpty());
        assertEquals(1, rig.committer.getReadCallCount());
        A03ExpectedLedger.ExpectedSnapshot afterRemaining = rig.store.currentSnapshot();
        assertEquals(15L, afterRemaining.getNextOffset());
        assertEquals(13, afterRemaining.totalStatRows());
        assertEquals(2L, afterRemaining.getCumulativeSuccess());
        assertEquals(2L, afterRemaining.getCumulativeError());
        assertEquals(4L, afterRemaining.getCumulativeTotal());

        driver.idleTailExpiryRound("T01EMPTY-tail-idle");
        assertEquals(2, rig.committer.getCommitCallCount(),
                "T01EMPTY idle tail must not re-commit");
        assertEquals(8, rig.broker.pollCount(), "T01EMPTY idle tail must not poll");
        assertEquals(Collections.singletonList(POLL_TIMEOUT_MS), rig.sleeper.getSleeps());
        assertSnapshotEquals("T01EMPTY-tail-idle-snapshot", afterRemaining,
                rig.store.currentSnapshot());
    }

    @Test
    @Timeout(30)
    void t01ExpiryRemainingPersistentEmptyPollsFailAtBound() {
        String scenario = "t01-expiry-bound";
        String topic = "offline.a03." + scenario;
        OfflineRig rig = new OfflineRig(scenario, "TASK_OFF_24", 1, 10L, 0, 0L,
                A03TestMessages.t01Messages(topic));
        rig.open();
        A03FlushDriver driver = rig.driver;

        driver.accumulateTo("T01BOUND-acc", 14L);
        rig.advanceSeconds(FLUSH_INTERVAL_SECONDS);
        rig.broker.setSuppressAllPolls(true);
        A03ExpectedLedger.BatchPlan prefix =
                driver.commitDueRound("T01BOUND-empty-expiry", false, false);
        assertEquals(10L, prefix.getOldOffset());
        assertEquals(14L, prefix.getNewOffset());
        assertEquals(1, rig.committer.getCommitCallCount());
        A03ExpectedLedger.ExpectedSnapshot afterPrefix = rig.store.currentSnapshot();
        int writesAfterPrefix = rig.store.writeCount();
        int pollsAfterPrefix = rig.broker.pollCount();

        rig.advanceSeconds(FLUSH_INTERVAL_SECONDS);
        AssertionError failure = assertThrows(AssertionError.class,
                () -> driver.commitToTarget("T01BOUND-remaining-empty", 15L, 3, 10_000L,
                        false));
        assertTrue(failure.getMessage().contains("exceeded maxRounds=3"),
                failure.getMessage());
        assertTrue(failure.getMessage().contains("target=15"), failure.getMessage());
        assertTrue(failure.getMessage().contains("P=14"), failure.getMessage());
        assertTrue(failure.getMessage().contains("Q=14"), failure.getMessage());
        assertEquals(pollsAfterPrefix + 3, rig.broker.pollCount(),
                "T01BOUND must poll once per bounded idle round and then stop");
        assertEquals(1, rig.committer.getCommitCallCount(),
                "T01BOUND persistent empty polls must not commit");
        assertEquals(writesAfterPrefix, rig.store.writeCount(),
                "T01BOUND persistent empty polls must not write");
        assertEquals(14L, rig.engine.getCommittedOffset());
        assertEquals(14L, rig.engine.getCurrentOffset());
        assertEquals(KafkaStatsConsumerEngine.State.READY, rig.engine.getState());
        assertTrue(rig.sleeper.getSleeps().isEmpty());
        assertSnapshotEquals("T01BOUND-snapshot", afterPrefix,
                rig.store.currentSnapshot());
    }

    @Test
    @Timeout(30)
    void t01SameSidSnapshotsContinueToIdleTailWithoutDuplicateCommit() {
        String scenario = "t01-sid-reuse";
        String topic = "offline.a03." + scenario;
        OfflineRig rig = new OfflineRig(scenario, "TASK_OFF_28", 1, 10L, 1, 0L,
                A03TestMessages.t01Messages(topic));
        rig.port.forcedSnapshotSid = REUSED_SID;
        rig.store.forcedTransactionSid = REUSED_SID;
        rig.open();
        A03FlushDriver driver = rig.driver;

        driver.accumulateTo("T01SID-acc-0", 12L);
        rig.advanceSeconds(59L);
        driver.accumulateTo("T01SID-acc-59", 14L);
        rig.advanceSeconds(1L);
        A03ExpectedLedger.BatchPlan expiry =
                driver.commitDueRound("T01SID-expiry", false, false);
        assertEquals(10L, expiry.getOldOffset());
        assertEquals(15L, expiry.getNewOffset());
        assertEquals(Arrays.asList(10L, 11L, 12L, 13L, 14L), expiry.getOffsets());
        assertEquals(4, expiry.getValidCount());
        assertEquals(1, expiry.getInvalidCount());
        assertEquals(14, expiry.getWrites().size());
        assertEquals(1, rig.committer.getCommitCallCount());
        assertEquals(KafkaStatsConsumerEngine.State.READY, rig.engine.getState());
        assertEquals(15L, rig.engine.getCurrentOffset());
        assertEquals(15L, rig.engine.getCommittedOffset());
        A03ExpectedLedger.ExpectedSnapshot committed = rig.store.currentSnapshot();
        assertEquals(15L, committed.getNextOffset());
        assertEquals(13, committed.totalStatRows());
        assertEquals(2L, committed.getCumulativeSuccess());
        assertEquals(2L, committed.getCumulativeError());
        assertEquals(4L, committed.getCumulativeTotal());
        List<A03FlushDriver.WriteView> writes = rig.store.getWrites();
        assertEquals(14, writes.size());
        for (A03FlushDriver.WriteView write : writes) {
            assertEquals(REUSED_SID, write.getConnectionSid());
        }
        String evidence = rig.evidence.toString();
        int firstSidAt = evidence.indexOf("sid=" + REUSED_SID);
        assertTrue(firstSidAt >= 0, evidence);
        assertTrue(evidence.indexOf("sid=" + REUSED_SID, firstSidAt + 1) >= 0,
                "reused SID must appear in multiple snapshot diagnostics");

        int pollsBeforeIdle = rig.broker.pollCount();
        driver.idleTailExpiryRound("T01SID-tail-idle");
        assertEquals(1, rig.committer.getCommitCallCount(),
                "same-SID snapshots must not cause duplicate commit");
        assertEquals(14, rig.store.writeCount(), "idle tail must not write");
        assertEquals(pollsBeforeIdle, rig.broker.pollCount(), "idle tail must not poll");
        assertEquals(KafkaStatsConsumerEngine.State.WAITING_END, rig.engine.getState());
        assertEquals(Collections.singletonList(POLL_TIMEOUT_MS), rig.sleeper.getSleeps());
        assertSnapshotEquals("T01SID-tail-snapshot", committed,
                rig.store.currentSnapshot());
    }

    @Test
    @Timeout(30)
    void followUpCommitAllowsFirstEmptyExpiryPollThenCommitsOnce() {
        OfflineRig rig = new OfflineRig("fu-first-empty", "TASK_OFF_22", 3, 10L, 0, 0L);
        rig.open();
        A03FlushDriver driver = rig.driver;

        rig.advanceSeconds(FLUSH_INTERVAL_SECONDS);
        A03ExpectedLedger.BatchPlan initial =
                driver.commitDueRound("FUEMPTY-initial", false, false);
        assertEquals(10L, initial.getOldOffset());
        assertEquals(13L, initial.getNewOffset());
        assertEquals(2, initial.getValidCount());
        assertEquals(1, initial.getInvalidCount());
        assertEquals(8, initial.getWrites().size());
        assertEquals(1, rig.committer.getCommitCallCount());
        assertEquals(KafkaStatsConsumerEngine.State.READY, rig.engine.getState());
        assertEquals(13L, rig.engine.getCommittedOffset());
        rig.parser.assertCounts(3, 2, 1);
        assertEquals(1, rig.broker.pollCount());
        assertTrue(rig.sleeper.getSleeps().isEmpty());

        rig.addMessage(13L, A03TestMessages.fuMessage(rig.topic, 900101L));
        rig.broker.setInitialEmptyPolls(1);
        rig.advanceSeconds(FLUSH_INTERVAL_SECONDS);
        List<A03ExpectedLedger.BatchPlan> plans =
                driver.commitToTarget("FUEMPTY-after-fu", 14L, 5, 10_000L, false);
        assertEquals(1, plans.size(), "FUEMPTY follow-up must commit exactly once");
        A03ExpectedLedger.BatchPlan fuPlan = plans.get(0);
        assertEquals(13L, fuPlan.getOldOffset());
        assertEquals(14L, fuPlan.getNewOffset());
        assertEquals(Collections.singletonList(13L), fuPlan.getOffsets());
        assertEquals(1, fuPlan.getValidCount());
        assertEquals(0, fuPlan.getInvalidCount());
        assertEquals(1L, fuPlan.getBatchSuccess());
        assertEquals(0L, fuPlan.getBatchError());
        assertEquals(8, fuPlan.getWrites().size());
        assertEquals(2, rig.committer.getCommitCallCount());
        assertEquals(KafkaStatsConsumerEngine.State.READY, rig.engine.getState());
        assertEquals(14L, rig.engine.getCurrentOffset());
        assertEquals(14L, rig.engine.getCommittedOffset());
        rig.parser.assertCounts(4, 3, 1);
        driver.assertParserCounts("FUEMPTY-parser-final");
        assertEquals(3, rig.broker.pollCount(),
                "FUEMPTY follow-up includes one empty expiry poll plus one data poll");
        assertTrue(rig.sleeper.getSleeps().isEmpty());
        A03ExpectedLedger.ExpectedSnapshot snapshot = rig.store.currentSnapshot();
        assertEquals(14L, snapshot.getNextOffset());
        assertEquals(12, snapshot.totalStatRows());
        assertEquals(2L, snapshot.getCumulativeSuccess());
        assertEquals(1L, snapshot.getCumulativeError());
        assertEquals(3L, snapshot.getCumulativeTotal());
    }

    @Test
    @Timeout(30)
    void frozenAccumulateTailCommitSettlesWaitingEndAndResetsTimer() {
        OfflineRig rig = new OfflineRig("tail-timer-reset", "TASK_OFF_23", 3, 10L, 0, 0L);
        rig.open();
        A03FlushDriver driver = rig.driver;

        List<A03FlushDriver.BatchEvidence> batches =
                driver.accumulateTo("TAIL-acc", 13L);
        assertEquals(1, batches.size());
        assertTrue(rig.sleeper.getSleeps().isEmpty());
        assertEquals(0, rig.committer.getCommitCallCount());
        A03ExpectedLedger.BatchPlan stage =
                driver.assertPendingStage("TAIL-stage", 10L, 13L, 2, 1);
        assertEquals(8, stage.getWrites().size());

        rig.advanceSeconds(FLUSH_INTERVAL_SECONDS);
        A03ExpectedLedger.BatchPlan tail =
                driver.commitDueRound("TAIL-expiry", false, false);
        assertEquals(10L, tail.getOldOffset());
        assertEquals(13L, tail.getNewOffset());
        assertEquals(2, tail.getValidCount());
        assertEquals(1, tail.getInvalidCount());
        assertEquals(8, tail.getWrites().size());
        assertEquals(1, rig.committer.getCommitCallCount());
        assertEquals(KafkaStatsConsumerEngine.State.WAITING_END, rig.engine.getState());
        assertEquals(Collections.singletonList(POLL_TIMEOUT_MS), rig.sleeper.getSleeps());
        assertEquals(1, rig.broker.pollCount(), "tail expiry commit must not poll");
        A03ExpectedLedger.ExpectedSnapshot tailSnapshot = rig.store.currentSnapshot();
        assertEquals(13L, tailSnapshot.getNextOffset());
        assertEquals(7, tailSnapshot.totalStatRows());

        rig.addMessage(13L, A03TestMessages.fuMessage(rig.topic, 900102L));
        rig.advanceSeconds(1L);
        List<A03FlushDriver.BatchEvidence> fuBatches =
                driver.accumulateTo("TAIL-fu-acc", 14L);
        assertEquals(1, fuBatches.size());
        assertEquals(1, rig.committer.getCommitCallCount(),
                "FU poll one second after reset timer must not commit");
        assertSnapshotEquals("TAIL-fu-no-commit-snapshot", tailSnapshot,
                rig.store.currentSnapshot());
        assertEquals(Collections.singletonList(POLL_TIMEOUT_MS), rig.sleeper.getSleeps());
        A03ExpectedLedger.BatchPlan fuStage =
                driver.assertPendingStage("TAIL-fu-stage", 13L, 14L, 1, 0);
        assertEquals(8, fuStage.getWrites().size());
        assertEquals(2, rig.broker.pollCount());

        rig.advanceSeconds(59L);
        A03ExpectedLedger.BatchPlan fuTail =
                driver.commitDueRound("TAIL-fu-expiry", false, false);
        assertEquals(13L, fuTail.getOldOffset());
        assertEquals(14L, fuTail.getNewOffset());
        assertEquals(Collections.singletonList(13L), fuTail.getOffsets());
        assertEquals(1, fuTail.getValidCount());
        assertEquals(0, fuTail.getInvalidCount());
        assertEquals(8, fuTail.getWrites().size());
        assertEquals(2, rig.committer.getCommitCallCount());
        assertEquals(KafkaStatsConsumerEngine.State.WAITING_END, rig.engine.getState());
        assertEquals(Arrays.asList(POLL_TIMEOUT_MS, POLL_TIMEOUT_MS),
                rig.sleeper.getSleeps());
        assertEquals(2, rig.broker.pollCount(), "FU tail expiry commit must not poll");
        rig.parser.assertCounts(4, 3, 1);
        driver.assertParserCounts("TAIL-parser-final");
        A03ExpectedLedger.ExpectedSnapshot finalSnapshot = rig.store.currentSnapshot();
        assertEquals(14L, finalSnapshot.getNextOffset());
        assertEquals(12, finalSnapshot.totalStatRows());
        assertEquals(2L, finalSnapshot.getCumulativeSuccess());
        assertEquals(1L, finalSnapshot.getCumulativeError());
        assertEquals(3L, finalSnapshot.getCumulativeTotal());
    }

    private static Map<String, Object> withBatchTime(Map<String, Object> params) {
        Map<String, Object> copy = new LinkedHashMap<>(params);
        copy.put("batchTime", BATCH_TIME);
        return copy;
    }

    private static A03FlushDriver.WriteView validWriteView(Map<String, Object> expectedParams,
                                                         String sid, String batchTime) {
        String user = A03IndependentSnapshotVerifier.EXPECTED_USER;
        Map<String, Object> params = new LinkedHashMap<>(expectedParams);
        params.put("batchTime", batchTime);
        return new A03FlushDriver.WriteView(A03ExpectedLedger.STMT_CAS, params, 1, true,
                sid, user, user, user);
    }

    private static void assertWriteAssertionFails(String label,
                                                  A03FlushDriver.WriteView view,
                                                  A03ExpectedLedger.WriteExpectation expected,
                                                  String fragment) {
        AssertionError error = assertThrows(AssertionError.class,
                () -> A03FlushDriver.assertWriteMatchesExpected(label, view, expected));
        assertTrue(error.getMessage().contains(fragment),
                label + ": expected fragment '" + fragment + "' in: " + error.getMessage());
    }

    private static List<String> statementIds(List<A03FlushDriver.WriteView> writes) {
        List<String> ids = new ArrayList<>();
        for (A03FlushDriver.WriteView write : writes) {
            ids.add(write.getStatementId());
        }
        return ids;
    }

    private static int countCommitFailures(A03CommitBoundaryCommitter committer) {
        int count = 0;
        for (A03CommitBoundaryCommitter.CallRecord call : committer.getCalls()) {
            if (A03CommitBoundaryCommitter.KIND_COMMIT.equals(call.getKind())
                    && call.isFailed()) {
                count++;
            }
        }
        return count;
    }

    private static void assertSnapshotEquals(String label,
                                             A03ExpectedLedger.ExpectedSnapshot expected,
                                             A03ExpectedLedger.ExpectedSnapshot actual) {
        if (expected == null || actual == null) {
            throw new AssertionError(label + ": snapshot or expected is null");
        }
        assertEquals(expected.getTaskCode(), actual.getTaskCode(),
                label + ": taskCode mismatch");
        if (expected.getNextOffset() != actual.getNextOffset()) {
            throw new AssertionError(label + ": nextOffset mismatch: expected="
                    + expected.getNextOffset() + ", actual=" + actual.getNextOffset());
        }
        if (expected.isCumulativePresent() != actual.isCumulativePresent()) {
            throw new AssertionError(label + ": cumulative presence mismatch: expected="
                    + expected.isCumulativePresent() + ", actual="
                    + actual.isCumulativePresent());
        }
        if (expected.getCumulativeSuccess() != actual.getCumulativeSuccess()
                || expected.getCumulativeError() != actual.getCumulativeError()) {
            throw new AssertionError(label + ": cumulative success mismatch: expected=("
                    + expected.getCumulativeSuccess() + ","
                    + expected.getCumulativeError() + ","
                    + expected.getCumulativeTotal() + "), actual=("
                    + actual.getCumulativeSuccess() + ","
                    + actual.getCumulativeError() + ","
                    + actual.getCumulativeTotal() + ")");
        }
        assertLongMapEquals(label, "daily", expected.getDaily(), actual.getDaily());
        assertEquals(expected.getHourlyTotals(), actual.getHourlyTotals(),
                label + ": hourly totals mismatch");
        assertLongMapEquals(label, "dimCumulative",
                expected.getDimCumulative(), actual.getDimCumulative());
        assertLongMapEquals(label, "dimDaily",
                expected.getDimDaily(), actual.getDimDaily());
        if (expected.totalStatRows() != actual.totalStatRows()) {
            throw new AssertionError(label + ": total stat rows mismatch: expected="
                    + expected.totalStatRows() + ", actual=" + actual.totalStatRows());
        }
    }

    private static <K> void assertLongMapEquals(String label, String what,
                                                Map<K, long[]> expected,
                                                Map<K, long[]> actual) {
        if (!expected.keySet().equals(actual.keySet())) {
            throw new AssertionError(label + ": " + what + " keys mismatch: expected="
                    + expected.keySet() + ", actual=" + actual.keySet());
        }
        for (K key : expected.keySet()) {
            long[] e = expected.get(key);
            long[] a = actual.get(key);
            if (e[0] != a[0] || e[1] != a[1]) {
                throw new AssertionError(label + ": " + what + " counts mismatch for "
                        + key + ": expected=(" + e[0] + "," + e[1] + "), actual=("
                        + a[0] + "," + a[1] + ")");
            }
        }
    }

    private static final class OfflineRig {
        private final String scenario;
        private final String taskCode;
        private final String topic;
        private final int batchSize;
        private final long baselineOffset;
        private final long wallStepMillisPerProcess;
        private final A03ExpectedLedger ledger;
        private final FakeBroker broker;
        private final FakeStore store;
        private final A03CommitBoundaryCommitter committer;
        private final A03CountingParser parser;
        private final RecordingSleeper sleeper;
        private final FakeMonotonicClock monotonicClock;
        private final FakeWallClock wallClock;
        private final KafkaStatsConsumerEngine engine;
        private final OfflinePort port;
        private final A03FlushDriver driver;
        private final StringBuilder evidence = new StringBuilder();

        private OfflineRig(String scenario, String taskCode, int batchSize,
                           long baselineOffset, int initialEmptyPolls,
                           long wallStepMillisPerProcess) {
            this(scenario, taskCode, batchSize, baselineOffset, initialEmptyPolls,
                    wallStepMillisPerProcess,
                    A03TestMessages.compactMessages(topicFor(scenario),
                            900001L, 900002L, 900003L));
        }

        private static String topicFor(String scenario) {
            return "offline.a03." + scenario;
        }

        private OfflineRig(String scenario, String taskCode, int batchSize,
                           long baselineOffset, int initialEmptyPolls,
                           long wallStepMillisPerProcess,
                           List<A03TestMessages.Message> seedMessages) {
            if (seedMessages == null || seedMessages.isEmpty()) {
                throw new IllegalArgumentException("seedMessages is empty");
            }
            this.scenario = scenario;
            this.taskCode = taskCode;
            this.topic = topicFor(scenario);
            this.batchSize = batchSize;
            this.baselineOffset = baselineOffset;
            this.wallStepMillisPerProcess = wallStepMillisPerProcess;
            this.ledger = new A03ExpectedLedger(taskCode, topic);
            ledger.setBaselineOffset(baselineOffset);
            this.broker = new FakeBroker(topic, baselineOffset, batchSize);
            broker.setInitialEmptyPolls(initialEmptyPolls);
            for (int i = 0; i < seedMessages.size(); i++) {
                A03TestMessages.Message message = seedMessages.get(i);
                if (!topic.equals(message.getTopic())) {
                    throw new IllegalArgumentException(
                            "seed message topic mismatch: " + message.getTopic());
                }
                ledger.registerMessage(baselineOffset + i, message);
                broker.addMessage(baselineOffset + i, message);
            }
            this.store = new FakeStore(taskCode, baselineOffset);
            this.committer = new A03CommitBoundaryCommitter(store);
            this.parser = new A03CountingParser(new ObjectMapper());
            this.sleeper = new RecordingSleeper();
            this.monotonicClock = new FakeMonotonicClock();
            this.wallClock = new FakeWallClock();
            KafkaStatsProperties properties = new KafkaStatsProperties();
            properties.setClientId("A03OFFLINE-" + scenario);
            properties.setPollTimeoutMs(POLL_TIMEOUT_MS);
            properties.setAlarmIntervalSeconds(60L);
            properties.setRetryBackoffMs(RETRY_BACKOFF_MS);
            Map<String, Object> clientProperties = new LinkedHashMap<>();
            clientProperties.put("bootstrap.servers", "offline:9092");
            clientProperties.put(ConsumerConfig.ALLOW_AUTO_CREATE_TOPICS_CONFIG, Boolean.FALSE);
            KafkaConsumerFactory factory = new OfflineConsumerFactory(broker, batchSize);
            this.engine = new KafkaStatsConsumerEngine(taskCode, topic, batchSize,
                    FLUSH_INTERVAL_SECONDS, clientProperties, properties, factory, committer,
                    parser, new KafkaBatchAggregator(), Clock.systemUTC(), monotonicClock,
                    sleeper);
            this.port = new OfflinePort(this);
            this.driver = new A03FlushDriver(port, ledger);
        }

        private OfflineRig open() {
            engine.open();
            assertEquals(baselineOffset, engine.getCommittedOffset(),
                    scenario + ": open committed offset mismatch");
            assertEquals(baselineOffset, engine.getCurrentOffset(),
                    scenario + ": open current offset mismatch");
            return this;
        }

        private void addMessage(long offset, A03TestMessages.Message message) {
            ledger.registerMessage(offset, message);
            broker.addMessage(offset, message);
        }

        private void advanceSeconds(long seconds) {
            monotonicClock.advanceSeconds(seconds);
        }

        private void processOnce() {
            try {
                engine.processOnce();
            } finally {
                if (wallStepMillisPerProcess > 0) {
                    wallClock.advanceMillis(wallStepMillisPerProcess);
                }
            }
        }
    }

    private static final class OfflinePort implements A03FlushDriver.Port {
        private final OfflineRig rig;
        private int snapshotSequence;
        String forcedSnapshotSid;

        private OfflinePort(OfflineRig rig) {
            this.rig = rig;
        }

        @Override
        public String scenario() {
            return rig.scenario;
        }

        @Override
        public String topic() {
            return rig.topic;
        }

        @Override
        public int batchSize() {
            return rig.batchSize;
        }

        @Override
        public void processOnce() {
            rig.processOnce();
        }

        @Override
        public long engineP() {
            return rig.engine.getCommittedOffset();
        }

        @Override
        public long engineQ() {
            return rig.engine.getCurrentOffset();
        }

        @Override
        public KafkaStatsConsumerEngine.State state() {
            return rig.engine.getState();
        }

        @Override
        public int pollCount() {
            return rig.broker.pollCount();
        }

        @Override
        public List<A03FlushDriver.PollView> pollsSince(int pollsBefore) {
            return rig.broker.pollsSince(pollsBefore);
        }

        @Override
        public List<A03FlushDriver.PollView> allPollEvents() {
            return rig.broker.allPolls();
        }

        @Override
        public int parseTotal() {
            return rig.parser.getTotalCalls();
        }

        @Override
        public int parseValid() {
            return rig.parser.getValidCalls();
        }

        @Override
        public int parseInvalid() {
            return rig.parser.getInvalidCalls();
        }

        @Override
        public int writeCount() {
            return rig.store.writeCount();
        }

        @Override
        public List<A03FlushDriver.WriteView> writesSince(int writesBefore) {
            return rig.store.writesSince(writesBefore);
        }

        @Override
        public List<Long> sleeps() {
            return rig.sleeper.getSleeps();
        }

        @Override
        public long clockNanos() {
            return rig.monotonicClock.nanoTime();
        }

        @Override
        public long wallNanos() {
            return rig.wallClock.nanoTime();
        }

        @Override
        public void advanceSeconds(long seconds) {
            rig.advanceSeconds(seconds);
        }

        @Override
        public String verifyPersisted(String label,
                                      A03ExpectedLedger.ExpectedSnapshot expected) {
            A03ExpectedLedger.ExpectedSnapshot actual = rig.store.currentSnapshot();
            assertSnapshotEquals(label, expected, actual);
            String sid = forcedSnapshotSid != null
                    ? forcedSnapshotSid
                    : "FAKE-SNAP-" + (++snapshotSequence);
            rig.evidence.append(label).append(" nextOffset=").append(actual.getNextOffset())
                    .append(" rows=").append(actual.totalStatRows())
                    .append(" sid=").append(sid).append('\n');
            return sid;
        }

        @Override
        public A03CommitBoundaryCommitter committer() {
            return rig.committer;
        }

        @Override
        public void appendEvidence(String line) {
            rig.evidence.append(line).append('\n');
        }

        @Override
        public long pollTimeoutMs() {
            return POLL_TIMEOUT_MS;
        }

        @Override
        public long retryBackoffMs() {
            return RETRY_BACKOFF_MS;
        }

        @Override
        public long flushIntervalSeconds() {
            return FLUSH_INTERVAL_SECONDS;
        }
    }

    private enum FaultWrapper {
        NONE,
        MYBATIS_SYSTEM,
        MULTI_LAYER
    }

    private static final class InjectedFaultException extends RuntimeException {
        private InjectedFaultException(String message) {
            super(message);
        }
    }

    private static final class ThrowingCommitter implements KafkaStatsBatchCommitter {
        private final Throwable failure;

        private ThrowingCommitter(Throwable failure) {
            this.failure = failure;
        }

        @Override
        public Long readNextOffset(String taskCode, String topic, int partition) {
            return 0L;
        }

        @Override
        public long initializeOffset(String taskCode, String topic, int partition,
                                     long beginningOffset) {
            return beginningOffset;
        }

        @Override
        public void commitBatch(String taskCode, String topic, int partition,
                                long expectedOldOffset, long newOffset,
                                KafkaBatchAggregationResult result) {
            if (failure instanceof RuntimeException) {
                throw (RuntimeException) failure;
            }
            if (failure instanceof Error) {
                throw (Error) failure;
            }
            throw new IllegalStateException("unexpected checked failure");
        }
    }

    private static final class FakeStore implements KafkaStatsBatchCommitter {
        private final String taskCode;
        private final List<A03FlushDriver.WriteView> writes = new ArrayList<>();
        private long committedOffset;
        private boolean cumulativePresent;
        private long cumulativeSuccess;
        private long cumulativeError;
        private final Map<LocalDate, long[]> daily = new TreeMap<>();
        private final Map<LocalDateTime, Long> hourlyTotals = new TreeMap<>();
        private final Map<String, long[]> dimCumulative = new TreeMap<>();
        private final Map<String, long[]> dimDaily = new TreeMap<>();
        private int txSequence;
        private int txOrdinal;
        private int emittedThisTx;
        int failAfterWrites = -1;
        FaultWrapper faultWrapper = FaultWrapper.NONE;
        int skipEmitOrdinal = -1;
        int duplicateEmitOrdinal = -1;
        boolean doubleApplyIncrements;
        boolean noPersistCommit;
        String forcedTransactionSid;
        long committedOffsetDelta;
        boolean leaveResidueOnInjectedFailure;

        private FakeStore(String taskCode, long baselineOffset) {
            this.taskCode = taskCode;
            this.committedOffset = baselineOffset;
        }

        @Override
        public synchronized Long readNextOffset(String taskCode, String topic, int partition) {
            if (!this.taskCode.equals(taskCode)) {
                throw new AssertionError("offline store taskCode mismatch: " + taskCode);
            }
            return committedOffset;
        }

        @Override
        public synchronized long initializeOffset(String taskCode, String topic, int partition,
                                                  long beginningOffset) {
            throw new AssertionError("offline store must not initialize offset");
        }

        @Override
        public synchronized void commitBatch(String taskCode, String topic, int partition,
                                             long expectedOldOffset, long newOffset,
                                             KafkaBatchAggregationResult result) {
            if (!this.taskCode.equals(taskCode)) {
                throw new AssertionError("offline store taskCode mismatch: " + taskCode);
            }
            if (noPersistCommit) {
                return;
            }
            if (expectedOldOffset != committedOffset) {
                throw new IllegalStateException("offline CAS conflict: expected="
                        + expectedOldOffset + ", actual=" + committedOffset);
            }
            String txSid = forcedTransactionSid != null
                    ? forcedTransactionSid
                    : "FAKE-TX-" + (++txSequence);
            txOrdinal = 0;
            emittedThisTx = 0;
            Map<String, Object> casParams = new LinkedHashMap<>();
            casParams.put("taskCode", taskCode);
            casParams.put("topic", topic);
            casParams.put("partition", 0L);
            casParams.put("oldOffset", expectedOldOffset);
            casParams.put("newOffset", newOffset);
            casParams.put("batchTime", BATCH_TIME);
            try {
                emit(txSid, A03ExpectedLedger.STMT_CAS, casParams);
                if (result != null && result.hasIncrements()) {
                    emitMerges(taskCode, result, txSid);
                    applyIncrements(result);
                }
            } catch (RuntimeException ex) {
                if (leaveResidueOnInjectedFailure && result != null && result.hasIncrements()) {
                    applyIncrements(result);
                }
                throw ex;
            }
            committedOffset = newOffset + committedOffsetDelta;
        }

        private void emitMerges(String taskCode, KafkaBatchAggregationResult result,
                                String txSid) {
            for (String key : new TreeSet<>(result.getCumulativeIncrements().keySet())) {
                KafkaBatchAggregationResult.Increment inc =
                        result.getCumulativeIncrements().get(key);
                if (inc.getSuccess() <= 0 && inc.getError() <= 0) {
                    continue;
                }
                Map<String, Object> params = baseParams(taskCode);
                params.put("successInc", inc.getSuccess());
                params.put("errorInc", inc.getError());
                emit(txSid, A03ExpectedLedger.STMT_CUMULATIVE, params);
            }
            for (String key : new TreeSet<>(result.getDailyIncrements().keySet())) {
                KafkaBatchAggregationResult.Increment inc =
                        result.getDailyIncrements().get(key);
                if (inc.getSuccess() <= 0 && inc.getError() <= 0) {
                    continue;
                }
                String[] parts = key.split("\\|", -1);
                if (parts.length != 2) {
                    throw new IllegalStateException("invalid daily key: " + key);
                }
                Map<String, Object> params = baseParams(taskCode);
                params.put("statDate", parts[1]);
                params.put("successInc", inc.getSuccess());
                params.put("errorInc", inc.getError());
                emit(txSid, A03ExpectedLedger.STMT_DAILY, params);
            }
            for (String key : new TreeSet<>(result.getHourlyIncrements().keySet())) {
                KafkaBatchAggregationResult.Increment inc =
                        result.getHourlyIncrements().get(key);
                long increment = Math.addExact(inc.getSuccess(), inc.getError());
                if (increment <= 0) {
                    continue;
                }
                String[] parts = key.split("\\|", -1);
                if (parts.length != 2) {
                    throw new IllegalStateException("invalid hourly key: " + key);
                }
                LocalDateTime hour = LocalDateTime.parse(parts[1], HOUR_KEY_FORMAT);
                Map<String, Object> params = baseParams(taskCode);
                params.put("statHour", hour.format(STAT_HOUR_FORMAT));
                params.put("increment", increment);
                emit(txSid, A03ExpectedLedger.STMT_HOURLY, params);
            }
            for (String key : new TreeSet<>(result.getDimCumulativeIncrements().keySet())) {
                KafkaBatchAggregationResult.Increment inc =
                        result.getDimCumulativeIncrements().get(key);
                if (inc.getSuccess() <= 0 && inc.getError() <= 0) {
                    continue;
                }
                String[] parts = key.split("\\|", -1);
                if (parts.length != 3) {
                    throw new IllegalStateException("invalid dim cumulative key: " + key);
                }
                Map<String, Object> params = baseParams(taskCode);
                params.put("dimType", parts[1]);
                params.put("dimValue", parts[2]);
                params.put("successInc", inc.getSuccess());
                params.put("errorInc", inc.getError());
                emit(txSid, A03ExpectedLedger.STMT_DIM_CUMULATIVE, params);
            }
            for (String key : new TreeSet<>(result.getDimDailyIncrements().keySet())) {
                KafkaBatchAggregationResult.Increment inc =
                        result.getDimDailyIncrements().get(key);
                if (inc.getSuccess() <= 0 && inc.getError() <= 0) {
                    continue;
                }
                String[] parts = key.split("\\|", -1);
                if (parts.length != 4) {
                    throw new IllegalStateException("invalid dim daily key: " + key);
                }
                Map<String, Object> params = baseParams(taskCode);
                params.put("dimType", parts[1]);
                params.put("dimValue", parts[2]);
                params.put("statDate", parts[3]);
                params.put("successInc", inc.getSuccess());
                params.put("errorInc", inc.getError());
                emit(txSid, A03ExpectedLedger.STMT_DIM_DAILY, params);
            }
        }

        private static Map<String, Object> baseParams(String taskCode) {
            Map<String, Object> params = new LinkedHashMap<>();
            params.put("taskCode", taskCode);
            params.put("batchTime", BATCH_TIME);
            return params;
        }

        private void emit(String txSid, String statementId, Map<String, Object> params) {
            txOrdinal++;
            if (skipEmitOrdinal == txOrdinal) {
                return;
            }
            addEvent(txSid, statementId, params);
            if (duplicateEmitOrdinal == txOrdinal) {
                addEvent(txSid, statementId, params);
            }
        }

        private void addEvent(String txSid, String statementId, Map<String, Object> params) {
            String user = A03IndependentSnapshotVerifier.EXPECTED_USER;
            writes.add(new A03FlushDriver.WriteView(statementId, params, 1, true, txSid,
                    user, user, user));
            emittedThisTx++;
            if (failAfterWrites >= 0 && emittedThisTx >= failAfterWrites) {
                A03MyBatisFaultInterceptor.InjectedFaultException injected =
                        new A03MyBatisFaultInterceptor.InjectedFaultException(
                                "offline injected fault after write " + emittedThisTx);
                throw wrapFault(injected);
            }
        }

        private RuntimeException wrapFault(
                A03MyBatisFaultInterceptor.InjectedFaultException injected) {
            switch (faultWrapper) {
                case MYBATIS_SYSTEM:
                    return new MyBatisSystemException(injected);
                case MULTI_LAYER:
                    return new MyBatisSystemException(new PersistenceException(
                            "offline persistence wrapper",
                            new IllegalStateException("offline wrapper layer", injected)));
                case NONE:
                default:
                    return injected;
            }
        }

        private void applyIncrements(KafkaBatchAggregationResult result) {
            long factor = doubleApplyIncrements ? 2L : 1L;
            for (KafkaBatchAggregationResult.Increment inc
                    : result.getCumulativeIncrements().values()) {
                long success = inc.getSuccess() * factor;
                long error = inc.getError() * factor;
                if (success > 0 || error > 0) {
                    cumulativePresent = true;
                    cumulativeSuccess += success;
                    cumulativeError += error;
                }
            }
            for (Map.Entry<String, KafkaBatchAggregationResult.Increment> entry
                    : result.getDailyIncrements().entrySet()) {
                String[] parts = entry.getKey().split("\\|", -1);
                if (parts.length != 2) {
                    throw new IllegalStateException("invalid daily key: " + entry.getKey());
                }
                long success = entry.getValue().getSuccess() * factor;
                long error = entry.getValue().getError() * factor;
                if (success > 0 || error > 0) {
                    addLongArray(daily, LocalDate.parse(parts[1]), success, error);
                }
            }
            for (Map.Entry<String, KafkaBatchAggregationResult.Increment> entry
                    : result.getHourlyIncrements().entrySet()) {
                String[] parts = entry.getKey().split("\\|", -1);
                if (parts.length != 2) {
                    throw new IllegalStateException("invalid hourly key: " + entry.getKey());
                }
                long total = Math.addExact(entry.getValue().getSuccess(),
                        entry.getValue().getError()) * factor;
                if (total > 0) {
                    LocalDateTime hour = LocalDateTime.parse(parts[1], HOUR_KEY_FORMAT);
                    Long current = hourlyTotals.get(hour);
                    hourlyTotals.put(hour, current == null ? total : current + total);
                }
            }
            for (Map.Entry<String, KafkaBatchAggregationResult.Increment> entry
                    : result.getDimCumulativeIncrements().entrySet()) {
                String[] parts = entry.getKey().split("\\|", -1);
                if (parts.length != 3) {
                    throw new IllegalStateException("invalid dim cumulative key: "
                            + entry.getKey());
                }
                long success = entry.getValue().getSuccess() * factor;
                long error = entry.getValue().getError() * factor;
                if (success > 0 || error > 0) {
                    addLongArray(dimCumulative, parts[1] + "|" + parts[2], success, error);
                }
            }
            for (Map.Entry<String, KafkaBatchAggregationResult.Increment> entry
                    : result.getDimDailyIncrements().entrySet()) {
                String[] parts = entry.getKey().split("\\|", -1);
                if (parts.length != 4) {
                    throw new IllegalStateException("invalid dim daily key: "
                            + entry.getKey());
                }
                long success = entry.getValue().getSuccess() * factor;
                long error = entry.getValue().getError() * factor;
                if (success > 0 || error > 0) {
                    addLongArray(dimDaily,
                            parts[1] + "|" + parts[2] + "|" + parts[3], success, error);
                }
            }
        }

        private static <K> void addLongArray(Map<K, long[]> map, K key,
                                             long success, long error) {
            long[] current = map.get(key);
            if (current == null) {
                map.put(key, new long[]{success, error});
            } else {
                current[0] += success;
                current[1] += error;
            }
        }

        private synchronized A03ExpectedLedger.ExpectedSnapshot currentSnapshot() {
            return new A03ExpectedLedger.ExpectedSnapshot(taskCode, committedOffset,
                    cumulativePresent, cumulativeSuccess, cumulativeError,
                    daily, hourlyTotals, dimCumulative, dimDaily);
        }

        private synchronized List<A03FlushDriver.WriteView> getWrites() {
            return new ArrayList<>(writes);
        }

        private synchronized int writeCount() {
            return writes.size();
        }

        private synchronized List<A03FlushDriver.WriteView> writesSince(int writesBefore) {
            if (writesBefore < 0 || writesBefore > writes.size()) {
                throw new AssertionError("Invalid offline write baseline: " + writesBefore
                        + " vs " + writes.size());
            }
            return new ArrayList<>(writes.subList(writesBefore, writes.size()));
        }
    }

    private static final class FakeBroker {
        private final String topic;
        private final long beginning;
        private final int maxRecords;
        private final TreeMap<Long, String> values = new TreeMap<>();
        private final List<A03FlushDriver.PollView> polls = new ArrayList<>();
        private final Set<Long> skipOffsets = new HashSet<>();
        private final Set<Long> duplicateOffsets = new HashSet<>();
        private int initialEmptyPollsRemaining;
        private boolean suppressAllPolls;
        private boolean closed;

        private FakeBroker(String topic, long beginning, int maxRecords) {
            this.topic = topic;
            this.beginning = beginning;
            this.maxRecords = maxRecords;
        }

        private synchronized void addMessage(long offset, A03TestMessages.Message message) {
            if (!topic.equals(message.getTopic())) {
                throw new AssertionError("offline message topic mismatch: " + message.getTopic());
            }
            values.put(offset, message.getJson());
        }

        private synchronized long getBeginning() {
            return beginning;
        }

        private synchronized long endOffset() {
            return values.isEmpty() ? beginning : values.lastKey() + 1L;
        }

        private synchronized void skipOffset(long offset) {
            skipOffsets.add(offset);
        }

        private synchronized void duplicateOffset(long offset) {
            duplicateOffsets.add(offset);
        }

        private synchronized void setInitialEmptyPolls(int count) {
            this.initialEmptyPollsRemaining = Math.max(0, count);
        }

        private synchronized void setSuppressAllPolls(boolean suppress) {
            this.suppressAllPolls = suppress;
        }

        private synchronized BrokerPoll poll(long position) {
            List<ConsumerRecord<String, String>> out = new ArrayList<>();
            List<A03ExpectedLedger.PolledRecord> polled = new ArrayList<>();
            long nextPosition = position;
            if (suppressAllPolls || initialEmptyPollsRemaining > 0) {
                if (!suppressAllPolls) {
                    initialEmptyPollsRemaining--;
                }
            } else {
                long end = endOffset();
                while (out.size() < maxRecords && nextPosition < end) {
                    if (skipOffsets.contains(nextPosition)) {
                        nextPosition++;
                        continue;
                    }
                    String value = values.get(nextPosition);
                    if (value == null) {
                        break;
                    }
                    addRecord(out, polled, nextPosition, value);
                    if (duplicateOffsets.contains(nextPosition)
                            && out.size() < maxRecords) {
                        addRecord(out, polled, nextPosition, value);
                    }
                    nextPosition++;
                }
            }
            A03FlushDriver.PollView view = new A03FlushDriver.PollView(polled);
            polls.add(view);
            return new BrokerPoll(out, nextPosition);
        }

        private void addRecord(List<ConsumerRecord<String, String>> out,
                               List<A03ExpectedLedger.PolledRecord> polled,
                               long offset, String value) {
            out.add(new ConsumerRecord<>(topic, 0, offset, null, value));
            polled.add(new A03ExpectedLedger.PolledRecord(topic, 0, offset, value));
        }

        private synchronized int pollCount() {
            return polls.size();
        }

        private synchronized List<A03FlushDriver.PollView> pollsSince(int pollsBefore) {
            if (pollsBefore < 0 || pollsBefore > polls.size()) {
                throw new AssertionError("Invalid offline poll baseline: " + pollsBefore
                        + " vs " + polls.size());
            }
            return new ArrayList<>(polls.subList(pollsBefore, polls.size()));
        }

        private synchronized List<A03FlushDriver.PollView> allPolls() {
            return new ArrayList<>(polls);
        }

        private synchronized void markClosed() {
            closed = true;
        }
    }

    private static final class BrokerPoll {
        private final List<ConsumerRecord<String, String>> records;
        private final long newPosition;

        private BrokerPoll(List<ConsumerRecord<String, String>> records, long newPosition) {
            this.records = records;
            this.newPosition = newPosition;
        }
    }

    private static final class OfflineConsumerFactory implements KafkaConsumerFactory {
        private final FakeBroker broker;
        private final int expectedBatchSize;

        private OfflineConsumerFactory(FakeBroker broker, int expectedBatchSize) {
            this.broker = broker;
            this.expectedBatchSize = expectedBatchSize;
        }

        @Override
        public Consumer<String, String> create(Map<String, Object> configs) {
            if (configs == null) {
                throw new AssertionError("offline configs is null");
            }
            if (configs.containsKey(ConsumerConfig.GROUP_ID_CONFIG)) {
                throw new AssertionError("offline consumer must not configure group.id");
            }
            if (!Boolean.FALSE.equals(configs.get(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG))) {
                throw new AssertionError("offline consumer must disable auto commit");
            }
            if (!"none".equals(configs.get(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG))) {
                throw new AssertionError("offline consumer must set auto.offset.reset=none");
            }
            if (!Boolean.FALSE.equals(
                    configs.get(ConsumerConfig.ALLOW_AUTO_CREATE_TOPICS_CONFIG))) {
                throw new AssertionError(
                        "offline consumer must disable topic auto creation");
            }
            Object maxPoll = configs.get(ConsumerConfig.MAX_POLL_RECORDS_CONFIG);
            if (!(maxPoll instanceof Number)
                    || ((Number) maxPoll).intValue() != expectedBatchSize) {
                throw new AssertionError("offline max.poll.records must equal batchSize");
            }
            Object bootstrap = configs.get("bootstrap.servers");
            if (!"offline:9092".equals(bootstrap)) {
                throw new AssertionError("offline consumer must use offline broker");
            }
            TopicPartition partition = new TopicPartition(broker.topic, 0);
            InvocationHandler handler = new OfflineConsumerHandler(
                    broker, partition, expectedBatchSize);
            return (Consumer<String, String>) Proxy.newProxyInstance(
                    Consumer.class.getClassLoader(),
                    new Class<?>[]{Consumer.class},
                    handler);
        }
    }

    private static final class OfflineConsumerHandler implements InvocationHandler {
        private final FakeBroker broker;
        private final TopicPartition topicPartition;
        private final int maxRecords;
        private long position;

        private OfflineConsumerHandler(FakeBroker broker, TopicPartition topicPartition,
                                       int maxRecords) {
            this.broker = broker;
            this.topicPartition = topicPartition;
            this.maxRecords = maxRecords;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            String name = method.getName();
            if (method.getDeclaringClass() == Object.class) {
                if ("equals".equals(name)) {
                    return proxy == (args == null ? null : args[0]);
                }
                if ("hashCode".equals(name)) {
                    return System.identityHashCode(proxy);
                }
                if ("toString".equals(name)) {
                    return "OfflineKafkaConsumer[" + topicPartition.topic() + "]";
                }
            }
            if ("assign".equals(name)) {
                return null;
            }
            if ("beginningOffsets".equals(name)) {
                return Collections.singletonMap(topicPartition, broker.getBeginning());
            }
            if ("endOffsets".equals(name)) {
                return Collections.singletonMap(topicPartition, broker.endOffset());
            }
            if ("seek".equals(name)) {
                position = ((Number) args[1]).longValue();
                return null;
            }
            if ("poll".equals(name)) {
                BrokerPoll poll = broker.poll(position);
                position = poll.newPosition;
                return new ConsumerRecords<>(Collections.singletonMap(
                        topicPartition, poll.records));
            }
            if ("close".equals(name)) {
                broker.markClosed();
                return null;
            }
            if ("subscribe".equals(name) || "unsubscribe".equals(name)
                    || "commitSync".equals(name) || "commitAsync".equals(name)) {
                throw new AssertionError("offline consumer must not call " + name);
            }
            throw new UnsupportedOperationException(
                    "offline fake consumer does not support " + name);
        }
    }

    private static final class RecordingSleeper implements KafkaStatsConsumerEngine.Sleeper {
        private final List<Long> sleeps = new ArrayList<>();

        @Override
        public synchronized void sleep(long millis) {
            sleeps.add(millis);
        }

        private synchronized List<Long> getSleeps() {
            return new ArrayList<>(sleeps);
        }
    }

    private static final class FakeMonotonicClock
            implements KafkaStatsConsumerEngine.MonotonicClock {
        private long nanos;

        @Override
        public synchronized long nanoTime() {
            return nanos;
        }

        private synchronized void advanceSeconds(long seconds) {
            if (seconds <= 0) {
                throw new IllegalArgumentException("seconds must be positive");
            }
            nanos = Math.addExact(nanos, Math.multiplyExact(seconds, 1_000_000_000L));
        }
    }

    private static final class FakeWallClock {
        private long nanos;

        private synchronized long nanoTime() {
            return nanos;
        }

        private synchronized void advanceMillis(long millis) {
            nanos = Math.addExact(nanos, Math.multiplyExact(millis, 1_000_000L));
        }
    }
}
