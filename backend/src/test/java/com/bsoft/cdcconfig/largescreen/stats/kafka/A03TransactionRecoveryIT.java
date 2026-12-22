package com.bsoft.cdcconfig.largescreen.stats.kafka;

import com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm.KafkaBatchAggregationResult;
import com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm.KafkaBatchAggregator;
import com.bsoft.cdcconfig.largescreen.stats.kafka.config.KafkaStatsProperties;
import com.bsoft.cdcconfig.largescreen.stats.kafka.consumer.KafkaStatsConsumerEngine;
import com.bsoft.cdcconfig.largescreen.stats.kafka.progress.KafkaStatsBatchService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.TopicPartition;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInfo;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.aop.Advisor;
import org.springframework.aop.framework.Advised;
import org.springframework.aop.support.AopUtils;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionAttribute;
import org.springframework.transaction.interceptor.TransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.lang.reflect.Method;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001 真实事务恢复专项集成测试 T01～T08。
 * 仅当显式传入 -Da03it.enabled=true 且各审批包分别获批后执行；默认被 JUnit 跳过，
 * 类初始化不建立任何 Oracle/Kafka 连接。
 */
@ExtendWith(A03RunFailureGuard.class)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
public class A03TransactionRecoveryIT {

    private static final int MAX_BATCH_ROUNDS = 20;
    private static final int MAX_FAULT_ATTEMPTS = 10;
    private static final long POLL_TIMEOUT_MS = 1000L;
    private static final long RETRY_BACKOFF_MS = 50L;
    private static final int FLUSH_INTERVAL_SECONDS = 60;

    private String runId;
    private A03ExternalConfigLoader.DbConfig dbConfig;
    private A03ExternalConfigLoader.KafkaClientConfig kafkaConfig;
    private Path evidenceDir;
    private AnnotationConfigApplicationContext context;
    private KafkaStatsBatchService batchService;
    private JdbcTemplate jdbcTemplate;
    private A03IndependentSnapshotVerifier verifier;
    private A03MyBatisFaultInterceptor faultInterceptor;
    private A03FixtureProducer producer;
    private ObjectMapper objectMapper;
    private final List<KafkaStatsConsumerEngine> engines = new ArrayList<>();
    private final StringBuilder evidence = new StringBuilder();

    @BeforeAll
    static void resetRunGuard() {
        A03RunFailureGuard.reset();
    }

    @BeforeEach
    void setUp() {
        try {
            A03RunFailureGuard.assertHealthy("setUp");
            initialize();
        } catch (RuntimeException | Error e) {
            A03RunFailureGuard.trip(e);
            throw e;
        }
    }

    private void initialize() {
        String dbConfigPath = requireProperty("a03it.db.config");
        String kafkaConfigPath = requireProperty("a03it.kafka.config");
        String evidenceDirPath = requireProperty("a03it.evidence.dir");
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive(),
                "Test method must not start inside an active transaction");
        runId = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS").format(LocalDateTime.now());
        evidence.setLength(0);
        engines.clear();
        evidence.append("run_id=").append(runId).append('\n');
        evidence.append("a03it_enabled=true\n");

        dbConfig = A03ExternalConfigLoader.loadDbConfig(dbConfigPath);
        kafkaConfig = A03ExternalConfigLoader.loadKafkaConfig(kafkaConfigPath);
        evidenceDir = A03ExternalConfigLoader.prepareRestrictedDirectory(evidenceDirPath);
        objectMapper = new ObjectMapper();
        faultInterceptor = new A03MyBatisFaultInterceptor();

        A03RunFailureGuard.assertHealthy("contextRefresh");
        context = new AnnotationConfigApplicationContext();
        context.registerBean(A03ItSpringConfig.class,
                () -> new A03ItSpringConfig(dbConfig, faultInterceptor));
        context.refresh();
        batchService = context.getBean(KafkaStatsBatchService.class);
        jdbcTemplate = context.getBean(JdbcTemplate.class);
        verifier = new A03IndependentSnapshotVerifier(dbConfig);

        assertRealTransactionProxy();
        A03RunFailureGuard.assertHealthy("dbIdentity");
        String dbUser = jdbcTemplate.queryForObject("SELECT USER FROM DUAL", String.class);
        assertEquals(A03IndependentSnapshotVerifier.EXPECTED_USER, dbUser,
                "Connection must be bound to approved test user");
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive(),
                "Trivial select must not leave an active transaction");
        A03IndependentSnapshotVerifier.SchemaIdentity identity = verifier.verifySchemaIdentity();
        evidence.append("schema_identity=").append(identity.summary()).append('\n');
        A03RunFailureGuard.assertHealthy("producerInit");
        A03KafkaTopicOwnership ownership = new A03KafkaTopicOwnership(
                evidenceDir.resolve("topic-ownership"),
                A03TestMessages.APPROVED_CLUSTER_ID);
        producer = new A03FixtureProducer(kafkaConfig, runId, ownership);
    }

    @AfterEach
    void tearDown(TestInfo testInfo) {
        List<String> cleanupErrors = new ArrayList<>();
        if (faultInterceptor != null) {
            try {
                faultInterceptor.setCallback(null);
            } catch (RuntimeException e) {
                A03RunFailureGuard.trip(e);
                cleanupErrors.add("interceptor=" + e.getClass().getSimpleName());
            }
        }
        for (KafkaStatsConsumerEngine engine : engines) {
            if (engine != null) {
                try {
                    engine.close();
                } catch (RuntimeException e) {
                    A03RunFailureGuard.trip(e);
                    cleanupErrors.add("engine=" + e.getClass().getSimpleName());
                }
            }
        }
        if (producer != null) {
            try {
                producer.close();
            } catch (RuntimeException e) {
                A03RunFailureGuard.trip(e);
                cleanupErrors.add("producer=" + e.getClass().getSimpleName());
            }
        }
        if (context != null) {
            try {
                context.close();
            } catch (RuntimeException e) {
                A03RunFailureGuard.trip(e);
                cleanupErrors.add("context=" + e.getClass().getSimpleName());
            }
        }
        if (evidenceDir != null && evidence.length() > 0) {
            String methodName = testInfo.getTestMethod().map(Method::getName).orElse("unknown");
            Path evidenceFile = evidenceDir.resolve(
                    "A03TransactionRecoveryIT-" + methodName + "-" + runId + ".txt");
            try {
                A03ExternalConfigLoader.writeRestrictedFile(evidenceFile, evidence.toString());
            } catch (RuntimeException e) {
                A03RunFailureGuard.trip(e);
                cleanupErrors.add("evidence=" + e.getClass().getSimpleName());
            }
        }
        if (!cleanupErrors.isEmpty()) {
            throw new IllegalStateException("A03 IT cleanup issues: " + cleanupErrors);
        }
    }

    @Test
    @Order(1)
    @Timeout(30)
    @EnabledIfSystemProperty(named = "a03it.enabled", matches = "true")
    void t01ControlledConsumptionAndFullLedger() {
        A03RunFailureGuard.assertHealthy("t01");
        List<A03TestMessages.Message> messages = A03TestMessages.t01Messages();
        List<A03FixtureProducer.Receipt> receipts = producer.sendBatch(messages);
        assertReceipts("T01", A03TestMessages.TOPIC_T01, receipts, 5);
        long p = receipts.get(0).getOffset();
        long q = receipts.get(4).getOffset() + 1;
        assertEquals(p + 5, q, "T01 receipts must be contiguous");

        resetAndPreseed(A03TestMessages.TASK_T01, A03TestMessages.TOPIC_T01, p);
        A03ExpectedLedger ledger = buildLedger(A03TestMessages.TASK_T01,
                A03TestMessages.TOPIC_T01, p, receipts);
        A03IndependentSnapshotVerifier.DbSnapshot baseline = readBaseline("T01-baseline", ledger, p);

        EngineBundle bundle = createEngine("T01", A03TestMessages.TASK_T01,
                A03TestMessages.TOPIC_T01, 2);
        assertEngineOpenedAt("T01-open", bundle, p,
                KafkaStatsConsumerEngine.State.READY, 2);

        // t=0s: first poll accumulates two valid offsets in memory, P and five tables unchanged
        A03ExpectedLedger.BatchPlan deferred0 = processOnceDeferredPoll(
                "T01-deferred-0", bundle, ledger, p + 2);
        assertEquals(2, deferred0.getValidCount());
        assertEquals(0, deferred0.getInvalidCount());
        assertSnapshotUnchanged("T01-after-deferred-0", ledger, 0, 0, 0, 0, 0, 0);

        // t=59s: second poll accumulates two more valid offsets, still before the 60s interval
        advanceSeconds(bundle, 59);
        A03ExpectedLedger.BatchPlan deferred1 = processOnceDeferredPoll(
                "T01-deferred-1", bundle, ledger, p + 4);
        assertEquals(2, deferred1.getValidCount());
        assertEquals(0, deferred1.getInvalidCount());
        assertSnapshotUnchanged("T01-after-deferred-1", ledger, 0, 0, 0, 0, 0, 0);

        // t=60s: third poll consumes last invalid offset and commits the whole [p,q) once
        advanceSeconds(bundle, 1);
        A03ExpectedLedger.BatchPlan expiryPlan = processOnceAndVerifyCommittedBatch(
                "T01-expiry-batch", bundle, ledger);
        assertNotNull(expiryPlan, "T01 expiry batch must commit");
        assertEquals(p, expiryPlan.getOldOffset());
        assertEquals(q, expiryPlan.getNewOffset());
        assertEquals(4, expiryPlan.getValidCount());
        assertEquals(1, expiryPlan.getInvalidCount());
        assertEquals(2L, expiryPlan.getBatchSuccess());
        assertEquals(2L, expiryPlan.getBatchError());
        assertEquals(14, expiryPlan.getWrites().size(),
                "T01 cross-poll commit must plan CAS plus thirteen merges");
        List<Long> processedOffsets = new ArrayList<>(expiryPlan.getOffsets());
        assertEquals(q, ledger.expectedNextOffset());
        assertEquals(5, processedOffsets.size(), "T01 must process exactly five offsets");
        for (int i = 0; i < 5; i++) {
            assertEquals(p + i, processedOffsets.get(i).longValue(),
                    "T01 processed offset order mismatch at index " + i);
        }
        assertEquals(KafkaStatsConsumerEngine.State.READY, bundle.engine.getState());
        assertEquals(q, bundle.engine.getCurrentOffset());
        assertEquals(q, bundle.engine.getCommittedOffset());
        assertTrackedParserCounts("T01-parser", bundle);
        bundle.parser.assertCounts(5, 4, 1);
        assertEquals(1, bundle.committer.getReadCallCount());
        assertEquals(0, bundle.committer.getInitializeCallCount());
        assertEquals(0, bundle.committer.getInjectedReadFailureCount());
        assertEquals(0, bundle.committer.getPostCommitHookInvocationCount());
        assertTrue(bundle.sleeper.getSleeps().isEmpty(), "T01 must not sleep during consumption");
        assertSuccessfulCommitChain("T01-commits", bundle.committer, p, q);

        A03IndependentSnapshotVerifier.DbSnapshot finalSnapshot =
                readSnapshotAgainstLedger("T01-final", ledger);
        assertEquals(q, finalSnapshot.getNextOffset());
        assertRowCounts("T01-final", finalSnapshot, 13, 1, 1, 3, 4, 4);
        assertCumulativeCounts("T01-final", finalSnapshot, 2, 2, 4);
        assertNotEquals(baseline.getSid(), finalSnapshot.getSid(),
                "Independent snapshots must use fresh connections");

        int pollsBefore = session(bundle).pollCount();
        int writesBefore = faultInterceptor.writeCount();
        int commitsBefore = bundle.committer.getCommitCallCount();
        int parsesBefore = bundle.parser.getTotalCalls();
        bundle.engine.processOnce();
        assertEquals(KafkaStatsConsumerEngine.State.WAITING_END, bundle.engine.getState());
        assertEquals(q, bundle.engine.getCurrentOffset());
        assertEquals(pollsBefore, session(bundle).pollCount(),
                "WAITING_END must not poll");
        assertEquals(writesBefore, faultInterceptor.writeCount());
        assertEquals(commitsBefore, bundle.committer.getCommitCallCount());
        assertEquals(parsesBefore, bundle.parser.getTotalCalls());
        assertEquals(Collections.singletonList(POLL_TIMEOUT_MS), bundle.sleeper.getSleeps(),
                "WAITING_END must pause pollTimeoutMs");
        A03IndependentSnapshotVerifier.DbSnapshot afterEnd =
                readSnapshotAgainstLedger("T01-after-end", ledger);
        assertEquals(finalSnapshot.getNextOffset(), afterEnd.getNextOffset());
        evidence.append("T01_result p=").append(p).append(" q=").append(q)
                .append(" offsets=").append(processedOffsets).append('\n');
    }

    @Test
    @Order(2)
    @Timeout(30)
    @EnabledIfSystemProperty(named = "a03it.enabled", matches = "true")
    void t02RollbackAfterCasBeforeStatMerge() {
        A03RunFailureGuard.assertHealthy("t02");
        long p = produceCompactBatch("T02", A03TestMessages.TOPIC_T02, 912001L, 912002L, 912003L);
        resetAndPreseed(A03TestMessages.TASK_T02, A03TestMessages.TOPIC_T02, p);
        A03ExpectedLedger ledger = buildLedgerForTopic(A03TestMessages.TASK_T02,
                A03TestMessages.TOPIC_T02, p, 912001L, 912002L, 912003L);
        readBaseline("T02-baseline", ledger, p);

        EngineBundle bundle = createEngine("T02", A03TestMessages.TASK_T02,
                A03TestMessages.TOPIC_T02, 3);
        assertEngineOpenedAt("T02-open", bundle, p,
                KafkaStatsConsumerEngine.State.READY, 3);
        advanceFlushInterval(bundle);

        int writesBase = faultInterceptor.writeCount();
        FaultCallback fault = new FaultCallback("T02", bundle, ledger, p, 1, false);
        fault.install();
        A03ExpectedLedger.BatchPlan plan = triggerFaultBatch("T02", bundle, fault);

        assertEquals(1, fault.getTriggerCount());
        assertEquals(8, plan.getWrites().size(), "Compact fault batch must plan 8 writes");
        assertTrue(plan.getValidCount() >= 1, "Fault batch must contain a valid record");
        assertEquals(p, plan.getOldOffset());
        assertEquals(p + plan.getOffsets().size(), plan.getNewOffset());
        assertEquals(writesBase + 1, faultInterceptor.writeCount(),
                "Only CAS write may execute before T02 injected fault");
        List<A03MyBatisFaultInterceptor.WriteEvent> writes = faultInterceptor.getWrites();
        assertWritesMatchPlan("T02-failed-prefix", plan, writes, writesBase, 1);
        assertEquals(Collections.singletonList(A03ExpectedLedger.STMT_CAS),
                statementIds(writes, writesBase, 1));
        String txSid = writes.get(writesBase).getConnectionSid();

        assertFailedCommit("T02", bundle, plan, "InjectedFaultException", p);
        assertRecoveredAfterRollback("T02", bundle, p);
        assertEquals(0, bundle.committer.getInjectedReadFailureCount());
        assertEquals(0, bundle.committer.getInitializeCallCount());
        assertEquals(0, bundle.committer.getPostCommitHookInvocationCount());
        assertTrue(bundle.sleeper.getSleeps().isEmpty());
        assertSingleFailedCommit("T02-commits", bundle.committer, p, plan);

        A03IndependentSnapshotVerifier.DbSnapshot rollbackSnapshot =
                readSnapshotAgainstLedger("T02-after-rollback", ledger);
        verifier.assertBaseline("T02-rollback-baseline", rollbackSnapshot, p);
        assertNotEquals(txSid, rollbackSnapshot.getSid(),
                "Rollback snapshot must be a new physical connection");
        evidence.append("T02_result p=").append(p)
                .append(" sliceOffsets=").append(plan.getOffsets())
                .append(" txSid=").append(txSid).append('\n');
    }

    @Test
    @Order(3)
    @Timeout(30)
    @EnabledIfSystemProperty(named = "a03it.enabled", matches = "true")
    void t03RollbackAfterCumulativeMergeBeforeRemainingTables() {
        A03RunFailureGuard.assertHealthy("t03");
        long p = produceCompactBatch("T03", A03TestMessages.TOPIC_T03, 913001L, 913002L, 913003L);
        resetAndPreseed(A03TestMessages.TASK_T03, A03TestMessages.TOPIC_T03, p);
        A03ExpectedLedger ledger = buildLedgerForTopic(A03TestMessages.TASK_T03,
                A03TestMessages.TOPIC_T03, p, 913001L, 913002L, 913003L);
        readBaseline("T03-baseline", ledger, p);

        EngineBundle bundle = createEngine("T03", A03TestMessages.TASK_T03,
                A03TestMessages.TOPIC_T03, 3);
        assertEngineOpenedAt("T03-open", bundle, p,
                KafkaStatsConsumerEngine.State.READY, 3);
        advanceFlushInterval(bundle);

        int writesBase = faultInterceptor.writeCount();
        FaultCallback fault = new FaultCallback("T03", bundle, ledger, p, 2, false);
        fault.install();
        A03ExpectedLedger.BatchPlan plan = triggerFaultBatch("T03", bundle, fault);

        assertEquals(1, fault.getTriggerCount());
        assertEquals(8, plan.getWrites().size(), "Compact fault batch must plan 8 writes");
        assertTrue(plan.getValidCount() >= 1, "Fault batch must contain a valid record");
        assertEquals(p, plan.getOldOffset());
        assertEquals(p + plan.getOffsets().size(), plan.getNewOffset());
        assertEquals(writesBase + 2, faultInterceptor.writeCount(),
                "CAS and cumulative MERGE may execute before T03 injected fault");
        List<A03MyBatisFaultInterceptor.WriteEvent> writes = faultInterceptor.getWrites();
        assertWritesMatchPlan("T03-failed-prefix", plan, writes, writesBase, 2);
        assertEquals(Arrays.asList(A03ExpectedLedger.STMT_CAS,
                        A03ExpectedLedger.STMT_CUMULATIVE),
                statementIds(writes, writesBase, 2));
        String txSid = writes.get(writesBase).getConnectionSid();

        assertFailedCommit("T03", bundle, plan, "InjectedFaultException", p);
        assertRecoveredAfterRollback("T03", bundle, p);
        assertEquals(0, bundle.committer.getInjectedReadFailureCount());
        assertEquals(0, bundle.committer.getInitializeCallCount());
        assertEquals(0, bundle.committer.getPostCommitHookInvocationCount());
        assertTrue(bundle.sleeper.getSleeps().isEmpty());
        assertSingleFailedCommit("T03-commits", bundle.committer, p, plan);

        A03IndependentSnapshotVerifier.DbSnapshot rollbackSnapshot =
                readSnapshotAgainstLedger("T03-after-rollback", ledger);
        verifier.assertBaseline("T03-rollback-baseline", rollbackSnapshot, p);
        assertNotEquals(txSid, rollbackSnapshot.getSid());
        evidence.append("T03_result p=").append(p)
                .append(" sliceOffsets=").append(plan.getOffsets())
                .append(" txSid=").append(txSid).append('\n');
    }

    @Test
    @Order(4)
    @Timeout(30)
    @EnabledIfSystemProperty(named = "a03it.enabled", matches = "true")
    void t04AllWritesExecutedInsideTransactionThenRollback() {
        A03RunFailureGuard.assertHealthy("t04");
        long p = produceCompactBatch("T04", A03TestMessages.TOPIC_T04, 914001L, 914002L, 914003L);
        resetAndPreseed(A03TestMessages.TASK_T04, A03TestMessages.TOPIC_T04, p);
        A03ExpectedLedger ledger = buildLedgerForTopic(A03TestMessages.TASK_T04,
                A03TestMessages.TOPIC_T04, p, 914001L, 914002L, 914003L);
        readBaseline("T04-baseline", ledger, p);

        EngineBundle bundle = createEngine("T04", A03TestMessages.TASK_T04,
                A03TestMessages.TOPIC_T04, 3);
        assertEngineOpenedAt("T04-open", bundle, p,
                KafkaStatsConsumerEngine.State.READY, 3);
        advanceFlushInterval(bundle);

        int writesBase = faultInterceptor.writeCount();
        FaultCallback fault = new FaultCallback("T04", bundle, ledger, p, 0, true);
        fault.install();
        A03ExpectedLedger.BatchPlan plan = triggerFaultBatch("T04", bundle, fault);

        assertEquals(1, fault.getTriggerCount());
        assertEquals(8, plan.getWrites().size(), "Compact fault batch must plan 8 writes");
        assertTrue(plan.getValidCount() >= 1, "Fault batch must contain a valid record");
        assertEquals(p, plan.getOldOffset());
        assertEquals(p + plan.getOffsets().size(), plan.getNewOffset());
        List<A03MyBatisFaultInterceptor.WriteEvent> writes = faultInterceptor.getWrites();
        assertEquals(writesBase + 8, writes.size(),
                "CAS plus seven MERGE writes must execute before T04 injected fault");
        assertWritesMatchPlan("T04-all-writes", plan, writes, writesBase,
                plan.getWrites().size());
        assertEquals(plan.getExpectedStatementIds(), statementIds(writes, writesBase, 8),
                "T04 write statement sequence mismatch");
        String txSid = writes.get(writesBase).getConnectionSid();
        for (int i = 0; i < 8; i++) {
            assertEquals(txSid, writes.get(writesBase + i).getConnectionSid(),
                    "All T04 writes must share the same transaction SID");
        }

        A03IndependentSnapshotVerifier.DbSnapshot inTx = fault.getInTxSnapshot();
        assertNotNull(inTx, "T04 must capture in-transaction snapshot before throwing");
        assertFalse(inTx.isNewPhysicalConnection(),
                "In-transaction snapshot must reuse transaction connection");
        assertFalse(inTx.isReadOnlyTransaction(),
                "In-transaction snapshot is not a read-only transaction");
        assertEquals(txSid, inTx.getSid(),
                "In-transaction snapshot SID must equal transaction write SID");
        assertEquals(plan.getNewOffset(), inTx.getNextOffset(),
                "In-transaction snapshot must observe tentative Q");
        assertRowCounts("T04-in-tx", inTx, 7, 1, 1, 1, 2, 2);
        assertCumulativeCounts("T04-in-tx", inTx, plan.getBatchSuccess(),
                plan.getBatchError(), plan.getBatchSuccess() + plan.getBatchError());
        verifier.assertRowsMatch("T04-in-tx-ledger", inTx,
                ledger.batchExpectedSnapshot(plan, plan.getNewOffset()));

        assertFailedCommit("T04", bundle, plan, "InjectedFaultException", p);
        assertRecoveredAfterRollback("T04", bundle, p);
        assertEquals(0, bundle.committer.getInjectedReadFailureCount());
        assertEquals(0, bundle.committer.getInitializeCallCount());
        assertEquals(0, bundle.committer.getPostCommitHookInvocationCount());
        assertTrue(bundle.sleeper.getSleeps().isEmpty());
        assertSingleFailedCommit("T04-commits", bundle.committer, p, plan);

        A03IndependentSnapshotVerifier.DbSnapshot rollbackSnapshot =
                readSnapshotAgainstLedger("T04-after-rollback", ledger);
        verifier.assertBaseline("T04-rollback-baseline", rollbackSnapshot, p);
        assertNotEquals(txSid, rollbackSnapshot.getSid());
        evidence.append("T04_result p=").append(p)
                .append(" sliceOffsets=").append(plan.getOffsets())
                .append(" txSid=").append(txSid)
                .append(" inTxRows=").append(inTx.totalStatRows()).append('\n');
    }

    @Test
    @Order(5)
    @Timeout(30)
    @EnabledIfSystemProperty(named = "a03it.enabled", matches = "true")
    void t05PostCommitCallerFailureThenFollowUpRecord() {
        A03RunFailureGuard.assertHealthy("t05");
        long p = produceCompactBatch("T05", A03TestMessages.TOPIC_T05,
                915001L, 915002L, 915003L);
        long qInitial = p + 3;
        resetAndPreseed(A03TestMessages.TASK_T05, A03TestMessages.TOPIC_T05, p);
        A03ExpectedLedger ledger = buildLedgerForTopic(A03TestMessages.TASK_T05,
                A03TestMessages.TOPIC_T05, p, 915001L, 915002L, 915003L);
        readBaseline("T05-baseline", ledger, p);

        EngineBundle bundle = createEngine("T05", A03TestMessages.TASK_T05,
                A03TestMessages.TOPIC_T05, 3);
        assertEngineOpenedAt("T05-open", bundle, p,
                KafkaStatsConsumerEngine.State.READY, 3);

        int writesBase = faultInterceptor.writeCount();
        AtomicReference<A03ExpectedLedger.BatchPlan> planRef = new AtomicReference<>();
        AtomicReference<String> txSidRef = new AtomicReference<>();
        bundle.committer.setPostCommitHook(() -> {
            assertFalse(TransactionSynchronizationManager.isActualTransactionActive(),
                    "T05 post-commit hook must run after transaction commit");
            A03ExpectedLedger.BatchPlan plan = ledger.previewCommitRange(p,
                    collectPolledRange("T05-hook", bundle,
                            A03TestMessages.TOPIC_T05, p,
                            bundle.engine.getCurrentOffset()));
            if (plan.getValidCount() < 1) {
                throw new AssertionError("T05 hook batch has no valid record");
            }
            if (plan.getWrites().size() != 8) {
                throw new AssertionError("T05 hook unexpected writes: "
                        + plan.getWrites().size());
            }
            List<A03MyBatisFaultInterceptor.WriteEvent> writes = faultInterceptor.getWrites();
            if (writes.size() != writesBase + 8) {
                throw new AssertionError("T05 hook expected 8 recorded writes, actual="
                        + (writes.size() - writesBase));
            }
            assertWritesMatchPlan("T05-post-commit-writes", plan, writes, writesBase, 8);
            String txSid = writes.get(writesBase).getConnectionSid();
            A03ExpectedLedger.ExpectedSnapshot expected =
                    ledger.batchExpectedSnapshot(plan, plan.getNewOffset());
            if (expected.totalStatRows() != 7) {
                throw new AssertionError("T05 hook expected 7 stat rows");
            }
            A03IndependentSnapshotVerifier.DbSnapshot snapshot =
                    verifier.readSnapshot(A03TestMessages.TASK_T05,
                            A03TestMessages.TOPIC_T05);
            verifier.assertSnapshotMatches("T05-hook-independent", snapshot, expected);
            assertEquals(7, snapshot.totalStatRows(), "T05 hook committed rows");
            assertRowCounts("T05-hook-independent", snapshot, 7, 1, 1, 1, 2, 2);
            assertEquals(plan.getNewOffset(), snapshot.getNextOffset(),
                    "T05 hook must observe committed Q");
            assertNotEquals(txSid, snapshot.getSid(),
                    "T05 independent check must not reuse transaction SID");
            planRef.set(plan);
            txSidRef.set(txSid);
            evidence.append("T05_post_commit_independent planNew=")
                    .append(plan.getNewOffset())
                    .append(" snapshotSid=").append(snapshot.getSid())
                    .append(" txSid=").append(txSid).append('\n');
            throw new A03CommitBoundaryCommitter.PostCommitInjectedException(
                    "T05 simulated caller-observed failure after commit");
        });

        // t=0s: poll initial three records into memory; interval not reached so no commit/hook
        A03ExpectedLedger.BatchPlan pollPlan = processOnceDeferredPoll(
                "T05-initial-poll", bundle, ledger, qInitial);
        assertEquals(2, pollPlan.getValidCount());
        assertEquals(1, pollPlan.getInvalidCount());
        assertEquals(0, bundle.committer.getPostCommitHookInvocationCount(),
                "T05 hook must not run before expiry");
        assertEquals(0, bundle.committer.getCommitCallCount(),
                "T05 must not commit before the flush interval expires");

        // t=60s: tail check at end commits [p,qInitial) without polling, then hook throws
        advanceFlushInterval(bundle);
        int pollsBeforeTail = session(bundle).pollCount();
        int parsesBeforeTail = bundle.parser.getTotalCalls();
        bundle.engine.processOnce();
        assertEquals(pollsBeforeTail, session(bundle).pollCount(),
                "T05 tail commit must not poll again");
        assertEquals(parsesBeforeTail, bundle.parser.getTotalCalls(),
                "T05 tail commit must not parse again");
        assertEquals(1, bundle.committer.getPostCommitHookInvocationCount(),
                "T05 post-commit hook must be invoked exactly once");
        A03ExpectedLedger.BatchPlan initialPlan = planRef.get();
        assertNotNull(initialPlan, "T05 hook must capture the committed batch plan");
        assertEquals(8, initialPlan.getWrites().size());
        assertEquals(3, initialPlan.getOffsets().size());
        assertTrue(initialPlan.getValidCount() >= 1);
        assertNotNull(txSidRef.get());
        assertTrackedParserCounts("T05-initial-parser", bundle);

        assertEquals(1, bundle.committer.getCommitCallCount());
        A03CommitBoundaryCommitter.CallRecord commit = bundle.committer.getLastCommit();
        assertTrue(commit.isSucceeded(), "T05 real transaction must commit successfully");
        assertFalse(commit.isFailed());
        assertFalse(commit.isInjected());
        assertNull(commit.getExceptionClass());
        assertNull(commit.getRootCauseClass());
        assertEquals(0, commit.getInjectedFaultHits());
        assertFalse(commit.hasInjectedFaultCause());
        assertFalse(commit.isVerificationFailure());
        assertEquals(p, commit.getOldOffset().longValue());
        assertEquals(initialPlan.getNewOffset(), commit.getNewOffset().longValue());
        assertEquals(Boolean.TRUE, commit.getHasIncrements());
        assertEquals(initialPlan.getBatchSuccess(), commit.getTotalSuccess());
        assertEquals(initialPlan.getBatchError(), commit.getTotalError());
        assertEquals("PostCommitInjectedException",
                commit.getPostCommitHookExceptionClass());
        assertEquals("PostCommitInjectedException",
                commit.getPostCommitHookRootCauseClass());
        assertNotNull(commit.getPostCommitHookExceptionChain());
        assertTrue(commit.getPostCommitHookExceptionChain()
                        .contains("PostCommitInjectedException"),
                "T05 post-commit hook chain must name the injected exception");
        assertEquals(0, commit.getPostCommitHookInjectedFaultHits(),
                "T05 post-commit hook must not contain interceptor fault hits");
        assertFalse(commit.hasPostCommitHookInjectedFaultCause());
        assertFalse(commit.isPostCommitHookVerificationFailure(),
                "T05 post-commit hook failure is injected, not a verification failure");
        assertEquals(1, bundle.committer.getPostCommitHookInvocationCount());
        assertEquals(2, bundle.committer.getReadCallCount(),
                "T05 must perform one open read and one recovery read");
        A03CommitBoundaryCommitter.CallRecord recoveryRead = bundle.committer.getLastRead();
        assertTrue(recoveryRead.isSucceeded());
        assertFalse(recoveryRead.isFailed());
        assertFalse(recoveryRead.isInjected());
        assertEquals(initialPlan.getNewOffset(), recoveryRead.getReturnedOffset().longValue());
        assertEquals(0, bundle.committer.getInitializeCallCount());
        assertEquals(0, bundle.committer.getInjectedReadFailureCount());
        assertTrue(bundle.sleeper.getSleeps().isEmpty());
        assertEquals(KafkaStatsConsumerEngine.State.WAITING_END, bundle.engine.getState(),
                "T05 confirmed commit at end must settle in WAITING_END");
        assertEquals(initialPlan.getNewOffset(), bundle.engine.getCurrentOffset(),
                "Engine must recover to committed Q");
        assertEquals(initialPlan.getNewOffset(), bundle.engine.getCommittedOffset());

        ledger.commitPreview(initialPlan);
        A03IndependentSnapshotVerifier.DbSnapshot afterInitial =
                readSnapshotAgainstLedger("T05-after-initial-commit", ledger);
        assertEquals(initialPlan.getNewOffset(), afterInitial.getNextOffset());
        assertRowCounts("T05-after-initial-commit", afterInitial, 7, 1, 1, 1, 2, 2);
        assertNotEquals(txSidRef.get(), afterInitial.getSid(),
                "T05 independent snapshot must use a different SID");

        A03TestMessages.Message followUp = A03TestMessages.fuMessage(
                A03TestMessages.TOPIC_T05, 915101L);
        A03FixtureProducer.Receipt followUpReceipt = producer.send(followUp);
        assertEquals(A03TestMessages.TOPIC_T05, followUpReceipt.getTopic());
        assertEquals(0, followUpReceipt.getPartition());
        assertEquals(qInitial, followUpReceipt.getOffset(),
                "T05 FU record must land at offset Q of initial batch");
        ledger.registerMessage(qInitial, followUp);

        long qFinal = qInitial + 1;
        advanceFlushInterval(bundle);
        A03ExpectedLedger.BatchPlan fuPlan = processOnceAndVerifyCommittedBatch(
                "T05-after-fu", bundle, ledger);
        assertNotNull(fuPlan, "T05 FU batch must commit");
        assertEquals(qInitial, fuPlan.getOldOffset());
        assertEquals(qFinal, fuPlan.getNewOffset());
        assertEquals(qFinal, ledger.expectedNextOffset(),
                "T05 must consume FU record exactly once");
        assertEquals(qFinal, bundle.engine.getCurrentOffset());
        assertEquals(KafkaStatsConsumerEngine.State.READY, bundle.engine.getState());
        assertTrackedParserCounts("T05-final-parser", bundle);
        bundle.parser.assertCounts(4, 3, 1);
        assertEquals(1, bundle.committer.getPostCommitHookInvocationCount(),
                "T05 post-commit hook must remain one-shot");
        assertEquals(2, bundle.committer.getReadCallCount(),
                "T05 subsequent batches must not need recovery reads");
        assertPostCommitChain("T05-commits", bundle.committer, p,
                initialPlan.getNewOffset(), qFinal);

        A03IndependentSnapshotVerifier.DbSnapshot finalSnapshot =
                readSnapshotAgainstLedger("T05-final", ledger);
        assertEquals(qFinal, finalSnapshot.getNextOffset());
        assertRowCounts("T05-final", finalSnapshot, 12, 1, 1, 2, 4, 4);
        assertCumulativeCounts("T05-final", finalSnapshot, 2, 1, 3);
        assertNotEquals(txSidRef.get(), finalSnapshot.getSid());
        evidence.append("T05_result p=").append(p)
                .append(" initialNew=").append(initialPlan.getNewOffset())
                .append(" qFinal=").append(qFinal)
                .append(" rows=").append(finalSnapshot.totalStatRows()).append('\n');
    }

    @Test
    @Order(6)
    @Timeout(30)
    @EnabledIfSystemProperty(named = "a03it.enabled", matches = "true")
    void t06ConsumerCloseAndNewEngineResumeFromCommittedOffset() {
        A03RunFailureGuard.assertHealthy("t06");
        long p = produceCompactBatch("T06", A03TestMessages.TOPIC_T06,
                916001L, 916002L, 916003L);
        long qInitial = p + 3;
        resetAndPreseed(A03TestMessages.TASK_T06, A03TestMessages.TOPIC_T06, p);
        A03ExpectedLedger ledger = buildLedgerForTopic(A03TestMessages.TASK_T06,
                A03TestMessages.TOPIC_T06, p, 916001L, 916002L, 916003L);
        readBaseline("T06-baseline", ledger, p);

        EngineBundle engine1 = createEngine("T06-e1", A03TestMessages.TASK_T06,
                A03TestMessages.TOPIC_T06, 3);
        assertEngineOpenedAt("T06-e1-open", engine1, p,
                KafkaStatsConsumerEngine.State.READY, 3);
        advanceFlushInterval(engine1);
        int rounds = 0;
        while (ledger.expectedNextOffset() < qInitial && rounds < MAX_BATCH_ROUNDS) {
            processOnceAndVerifyCommittedBatch("T06-e1-batch-" + rounds, engine1, ledger);
            rounds++;
        }
        assertEquals(qInitial, ledger.expectedNextOffset());
        assertEquals(qInitial, engine1.engine.getCurrentOffset());
        assertEquals(KafkaStatsConsumerEngine.State.READY, engine1.engine.getState());
        engine1.parser.assertCounts(3, 2, 1);
        assertTrackedParserCounts("T06-e1-parser", engine1);
        assertSuccessfulCommitChain("T06-e1-commits", engine1.committer, p, qInitial);
        A03IndependentSnapshotVerifier.DbSnapshot initialSnapshot =
                readSnapshotAgainstLedger("T06-after-initial", ledger);
        assertRowCounts("T06-after-initial", initialSnapshot, 7, 1, 1, 1, 2, 2);
        assertCumulativeCounts("T06-after-initial", initialSnapshot, 1, 1, 2);
        List<A03CountingConsumerFactory.PollRecord> initialPolled =
                assertPolledSlicesWithin("T06-e1-polls", engine1.factory,
                        A03TestMessages.TOPIC_T06, p, qInitial, "916");
        assertFalse(initialPolled.isEmpty(), "T06 initial engine must poll records");

        closeAndVerifyClosed("T06-e1", engine1);
        A03IndependentSnapshotVerifier.DbSnapshot afterClose =
                readSnapshotAgainstLedger("T06-after-close", ledger);
        assertEquals(initialSnapshot.getNextOffset(), afterClose.getNextOffset());
        assertRowCounts("T06-after-close", afterClose, 7, 1, 1, 1, 2, 2);

        A03TestMessages.Message followUp = A03TestMessages.fuMessage(
                A03TestMessages.TOPIC_T06, 916101L);
        A03FixtureProducer.Receipt followUpReceipt = producer.send(followUp);
        assertEquals(A03TestMessages.TOPIC_T06, followUpReceipt.getTopic());
        assertEquals(0, followUpReceipt.getPartition());
        assertEquals(qInitial, followUpReceipt.getOffset(),
                "T06 FU record must land at committed Q");
        ledger.registerMessage(qInitial, followUp);

        EngineBundle engine2 = createEngine("T06-e2", A03TestMessages.TASK_T06,
                A03TestMessages.TOPIC_T06, 3);
        assertNotSame(engine1.factory, engine2.factory,
                "T06 restart must use a new consumer factory instance");
        assertNotSame(engine1.engine, engine2.engine,
                "T06 restart must use a new engine instance");
        assertEngineOpenedAt("T06-e2-open", engine2, qInitial,
                KafkaStatsConsumerEngine.State.READY, 3);
        advanceFlushInterval(engine2);

        long qFinal = qInitial + 1;
        List<Long> fuOffsets = new ArrayList<>();
        rounds = 0;
        while (ledger.expectedNextOffset() < qFinal && rounds < MAX_BATCH_ROUNDS) {
            A03ExpectedLedger.BatchPlan plan = processOnceAndVerifyCommittedBatch(
                    "T06-e2-batch-" + rounds, engine2, ledger);
            if (plan != null) {
                fuOffsets.addAll(plan.getOffsets());
            }
            rounds++;
        }
        assertEquals(qFinal, ledger.expectedNextOffset());
        assertEquals(Collections.singletonList(qInitial), fuOffsets,
                "T06 new engine must poll only the FU offset");
        engine2.parser.assertCounts(1, 1, 0);
        assertTrackedParserCounts("T06-e2-parser", engine2);
        assertSuccessfulCommitChain("T06-e2-commits", engine2.committer,
                qInitial, qFinal);
        assertEquals(1, engine2.committer.getCommitCallCount());
        A03CommitBoundaryCommitter.CallRecord fuCommit = engine2.committer.getLastCommit();
        assertTrue(fuCommit.isSucceeded());
        assertEquals(qInitial, fuCommit.getOldOffset().longValue());
        assertEquals(qFinal, fuCommit.getNewOffset().longValue());
        assertEquals(Boolean.TRUE, fuCommit.getHasIncrements());
        assertEquals(1L, fuCommit.getTotalSuccess());
        assertEquals(0L, fuCommit.getTotalError());
        assertEquals(1, engine2.committer.getReadCallCount());
        assertEquals(0, engine2.committer.getInitializeCallCount());
        List<A03CountingConsumerFactory.PollRecord> fuPolled =
                assertPolledSlicesWithin("T06-e2-polls", engine2.factory,
                        A03TestMessages.TOPIC_T06, qInitial, qFinal, "916101");
        assertEquals(1, fuPolled.size(), "T06 new engine poll must contain only FU record");

        A03IndependentSnapshotVerifier.DbSnapshot finalSnapshot =
                readSnapshotAgainstLedger("T06-final", ledger);
        assertEquals(qFinal, finalSnapshot.getNextOffset());
        assertRowCounts("T06-final", finalSnapshot, 12, 1, 1, 2, 4, 4);
        assertCumulativeCounts("T06-final", finalSnapshot, 2, 1, 3);

        closeAndVerifyClosed("T06-e2", engine2);
        A03IndependentSnapshotVerifier.DbSnapshot afterFinalClose =
                readSnapshotAgainstLedger("T06-after-final-close", ledger);
        assertEquals(qFinal, afterFinalClose.getNextOffset());
        assertRowCounts("T06-after-final-close", afterFinalClose, 12, 1, 1, 2, 4, 4);
        evidence.append("T06_result p=").append(p).append(" qInitial=").append(qInitial)
                .append(" qFinal=").append(qFinal)
                .append(" rows=").append(finalSnapshot.totalStatRows()).append('\n');
    }

    @Test
    @Order(7)
    @Timeout(30)
    @EnabledIfSystemProperty(named = "a03it.enabled", matches = "true")
    void t07RecoveryReadFiniteFailuresThenResumeAndCommit() {
        A03RunFailureGuard.assertHealthy("t07");
        long p = produceCompactBatch("T07", A03TestMessages.TOPIC_T07,
                917001L, 917002L, 917003L);
        long q = p + 3;
        resetAndPreseed(A03TestMessages.TASK_T07, A03TestMessages.TOPIC_T07, p);
        A03ExpectedLedger ledger = buildLedgerForTopic(A03TestMessages.TASK_T07,
                A03TestMessages.TOPIC_T07, p, 917001L, 917002L, 917003L);
        readBaseline("T07-baseline", ledger, p);

        EngineBundle bundle = createEngine("T07", A03TestMessages.TASK_T07,
                A03TestMessages.TOPIC_T07, 3);
        assertEngineOpenedAt("T07-open", bundle, p,
                KafkaStatsConsumerEngine.State.READY, 3);
        advanceFlushInterval(bundle);

        int writesBase = faultInterceptor.writeCount();
        bundle.committer.armRecoveryReadFailures(2);
        FaultCallback fault = new FaultCallback("T07", bundle, ledger, p, 2, false);
        fault.install();
        A03ExpectedLedger.BatchPlan failedPlan = triggerFaultBatch("T07", bundle, fault);

        assertEquals(1, fault.getTriggerCount());
        assertEquals(8, failedPlan.getWrites().size());
        assertTrue(failedPlan.getValidCount() >= 1);
        assertEquals(writesBase + 2, faultInterceptor.writeCount());
        List<A03MyBatisFaultInterceptor.WriteEvent> writes = faultInterceptor.getWrites();
        assertWritesMatchPlan("T07-failed-prefix", failedPlan, writes, writesBase, 2);
        assertEquals(Arrays.asList(A03ExpectedLedger.STMT_CAS,
                        A03ExpectedLedger.STMT_CUMULATIVE),
                statementIds(writes, writesBase, 2));
        String txSid = writes.get(writesBase).getConnectionSid();

        assertFailedCommit("T07", bundle, failedPlan, "InjectedFaultException", p);
        assertTrue(bundle.engine.isOpen());
        assertEquals(KafkaStatsConsumerEngine.State.RECOVERING, bundle.engine.getState(),
                "T07 must remain RECOVERING after first injected recovery read failure");
        assertEquals(p, bundle.engine.getCurrentOffset());
        assertEquals(2, bundle.committer.getReadCallCount(),
                "T07 must record open read plus first failed recovery read");
        assertEquals(1, bundle.committer.getInjectedReadFailureCount());
        A03CommitBoundaryCommitter.CallRecord read2 = bundle.committer.getLastRead();
        assertTrue(read2.isInjected());
        assertTrue(read2.isFailed());
        assertEquals("InjectedRecoveryReadException", read2.getExceptionClass());
        assertNull(read2.getReturnedOffset());
        assertEquals(Collections.singletonList(RETRY_BACKOFF_MS), bundle.sleeper.getSleeps());
        assertEquals(0, bundle.committer.getInitializeCallCount());
        assertEquals(0, bundle.committer.getPostCommitHookInvocationCount());
        A03IndependentSnapshotVerifier.DbSnapshot rollbackSnapshot =
                readSnapshotAgainstLedger("T07-after-rollback", ledger);
        verifier.assertBaseline("T07-rollback-baseline", rollbackSnapshot, p);
        assertNotEquals(txSid, rollbackSnapshot.getSid());

        int pollsBefore2 = session(bundle).pollCount();
        int writesBefore2 = faultInterceptor.writeCount();
        int parsesBefore2 = bundle.parser.getTotalCalls();
        int commitsBefore2 = bundle.committer.getCommitCallCount();
        bundle.engine.processOnce();
        assertEquals(KafkaStatsConsumerEngine.State.RECOVERING, bundle.engine.getState());
        assertEquals(p, bundle.engine.getCurrentOffset());
        assertEquals(3, bundle.committer.getReadCallCount());
        assertEquals(2, bundle.committer.getInjectedReadFailureCount());
        A03CommitBoundaryCommitter.CallRecord read3 = bundle.committer.getLastRead();
        assertTrue(read3.isInjected());
        assertTrue(read3.isFailed());
        assertEquals("InjectedRecoveryReadException", read3.getExceptionClass());
        assertEquals(Arrays.asList(RETRY_BACKOFF_MS, RETRY_BACKOFF_MS),
                bundle.sleeper.getSleeps());
        assertEquals(pollsBefore2, session(bundle).pollCount(),
                "T07 must not poll while recovery read keeps failing");
        assertEquals(writesBefore2, faultInterceptor.writeCount());
        assertEquals(parsesBefore2, bundle.parser.getTotalCalls());
        assertEquals(commitsBefore2, bundle.committer.getCommitCallCount());

        int pollsBefore3 = session(bundle).pollCount();
        int writesBefore3 = faultInterceptor.writeCount();
        int parsesBefore3 = bundle.parser.getTotalCalls();
        int commitsBefore3 = bundle.committer.getCommitCallCount();
        bundle.engine.processOnce();
        assertEquals(KafkaStatsConsumerEngine.State.READY, bundle.engine.getState(),
                "T07 must return to READY after recovery read succeeds");
        assertEquals(p, bundle.engine.getCurrentOffset());
        assertEquals(4, bundle.committer.getReadCallCount());
        assertEquals(2, bundle.committer.getInjectedReadFailureCount());
        A03CommitBoundaryCommitter.CallRecord read4 = bundle.committer.getLastRead();
        assertTrue(read4.isSucceeded());
        assertFalse(read4.isFailed());
        assertFalse(read4.isInjected());
        assertEquals(p, read4.getReturnedOffset().longValue());
        assertEquals(Arrays.asList(RETRY_BACKOFF_MS, RETRY_BACKOFF_MS),
                bundle.sleeper.getSleeps());
        assertEquals(pollsBefore3, session(bundle).pollCount());
        assertEquals(writesBefore3, faultInterceptor.writeCount());
        assertEquals(parsesBefore3, bundle.parser.getTotalCalls());
        assertEquals(commitsBefore3, bundle.committer.getCommitCallCount());
        assertEquals(p, lastSeekOffset(session(bundle)),
                "T07 recovery must seek back to committed P");

        faultInterceptor.setCallback(null);
        int rounds = 0;
        while (ledger.expectedNextOffset() < q && rounds < MAX_BATCH_ROUNDS) {
            processOnceAndVerifyCommittedBatch("T07-retry-" + rounds, bundle, ledger);
            rounds++;
        }
        assertEquals(q, ledger.expectedNextOffset());
        assertEquals(q, bundle.engine.getCurrentOffset());
        assertEquals(KafkaStatsConsumerEngine.State.READY, bundle.engine.getState());
        int failedSliceSize = failedPlan.getOffsets().size();
        bundle.parser.assertCounts(failedSliceSize + 3,
                failedPlan.getValidCount() + 2, failedPlan.getInvalidCount() + 1);
        assertTrackedParserCounts("T07-final-parser", bundle);
        assertEquals(4, bundle.committer.getReadCallCount());
        assertEquals(2, bundle.committer.getInjectedReadFailureCount());
        assertEquals(Arrays.asList(RETRY_BACKOFF_MS, RETRY_BACKOFF_MS, RETRY_BACKOFF_MS),
                bundle.sleeper.getSleeps(),
                "T07 recovery failures back off twice and replay backs off once more");
        assertEquals(0, bundle.committer.getInitializeCallCount());
        assertEquals(0, bundle.committer.getPostCommitHookInvocationCount());
        assertCommitChainAfterFailure("T07-commits", bundle.committer, p, failedPlan, q);
        assertEquals(1, countCommitFailures(bundle.committer),
                "T07 must have exactly one failed commit");

        A03IndependentSnapshotVerifier.DbSnapshot finalSnapshot =
                readSnapshotAgainstLedger("T07-final", ledger);
        assertEquals(q, finalSnapshot.getNextOffset());
        assertRowCounts("T07-final", finalSnapshot, 7, 1, 1, 1, 2, 2);
        assertCumulativeCounts("T07-final", finalSnapshot, 1, 1, 2);
        assertNotEquals(txSid, finalSnapshot.getSid());
        evidence.append("T07_result p=").append(p).append(" q=").append(q)
                .append(" sliceOffsets=").append(failedPlan.getOffsets())
                .append(" injectedReadFailures=")
                .append(bundle.committer.getInjectedReadFailureCount())
                .append(" sleeps=").append(bundle.sleeper.getSleeps()).append('\n');
    }

    @Test
    @Order(8)
    @Timeout(30)
    @EnabledIfSystemProperty(named = "a03it.enabled", matches = "true")
    void t08SerialT08ARollbackRetryRestartThenT08BNewEngineResume() {
        A03RunFailureGuard.assertHealthy("t08");
        long pA = produceCompactBatch("T08A", A03TestMessages.TOPIC_T08,
                918101L, 918102L, 918103L);
        long qA = pA + 3;
        resetAndPreseed(A03TestMessages.TASK_T08A, A03TestMessages.TOPIC_T08, pA);
        A03ExpectedLedger ledgerA = buildLedgerForTopic(A03TestMessages.TASK_T08A,
                A03TestMessages.TOPIC_T08, pA, 918101L, 918102L, 918103L);
        readBaseline("T08A-baseline", ledgerA, pA);

        EngineBundle engineA = createEngine("T08A-e1", A03TestMessages.TASK_T08A,
                A03TestMessages.TOPIC_T08, 3);
        assertEngineOpenedAt("T08A-e1-open", engineA, pA,
                KafkaStatsConsumerEngine.State.READY, 3);
        advanceFlushInterval(engineA);

        int writesBaseA = faultInterceptor.writeCount();
        FaultCallback faultA = new FaultCallback("T08A", engineA, ledgerA, pA, 2, false);
        faultA.install();
        A03ExpectedLedger.BatchPlan failedPlanA = triggerFaultBatch("T08A", engineA, faultA);
        assertEquals(1, faultA.getTriggerCount());
        assertEquals(8, failedPlanA.getWrites().size());
        assertTrue(failedPlanA.getValidCount() >= 1);
        assertEquals(writesBaseA + 2, faultInterceptor.writeCount());
        List<A03MyBatisFaultInterceptor.WriteEvent> writesA = faultInterceptor.getWrites();
        assertWritesMatchPlan("T08A-failed-prefix", failedPlanA, writesA, writesBaseA, 2);
        assertEquals(Arrays.asList(A03ExpectedLedger.STMT_CAS,
                        A03ExpectedLedger.STMT_CUMULATIVE),
                statementIds(writesA, writesBaseA, 2));
        String txSidA = writesA.get(writesBaseA).getConnectionSid();

        assertFailedCommit("T08A", engineA, failedPlanA, "InjectedFaultException", pA);
        assertRecoveredAfterRollback("T08A", engineA, pA);
        assertEquals(0, engineA.committer.getInjectedReadFailureCount());
        assertTrue(engineA.sleeper.getSleeps().isEmpty());
        A03IndependentSnapshotVerifier.DbSnapshot rollbackA =
                readSnapshotAgainstLedger("T08A-after-rollback", ledgerA);
        verifier.assertBaseline("T08A-rollback-baseline", rollbackA, pA);
        assertNotEquals(txSidA, rollbackA.getSid());

        faultInterceptor.setCallback(null);
        int roundsA = 0;
        while (ledgerA.expectedNextOffset() < qA && roundsA < MAX_BATCH_ROUNDS) {
            processOnceAndVerifyCommittedBatch("T08A-retry-" + roundsA, engineA, ledgerA);
            roundsA++;
        }
        assertEquals(qA, ledgerA.expectedNextOffset());
        assertEquals(KafkaStatsConsumerEngine.State.READY, engineA.engine.getState());
        assertEquals(qA, engineA.engine.getCurrentOffset());
        int failedSliceSizeA = failedPlanA.getOffsets().size();
        engineA.parser.assertCounts(failedSliceSizeA + 3,
                failedPlanA.getValidCount() + 2, failedPlanA.getInvalidCount() + 1);
        assertTrackedParserCounts("T08A-final-parser", engineA);
        assertEquals(0, engineA.committer.getInjectedReadFailureCount());
        assertEquals(Collections.singletonList(RETRY_BACKOFF_MS),
                engineA.sleeper.getSleeps(),
                "T08A replay after rollback must back off once");
        assertEquals(0, engineA.committer.getInitializeCallCount());
        assertEquals(0, engineA.committer.getPostCommitHookInvocationCount());
        assertCommitChainAfterFailure("T08A-commits", engineA.committer, pA, failedPlanA, qA);
        List<A03CountingConsumerFactory.PollRecord> pollsA =
                assertPolledSlicesWithin("T08A-all-polls", engineA.factory,
                        A03TestMessages.TOPIC_T08, pA, qA, "9181");
        assertFalse(pollsA.isEmpty(), "T08A must poll its own offset range");
        A03IndependentSnapshotVerifier.DbSnapshot snapshotA =
                readSnapshotAgainstLedger("T08A-final", ledgerA);
        assertEquals(qA, snapshotA.getNextOffset());
        assertRowCounts("T08A-final", snapshotA, 7, 1, 1, 1, 2, 2);
        assertCumulativeCounts("T08A-final", snapshotA, 1, 1, 2);

        closeAndVerifyClosed("T08A-e1", engineA);
        assertSnapshotUnchanged("T08A-after-close", ledgerA, 7, 1, 1, 1, 2, 2);

        EngineBundle engineA2 = createEngine("T08A-e2", A03TestMessages.TASK_T08A,
                A03TestMessages.TOPIC_T08, 3);
        assertNotSame(engineA.factory, engineA2.factory);
        assertEngineOpenedAt("T08A-e2-open", engineA2, qA,
                KafkaStatsConsumerEngine.State.WAITING_END, 3);
        int pollsBeforeA2 = session(engineA2).pollCount();
        int writesBeforeA2 = faultInterceptor.writeCount();
        int commitsBeforeA2 = engineA2.committer.getCommitCallCount();
        engineA2.engine.processOnce();
        assertEquals(KafkaStatsConsumerEngine.State.WAITING_END, engineA2.engine.getState());
        assertEquals(qA, engineA2.engine.getCurrentOffset());
        assertEquals(pollsBeforeA2, session(engineA2).pollCount(),
                "T08A restart at end must not poll");
        assertEquals(writesBeforeA2, faultInterceptor.writeCount(),
                "T08A restart at end must not write");
        assertEquals(commitsBeforeA2, engineA2.committer.getCommitCallCount());
        assertEquals(0, engineA2.parser.getTotalCalls());
        assertEquals(Collections.singletonList(POLL_TIMEOUT_MS),
                engineA2.sleeper.getSleeps());
        assertSnapshotUnchanged("T08A-after-restart", ledgerA, 7, 1, 1, 1, 2, 2);
        closeAndVerifyClosed("T08A-e2", engineA2);
        assertSnapshotUnchanged("T08A-after-restart-close", ledgerA, 7, 1, 1, 1, 2, 2);

        // Only after T08A consumer closure is confirmed do we produce T08B messages.
        List<A03TestMessages.Message> messagesB = A03TestMessages.compactMessages(
                A03TestMessages.TOPIC_T08, 918201L, 918202L, 918203L);
        List<A03FixtureProducer.Receipt> receiptsB = producer.sendBatch(messagesB);
        assertReceipts("T08B", A03TestMessages.TOPIC_T08, receiptsB, 3);
        long pB = receiptsB.get(0).getOffset();
        long qB = receiptsB.get(2).getOffset() + 1;
        assertEquals(qA, pB, "T08B first offset must equal T08A range end");
        assertEquals(pB + 3, qB, "T08B receipts must be contiguous");
        resetAndPreseed(A03TestMessages.TASK_T08B, A03TestMessages.TOPIC_T08, pB);
        A03ExpectedLedger ledgerB = buildLedger(A03TestMessages.TASK_T08B,
                A03TestMessages.TOPIC_T08, pB, receiptsB);
        readBaseline("T08B-baseline", ledgerB, pB);
        assertSnapshotUnchanged("T08A-before-T08B", ledgerA, 7, 1, 1, 1, 2, 2);

        EngineBundle engineB = createEngine("T08B-e1", A03TestMessages.TASK_T08B,
                A03TestMessages.TOPIC_T08, 3);
        assertEngineOpenedAt("T08B-e1-open", engineB, pB,
                KafkaStatsConsumerEngine.State.READY, 3);
        advanceFlushInterval(engineB);
        int writesBaseB = faultInterceptor.writeCount();
        FaultCallback faultB = new FaultCallback("T08B", engineB, ledgerB, pB, 0, true);
        faultB.install();
        A03ExpectedLedger.BatchPlan failedPlanB = triggerFaultBatch("T08B", engineB, faultB);
        assertEquals(1, faultB.getTriggerCount());
        assertEquals(8, failedPlanB.getWrites().size());
        assertTrue(failedPlanB.getValidCount() >= 1);
        assertEquals(pB, failedPlanB.getOldOffset());
        assertEquals(writesBaseB + 8, faultInterceptor.writeCount());
        List<A03MyBatisFaultInterceptor.WriteEvent> writesB = faultInterceptor.getWrites();
        assertWritesMatchPlan("T08B-all-writes", failedPlanB, writesB, writesBaseB,
                failedPlanB.getWrites().size());
        assertEquals(failedPlanB.getExpectedStatementIds(),
                statementIds(writesB, writesBaseB, 8));
        String txSidB = writesB.get(writesBaseB).getConnectionSid();
        for (int i = 0; i < 8; i++) {
            assertEquals(txSidB, writesB.get(writesBaseB + i).getConnectionSid());
        }
        A03IndependentSnapshotVerifier.DbSnapshot inTxB = faultB.getInTxSnapshot();
        assertNotNull(inTxB, "T08B must capture in-transaction snapshot before throwing");
        assertFalse(inTxB.isNewPhysicalConnection());
        assertFalse(inTxB.isReadOnlyTransaction());
        assertEquals(txSidB, inTxB.getSid());
        assertEquals(failedPlanB.getNewOffset(), inTxB.getNextOffset());
        assertRowCounts("T08B-in-tx", inTxB, 7, 1, 1, 1, 2, 2);
        assertCumulativeCounts("T08B-in-tx", inTxB, failedPlanB.getBatchSuccess(),
                failedPlanB.getBatchError(),
                failedPlanB.getBatchSuccess() + failedPlanB.getBatchError());
        verifier.assertRowsMatch("T08B-in-tx-ledger", inTxB,
                ledgerB.batchExpectedSnapshot(failedPlanB, failedPlanB.getNewOffset()));

        assertFailedCommit("T08B", engineB, failedPlanB, "InjectedFaultException", pB);
        assertRecoveredAfterRollback("T08B", engineB, pB);
        assertEquals(0, engineB.committer.getInjectedReadFailureCount());
        assertTrue(engineB.sleeper.getSleeps().isEmpty());
        List<A03CountingConsumerFactory.PollRecord> pollsBFailed =
                assertPolledSlicesWithin("T08B-failed-polls", engineB.factory,
                        A03TestMessages.TOPIC_T08, pB, qB, "9182");
        assertFalse(pollsBFailed.isEmpty(), "T08B failed engine must poll its own range");
        A03IndependentSnapshotVerifier.DbSnapshot rollbackB =
                readSnapshotAgainstLedger("T08B-after-rollback", ledgerB);
        verifier.assertBaseline("T08B-rollback-baseline", rollbackB, pB);
        assertNotEquals(txSidB, rollbackB.getSid());
        assertNotEquals(inTxB.getSid(), rollbackB.getSid());
        assertSnapshotUnchanged("T08A-during-T08B-failure", ledgerA, 7, 1, 1, 1, 2, 2);

        closeAndVerifyClosed("T08B-e1", engineB);
        assertSnapshotUnchanged("T08B-after-close-rollback", ledgerB, 0, 0, 0, 0, 0, 0);
        assertSnapshotUnchanged("T08A-after-T08B-close", ledgerA, 7, 1, 1, 1, 2, 2);

        EngineBundle engineB2 = createEngine("T08B-e2", A03TestMessages.TASK_T08B,
                A03TestMessages.TOPIC_T08, 3);
        assertNotSame(engineB.factory, engineB2.factory);
        assertEngineOpenedAt("T08B-e2-open", engineB2, pB,
                KafkaStatsConsumerEngine.State.READY, 3);
        advanceFlushInterval(engineB2);
        int roundsB = 0;
        while (ledgerB.expectedNextOffset() < qB && roundsB < MAX_BATCH_ROUNDS) {
            processOnceAndVerifyCommittedBatch("T08B-retry-" + roundsB, engineB2, ledgerB);
            roundsB++;
        }
        assertEquals(qB, ledgerB.expectedNextOffset());
        assertEquals(qB, engineB2.engine.getCurrentOffset());
        assertEquals(KafkaStatsConsumerEngine.State.READY, engineB2.engine.getState());
        engineB2.parser.assertCounts(3, 2, 1);
        assertTrackedParserCounts("T08B-e2-parser", engineB2);
        assertTrue(engineB2.sleeper.getSleeps().isEmpty(),
                "T08B fresh engine must commit without replay backoff");
        assertSuccessfulCommitChain("T08B-e2-commits", engineB2.committer, pB, qB);
        List<A03CountingConsumerFactory.PollRecord> pollsB =
                assertPolledSlicesWithin("T08B-restart-polls", engineB2.factory,
                        A03TestMessages.TOPIC_T08, pB, qB, "9182");
        assertFalse(pollsB.isEmpty(), "T08B new engine must poll its own range");
        A03IndependentSnapshotVerifier.DbSnapshot snapshotB =
                readSnapshotAgainstLedger("T08B-final", ledgerB);
        assertEquals(qB, snapshotB.getNextOffset());
        assertRowCounts("T08B-final", snapshotB, 7, 1, 1, 1, 2, 2);
        assertCumulativeCounts("T08B-final", snapshotB, 1, 1, 2);
        assertSnapshotUnchanged("T08A-after-T08B-success", ledgerA, 7, 1, 1, 1, 2, 2);
        closeAndVerifyClosed("T08B-e2", engineB2);
        assertSnapshotUnchanged("T08B-after-restart-close", ledgerB, 7, 1, 1, 1, 2, 2);
        assertSnapshotUnchanged("T08A-after-T08B-restart-close", ledgerA,
                7, 1, 1, 1, 2, 2);

        EngineBundle engineB3 = createEngine("T08B-e3", A03TestMessages.TASK_T08B,
                A03TestMessages.TOPIC_T08, 3);
        assertNotSame(engineB2.factory, engineB3.factory);
        assertEngineOpenedAt("T08B-e3-open", engineB3, qB,
                KafkaStatsConsumerEngine.State.WAITING_END, 3);
        int pollsBeforeB3 = session(engineB3).pollCount();
        int writesBeforeB3 = faultInterceptor.writeCount();
        int commitsBeforeB3 = engineB3.committer.getCommitCallCount();
        engineB3.engine.processOnce();
        assertEquals(KafkaStatsConsumerEngine.State.WAITING_END, engineB3.engine.getState());
        assertEquals(qB, engineB3.engine.getCurrentOffset());
        assertEquals(pollsBeforeB3, session(engineB3).pollCount(),
                "T08B third instance at end must not poll");
        assertEquals(writesBeforeB3, faultInterceptor.writeCount(),
                "T08B third instance at end must not write");
        assertEquals(commitsBeforeB3, engineB3.committer.getCommitCallCount());
        assertEquals(0, engineB3.parser.getTotalCalls());
        assertEquals(Collections.singletonList(POLL_TIMEOUT_MS),
                engineB3.sleeper.getSleeps());
        assertSnapshotUnchanged("T08B-after-third-restart", ledgerB,
                7, 1, 1, 1, 2, 2);
        assertSnapshotUnchanged("T08A-after-T08B-third-restart", ledgerA,
                7, 1, 1, 1, 2, 2);
        closeAndVerifyClosed("T08B-e3", engineB3);

        evidence.append("T08_result pA=").append(pA).append(" qA=").append(qA)
                .append(" pB=").append(pB).append(" qB=").append(qB)
                .append(" t08aRows=").append(snapshotA.totalStatRows())
                .append(" t08bRows=").append(snapshotB.totalStatRows()).append('\n');
    }

    private void assertRealTransactionProxy() {
        assertTrue(AopUtils.isAopProxy(batchService),
                "KafkaStatsBatchService must be a real Spring proxy");
        assertTrue(batchService instanceof Advised,
                "KafkaStatsBatchService proxy must implement Advised");
        Advised advised = (Advised) batchService;
        Object target;
        try {
            target = advised.getTargetSource().getTarget();
        } catch (Exception e) {
            throw new AssertionError("Failed to resolve proxy target", e);
        }
        assertNotNull(target, "Proxy target is null");
        assertTrue(target instanceof KafkaStatsBatchService,
                "Proxy target must be KafkaStatsBatchService");
        assertEquals(KafkaStatsBatchService.class, target.getClass(),
                "Proxy target must be the real service class");
        assertNotEquals(KafkaStatsBatchService.class, batchService.getClass(),
                "Proxy class must differ from target class");
        boolean hasTransactionInterceptor = false;
        for (Advisor advisor : advised.getAdvisors()) {
            if (advisor.getAdvice() instanceof TransactionInterceptor) {
                hasTransactionInterceptor = true;
            }
        }
        assertTrue(hasTransactionInterceptor,
                "Proxy advisors must include TransactionInterceptor");
        try {
            Method commitBatch = KafkaStatsBatchService.class.getMethod("commitBatch",
                    String.class, String.class, int.class, long.class, long.class,
                    KafkaBatchAggregationResult.class);
            TransactionAttributeSource attributeSource =
                    new AnnotationTransactionAttributeSource();
            TransactionAttribute attribute = attributeSource.getTransactionAttribute(
                    commitBatch, KafkaStatsBatchService.class);
            assertNotNull(attribute, "commitBatch must declare @Transactional");
            assertEquals(TransactionDefinition.PROPAGATION_REQUIRED,
                    attribute.getPropagationBehavior(), "Propagation must be REQUIRED");
            assertTrue(attribute.rollbackOn(new Exception("probe")),
                    "rollbackFor must cover Exception");
            assertTrue(attribute.rollbackOn(new RuntimeException("probe")),
                    "rollbackFor must cover RuntimeException");
        } catch (NoSuchMethodException e) {
            throw new AssertionError("KafkaStatsBatchService.commitBatch signature mismatch", e);
        }
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive(),
                "No active transaction at proxy assertion time");
        evidence.append("transaction_proxy=verified,advice=TransactionInterceptor,"
                + "propagation=REQUIRED,rollbackFor=Exception\n");
    }

    private EngineBundle createEngine(String label, String taskCode, String topic, int batchSize) {
        KafkaStatsProperties properties = new KafkaStatsProperties();
        properties.setClientId("A03TR01-" + label + "-" + runId);
        properties.setPollTimeoutMs(POLL_TIMEOUT_MS);
        properties.setAlarmIntervalSeconds(60L);
        properties.setRetryBackoffMs(RETRY_BACKOFF_MS);
        Map<String, Object> clientProperties = new HashMap<>(kafkaConfig.copyClientProperties());
        if (clientProperties.containsKey(ConsumerConfig.GROUP_ID_CONFIG)) {
            throw new AssertionError("Kafka client properties must not contain group.id");
        }
        clientProperties.put(ConsumerConfig.ALLOW_AUTO_CREATE_TOPICS_CONFIG, Boolean.FALSE);
        A03CountingConsumerFactory factory = new A03CountingConsumerFactory(label);
        A03CountingParser parser = new A03CountingParser(objectMapper);
        A03CommitBoundaryCommitter committer =
                new A03CommitBoundaryCommitter(batchService);
        RecordingSleeper sleeper = new RecordingSleeper();
        FakeMonotonicClock monotonicClock = new FakeMonotonicClock();
        KafkaStatsConsumerEngine engine = new KafkaStatsConsumerEngine(taskCode, topic,
                batchSize, FLUSH_INTERVAL_SECONDS, clientProperties, properties, factory,
                committer, parser, new KafkaBatchAggregator(), Clock.systemUTC(),
                monotonicClock, sleeper);
        EngineBundle bundle = new EngineBundle(label, taskCode, topic, factory, parser,
                committer, sleeper, monotonicClock, engine);
        engines.add(engine);
        return bundle;
    }

    private void advanceFlushInterval(EngineBundle bundle) {
        advanceSeconds(bundle, FLUSH_INTERVAL_SECONDS);
    }

    private void advanceSeconds(EngineBundle bundle, long seconds) {
        bundle.clock.advanceSeconds(seconds);
    }

    private void resetAndPreseed(String taskCode, String topic, long baselineOffset) {
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive(),
                "Fixture reset must run outside a Spring transaction");
        jdbcTemplate.update("DELETE FROM CDC_STATS_CUMULATIVE_OVERVIEW WHERE TASK_CODE = ?",
                taskCode);
        jdbcTemplate.update("DELETE FROM CDC_STATS_DAILY_OVERVIEW WHERE TASK_CODE = ?",
                taskCode);
        jdbcTemplate.update("DELETE FROM CDC_STATS_HOURLY_OVERVIEW WHERE TASK_CODE = ?",
                taskCode);
        jdbcTemplate.update("DELETE FROM CDC_STATS_DIM_CUMULATIVE WHERE TASK_CODE = ?",
                taskCode);
        jdbcTemplate.update("DELETE FROM CDC_STATS_DIM_DAILY WHERE TASK_CODE = ?",
                taskCode);
        jdbcTemplate.update("DELETE FROM CDC_STATS_KAFKA_OFFSET "
                        + "WHERE TASK_CODE = ? AND TOPIC_NAME = ? AND PARTITION_ID = ?",
                taskCode, topic, 0);
        int inserted = jdbcTemplate.update(
                "INSERT INTO CDC_STATS_KAFKA_OFFSET ("
                        + "TASK_CODE, TOPIC_NAME, PARTITION_ID, NEXT_OFFSET, CREATE_TIME, UPDATE_TIME"
                        + ") SELECT ?, ?, ?, ?, SYSDATE, SYSDATE FROM DUAL WHERE NOT EXISTS ("
                        + "SELECT 1 FROM CDC_STATS_KAFKA_OFFSET "
                        + "WHERE TASK_CODE = ? AND TOPIC_NAME = ? AND PARTITION_ID = ?)",
                taskCode, topic, 0, baselineOffset, taskCode, topic, 0);
        assertEquals(1, inserted, "Preseed offset insert must affect exactly one row");
        Long stored = batchService.readNextOffset(taskCode, topic, 0);
        assertNotNull(stored, "Preseed offset row not readable");
        assertEquals(baselineOffset, stored.longValue(),
                "Preseed offset must equal P");
        assertFalse(TransactionSynchronizationManager.isActualTransactionActive(),
                "Fixture reset must not leave a transaction active");
        evidence.append("fixture_reset task=").append(taskCode)
                .append(" topic=").append(topic)
                .append(" baseline=").append(baselineOffset).append('\n');
    }

    private long produceCompactBatch(String label, String topic,
                                     long businessOffset1, long businessOffset2,
                                     long businessOffset3) {
        List<A03TestMessages.Message> messages = A03TestMessages.compactMessages(
                topic, businessOffset1, businessOffset2, businessOffset3);
        List<A03FixtureProducer.Receipt> receipts = producer.sendBatch(messages);
        assertReceipts(label, topic, receipts, 3);
        long p = receipts.get(0).getOffset();
        assertEquals(p + 3, receipts.get(2).getOffset() + 1,
                label + ": compact receipts must be contiguous");
        evidence.append(label).append("_produced offsets=[")
                .append(receipts.get(0).getOffset()).append(',')
                .append(receipts.get(1).getOffset()).append(',')
                .append(receipts.get(2).getOffset()).append("]\n");
        return p;
    }

    private A03ExpectedLedger buildLedgerForTopic(String taskCode, String topic,
                                                  long baselineOffset,
                                                  long businessOffset1, long businessOffset2,
                                                  long businessOffset3) {
        A03ExpectedLedger ledger = new A03ExpectedLedger(taskCode, topic);
        ledger.setBaselineOffset(baselineOffset);
        ledger.registerMessage(baselineOffset,
                A03TestMessages.compactMessages(topic, businessOffset1,
                        businessOffset2, businessOffset3).get(0));
        ledger.registerMessage(baselineOffset + 1,
                A03TestMessages.compactMessages(topic, businessOffset1,
                        businessOffset2, businessOffset3).get(1));
        ledger.registerMessage(baselineOffset + 2,
                A03TestMessages.compactMessages(topic, businessOffset1,
                        businessOffset2, businessOffset3).get(2));
        return ledger;
    }

    private A03ExpectedLedger buildLedger(String taskCode, String topic,
                                          long baselineOffset,
                                          List<A03FixtureProducer.Receipt> receipts) {
        A03ExpectedLedger ledger = new A03ExpectedLedger(taskCode, topic);
        ledger.setBaselineOffset(baselineOffset);
        for (A03FixtureProducer.Receipt receipt : receipts) {
            assertEquals(topic, receipt.getTopic(), "Receipt topic mismatch");
            assertEquals(0, receipt.getPartition(), "Receipt partition mismatch");
            ledger.registerMessage(receipt.getOffset(), receipt.getMessage());
        }
        return ledger;
    }

    private void assertReceipts(String label, String topic,
                                List<A03FixtureProducer.Receipt> receipts,
                                int expectedCount) {
        assertEquals(expectedCount, receipts.size(),
                label + ": unexpected receipt count");
        long firstOffset = receipts.get(0).getOffset();
        for (int i = 0; i < receipts.size(); i++) {
            A03FixtureProducer.Receipt receipt = receipts.get(i);
            assertNotNull(receipt.getMessage(), label + ": null receipt message");
            assertEquals(topic, receipt.getTopic(), label + ": receipt topic mismatch");
            assertEquals(0, receipt.getPartition(), label + ": receipt partition must be 0");
            assertEquals(firstOffset + i, receipt.getOffset(),
                    label + ": receipt offsets must be contiguous at index " + i);
            assertEquals(topic, receipt.getMessage().getTopic(),
                    label + ": message topic mismatch");
        }
    }

    private A03IndependentSnapshotVerifier.DbSnapshot readBaseline(String label,
                                                                   A03ExpectedLedger ledger,
                                                                   long expectedNextOffset) {
        A03IndependentSnapshotVerifier.DbSnapshot snapshot = verifier.readSnapshot(
                ledger.getTaskCode(), ledger.getTopic());
        verifier.assertBaseline(label, snapshot, expectedNextOffset);
        verifier.assertSnapshotMatches(label + "-ledger", snapshot,
                ledger.expectedSnapshot());
        evidence.append(label).append(" nextOffset=").append(snapshot.getNextOffset())
                .append(" rows=").append(snapshot.totalStatRows())
                .append(" sid=").append(snapshot.getSid()).append('\n');
        return snapshot;
    }

    private A03IndependentSnapshotVerifier.DbSnapshot readSnapshotAgainstLedger(
            String label, A03ExpectedLedger ledger) {
        A03IndependentSnapshotVerifier.DbSnapshot snapshot = verifier.readSnapshot(
                ledger.getTaskCode(), ledger.getTopic());
        verifier.assertSnapshotMatches(label, snapshot, ledger.expectedSnapshot());
        evidence.append(label).append(" nextOffset=").append(snapshot.getNextOffset())
                .append(" rows=").append(snapshot.totalStatRows())
                .append(" sid=").append(snapshot.getSid()).append('\n');
        return snapshot;
    }

    private void assertSnapshotUnchanged(String label, A03ExpectedLedger ledger,
                                         int totalRows, int cumulativeRows, int dailyRows,
                                         int hourlyRows, int dimCumulativeRows,
                                         int dimDailyRows) {
        A03IndependentSnapshotVerifier.DbSnapshot snapshot =
                readSnapshotAgainstLedger(label, ledger);
        assertRowCounts(label, snapshot, totalRows, cumulativeRows, dailyRows, hourlyRows,
                dimCumulativeRows, dimDailyRows);
    }

    private void assertRowCounts(String label,
                                 A03IndependentSnapshotVerifier.DbSnapshot snapshot,
                                 int totalRows, int cumulativeRows, int dailyRows,
                                 int hourlyRows, int dimCumulativeRows, int dimDailyRows) {
        assertEquals(totalRows, snapshot.totalStatRows(), label + ": total stat rows");
        assertEquals(cumulativeRows, snapshot.getCumulativeRows().size(),
                label + ": cumulative rows");
        assertEquals(dailyRows, snapshot.getDailyRows().size(), label + ": daily rows");
        assertEquals(hourlyRows, snapshot.getHourlyRows().size(), label + ": hourly rows");
        assertEquals(dimCumulativeRows, snapshot.getDimCumulativeRows().size(),
                label + ": dim cumulative rows");
        assertEquals(dimDailyRows, snapshot.getDimDailyRows().size(),
                label + ": dim daily rows");
    }

    private void assertCumulativeCounts(String label,
                                        A03IndependentSnapshotVerifier.DbSnapshot snapshot,
                                        long success, long error, long total) {
        assertEquals(1, snapshot.getCumulativeRows().size(),
                label + ": expected exactly one cumulative row");
        A03IndependentSnapshotVerifier.CumulativeRow row =
                snapshot.getCumulativeRows().get(0);
        assertEquals(success, row.getSuccessCount(), label + ": cumulative success");
        assertEquals(error, row.getErrorCount(), label + ": cumulative error");
        assertEquals(total, row.getTotalCount(), label + ": cumulative total");
        assertNull(row.getLastBatchId(), label + ": LAST_BATCH_ID must stay null");
        assertNotNull(row.getCreateTime(), label + ": cumulative create time");
        assertNotNull(row.getUpdateTime(), label + ": cumulative update time");
    }

    private void assertEngineOpenedAt(String label, EngineBundle bundle,
                                      long expectedOffset,
                                      KafkaStatsConsumerEngine.State expectedState,
                                      int batchSize) {
        bundle.engine.open();
        assertTrue(bundle.engine.isOpen(), label + ": engine consumer must be open");
        assertEquals(expectedState, bundle.engine.getState(), label + ": state after open");
        assertEquals(expectedOffset, bundle.engine.getCurrentOffset(),
                label + ": offset after open");
        assertEquals(1, bundle.committer.getReadCallCount(),
                label + ": open must read stored offset once");
        A03CommitBoundaryCommitter.CallRecord read = bundle.committer.getLastRead();
        assertNotNull(read, label + ": missing open read record");
        assertTrue(read.isSucceeded(), label + ": open read must succeed");
        assertFalse(read.isFailed());
        assertFalse(read.isInjected());
        assertEquals(expectedOffset, read.getReturnedOffset().longValue(),
                label + ": stored offset mismatch");
        assertEquals(0, bundle.committer.getInitializeCallCount(),
                label + ": open must not initialize offset");
        assertEquals(0, bundle.committer.getCommitCallCount(),
                label + ": open must not commit batches");
        assertEquals(0, bundle.parser.getTotalCalls(),
                label + ": open must not parse messages");
        assertEquals(1, bundle.factory.getSessionCount(),
                label + ": expected exactly one consumer session");
        A03CountingConsumerFactory.Session session = session(bundle);
        assertFalse(session.isClosed(), label + ": consumer must be open");
        assertTrue(bundle.sleeper.getSleeps().isEmpty(), label + ": open must not sleep");
        assertEquals(0, session.pollCount(), label + ": open must not poll");
        assertEquals(Collections.singletonList(new TopicPartition(bundle.topic, 0)),
                session.getAssigned(), label + ": assignment mismatch");
        assertTrue(session.getBeginningOffsets().containsKey(
                new TopicPartition(bundle.topic, 0)), label + ": missing beginning offset");
        assertTrue(session.getEndOffsets().containsKey(
                new TopicPartition(bundle.topic, 0)), label + ": missing end offset");
        assertEquals(expectedOffset, lastSeekOffset(session), label + ": seek target mismatch");
        validateSessionConfig(session, bundle.label, batchSize);
        boolean sawAssign = false;
        boolean sawBeginning = false;
        boolean sawEnd = false;
        boolean sawSeek = false;
        for (String operation : session.getOperations()) {
            assertFalse(operation.startsWith("forbidden:"),
                    label + ": forbidden consumer operation " + operation);
            if (operation.startsWith("assign:")) {
                sawAssign = true;
            } else if (operation.startsWith("beginningOffsets:")) {
                sawBeginning = true;
            } else if (operation.startsWith("endOffsets:")) {
                sawEnd = true;
            } else if (operation.startsWith("seek:")) {
                sawSeek = true;
            }
        }
        assertTrue(sawAssign, label + ": assign operation missing");
        assertTrue(sawBeginning, label + ": beginningOffsets operation missing");
        assertTrue(sawEnd, label + ": endOffsets operation missing");
        assertTrue(sawSeek, label + ": seek operation missing");
        evidence.append(label).append(" state=").append(expectedState)
                .append(" offset=").append(expectedOffset)
                .append(" clientId=").append(session.getConfig().getClientId())
                .append(" seeks=").append(session.getOperations()).append('\n');
    }

    private void validateSessionConfig(A03CountingConsumerFactory.Session session,
                                       String label, int batchSize) {
        A03CountingConsumerFactory.SanitizedConfig config = session.getConfig();
        assertEquals(label, session.getLabel());
        assertTrue(config.isGroupIdAbsent(), label + ": group.id must be absent");
        assertEquals(A03TestMessages.APPROVED_BOOTSTRAP, config.getBootstrapServers(),
                label + ": bootstrap mismatch");
        assertEquals("SASL_PLAINTEXT", config.getSecurityProtocol(),
                label + ": security.protocol mismatch");
        assertEquals("PLAIN", config.getSaslMechanism(), label + ": sasl.mechanism mismatch");
        assertFalse(config.isEnableAutoCommit(), label + ": auto commit must be disabled");
        assertEquals("none", config.getAutoOffsetReset(), label + ": auto.offset.reset mismatch");
        assertFalse(config.isAllowAutoCreateTopics(),
                label + ": allow.auto.create.topics must be false");
        assertEquals(batchSize, config.getMaxPollRecords(),
                label + ": max.poll.records mismatch");
        assertTrue(config.getClientId().contains("A03TR01"),
                label + ": client.id must contain A03TR01");
    }

    /**
     * 未到提交间隔的单轮 poll：只允许 Q 前移，P、五表、写入、提交与计时均保持不变。
     */
    private A03ExpectedLedger.BatchPlan processOnceDeferredPoll(
            String label, EngineBundle bundle, A03ExpectedLedger ledger,
            long expectedNewOffset) {
        A03RunFailureGuard.assertHealthy(label);
        long expectedP = ledger.expectedNextOffset();
        long qBefore = bundle.engine.getCurrentOffset();
        assertEquals(expectedP, bundle.engine.getCommittedOffset(),
                label + ": engine committed P must equal ledger P before poll");
        assertTrue(expectedNewOffset > qBefore,
                label + ": deferred poll must advance Q");
        A03IndependentSnapshotVerifier.DbSnapshot preSnapshot =
                verifier.readSnapshot(ledger.getTaskCode(), ledger.getTopic());
        verifier.assertSnapshotMatches(label + "-pre", preSnapshot,
                ledger.expectedSnapshot());
        int pollsBefore = session(bundle).pollCount();
        int writesBefore = faultInterceptor.writeCount();
        int commitsBefore = bundle.committer.getCommitCallCount();
        int readsBefore = bundle.committer.getReadCallCount();
        int sleepsBefore = bundle.sleeper.getSleeps().size();

        bundle.engine.processOnce();

        assertEquals(readsBefore, bundle.committer.getReadCallCount(),
                label + ": deferred poll must not perform recovery reads");
        List<A03CountingConsumerFactory.PollEvent> newPolls =
                newPollsSince(bundle, pollsBefore);
        assertEquals(1, newPolls.size(),
                label + ": deferred round must perform exactly one poll");
        A03CountingConsumerFactory.PollEvent poll = newPolls.get(0);
        assertFalse(poll.isEmpty(), label + ": deferred poll must be non-empty");
        List<A03ExpectedLedger.PolledRecord> pollRecords = toPolledRecords(poll);
        assertEquals(qBefore, pollRecords.get(0).getOffset(),
                label + ": poll must start at current Q");
        assertEquals(expectedNewOffset - qBefore, pollRecords.size(),
                label + ": poll size mismatch");
        A03ExpectedLedger.BatchPlan pollPlan =
                ledger.previewPollSlice(qBefore, pollRecords);
        assertEquals(expectedNewOffset, bundle.engine.getCurrentOffset(),
                label + ": Q must advance to expectedNewOffset");
        assertEquals(expectedP, bundle.engine.getCommittedOffset(),
                label + ": P must remain unchanged before expiry");
        assertEquals(KafkaStatsConsumerEngine.State.READY, bundle.engine.getState(),
                label + ": deferred poll must keep engine READY");
        assertEquals(commitsBefore, bundle.committer.getCommitCallCount(),
                label + ": non-due poll must not commit");
        assertEquals(writesBefore, faultInterceptor.writeCount(),
                label + ": non-due poll must not write");
        assertEquals(sleepsBefore, bundle.sleeper.getSleeps().size(),
                label + ": non-due READY poll must not sleep");
        addAndAssertParserCounts(label + "-parser", bundle, pollRecords.size(),
                pollPlan.getValidCount(), pollPlan.getInvalidCount());
        A03IndependentSnapshotVerifier.DbSnapshot postSnapshot =
                verifier.readSnapshot(ledger.getTaskCode(), ledger.getTopic());
        verifier.assertSnapshotMatches(label + "-post", postSnapshot,
                ledger.expectedSnapshot());
        assertEquals(expectedP, postSnapshot.getNextOffset(),
                label + ": database P must stay unchanged before expiry");
        evidence.append(label).append(" deferredPoll offsets=")
                .append(pollPlan.getOffsets()).append(" q=").append(expectedNewOffset)
                .append(" committedP=").append(bundle.engine.getCommittedOffset())
                .append(" sleeps=").append(bundle.sleeper.getSleeps()).append('\n');
        return pollPlan;
    }

    /**
     * 到期提交轮：允许跨批区间、0 或 1 次 poll；按完整 [P,Q) 独立构造预期并校验
     * 写序列、CAS、同键合并、提交记录与成功后状态。
     */
    private A03ExpectedLedger.BatchPlan processOnceAndVerifyCommittedBatch(
            String label, EngineBundle bundle, A03ExpectedLedger ledger) {
        A03RunFailureGuard.assertHealthy(label);
        A03IndependentSnapshotVerifier.DbSnapshot preSnapshot =
                verifier.readSnapshot(ledger.getTaskCode(), ledger.getTopic());
        verifier.assertSnapshotMatches(label + "-pre", preSnapshot,
                ledger.expectedSnapshot());
        long expectedStart = ledger.expectedNextOffset();
        long qBefore = bundle.engine.getCurrentOffset();
        int pollsBefore = session(bundle).pollCount();
        int writesBefore = faultInterceptor.writeCount();
        int commitsBefore = bundle.committer.getCommitCallCount();
        int readsBefore = bundle.committer.getReadCallCount();
        int parsesBefore = bundle.parser.getTotalCalls();
        int sleepsBefore = bundle.sleeper.getSleeps().size();

        bundle.engine.processOnce();

        assertEquals(readsBefore, bundle.committer.getReadCallCount(),
                label + ": committed consumption must not perform recovery reads");
        List<A03CountingConsumerFactory.PollEvent> newPolls =
                newPollsSince(bundle, pollsBefore);
        assertTrue(newPolls.size() <= 1,
                label + ": each processOnce round must perform at most one poll");
        long newQ = bundle.engine.getCurrentOffset();
        assertTrue(newQ > expectedStart,
                label + ": committed round must advance Q past P: " + newQ
                        + " vs " + expectedStart);
        List<A03ExpectedLedger.PolledRecord> pollRecords = Collections.emptyList();
        A03ExpectedLedger.BatchPlan pollPlan = null;
        if (newPolls.size() == 1) {
            A03CountingConsumerFactory.PollEvent poll = newPolls.get(0);
            assertFalse(poll.isEmpty(), label + ": due round poll must be non-empty");
            pollRecords = toPolledRecords(poll);
            assertEquals(qBefore, pollRecords.get(0).getOffset(),
                    label + ": poll must start at previous Q");
            assertEquals(newQ - qBefore, pollRecords.size(),
                    label + ": poll must cover Q advancement");
            pollPlan = ledger.previewPollSlice(qBefore, pollRecords);
            assertEquals(KafkaStatsConsumerEngine.State.READY,
                    bundle.engine.getState(),
                    label + ": due batch poll must keep engine READY");
            int sleepsDelta = bundle.sleeper.getSleeps().size() - sleepsBefore;
            assertTrue(sleepsDelta == 0 || sleepsDelta == 1,
                    label + ": due batch may only add replay backoff sleep");
            if (sleepsDelta == 1) {
                assertEquals(RETRY_BACKOFF_MS,
                        bundle.sleeper.getSleeps().get(sleepsBefore).longValue(),
                        label + ": only replay backoff sleep is allowed before poll");
            }
        } else {
            assertEquals(qBefore, newQ,
                    label + ": tail commit without poll must not move Q");
            assertEquals(KafkaStatsConsumerEngine.State.WAITING_END,
                    bundle.engine.getState(),
                    label + ": tail commit at end must enter WAITING_END");
            assertEquals(sleepsBefore + 1, bundle.sleeper.getSleeps().size(),
                    label + ": tail commit must pause pollTimeoutMs once");
            assertEquals(POLL_TIMEOUT_MS,
                    bundle.sleeper.getSleeps().get(sleepsBefore).longValue(),
                    label + ": tail commit pause duration mismatch");
            assertEquals(parsesBefore, bundle.parser.getTotalCalls(),
                    label + ": tail commit without poll must not parse");
        }
        List<A03ExpectedLedger.PolledRecord> range = collectPolledRange(label,
                bundle, ledger.getTopic(), expectedStart, newQ);
        A03ExpectedLedger.BatchPlan plan =
                ledger.previewCommitRange(expectedStart, range);
        assertEquals(newQ, plan.getNewOffset(),
                label + ": plan newOffset must equal engine Q");
        validateBatchWrites(label, plan, faultInterceptor.getWrites(), writesBefore);
        assertEquals(commitsBefore + 1, bundle.committer.getCommitCallCount(),
                label + ": expected exactly one commit call");
        A03CommitBoundaryCommitter.CallRecord commit = bundle.committer.getLastCommit();
        assertNotNull(commit, label + ": missing commit record");
        assertTrue(commit.isSucceeded(), label + ": commit must succeed");
        assertFalse(commit.isFailed());
        assertFalse(commit.isInjected());
        assertNull(commit.getExceptionClass());
        assertNull(commit.getPostCommitHookExceptionClass());
        assertEquals(plan.getOldOffset(), commit.getOldOffset().longValue(),
                label + ": commit old offset mismatch");
        assertEquals(plan.getNewOffset(), commit.getNewOffset().longValue(),
                label + ": commit new offset mismatch");
        assertEquals(Boolean.valueOf(plan.isHasIncrements()), commit.getHasIncrements(),
                label + ": commit hasIncrements mismatch");
        assertEquals(plan.getBatchSuccess(), commit.getTotalSuccess(),
                label + ": commit success total mismatch");
        assertEquals(plan.getBatchError(), commit.getTotalError(),
                label + ": commit error total mismatch");
        assertEquals(newQ, bundle.engine.getCurrentOffset(),
                label + ": engine offset must equal committed Q");
        assertEquals(newQ, bundle.engine.getCommittedOffset(),
                label + ": engine committed offset must equal committed Q");
        if (pollPlan != null) {
            addAndAssertParserCounts(label + "-parser", bundle, pollRecords.size(),
                    pollPlan.getValidCount(), pollPlan.getInvalidCount());
        }

        ledger.commitPreview(plan);
        A03IndependentSnapshotVerifier.DbSnapshot postSnapshot =
                verifier.readSnapshot(ledger.getTaskCode(), ledger.getTopic());
        verifier.assertSnapshotMatches(label + "-post", postSnapshot,
                ledger.expectedSnapshot());
        String txSid = faultInterceptor.getWrites().get(writesBefore).getConnectionSid();
        assertNotEquals(preSnapshot.getSid(), txSid,
                label + ": transaction SID must differ from pre-snapshot SID");
        assertNotEquals(postSnapshot.getSid(), txSid,
                label + ": transaction SID must differ from post-snapshot SID");
        evidence.append(label).append(" range=[").append(expectedStart)
                .append(',').append(newQ).append(") valid=").append(plan.getValidCount())
                .append(" invalid=").append(plan.getInvalidCount())
                .append(" writes=").append(plan.getWrites().size())
                .append(" newOffset=").append(plan.getNewOffset())
                .append(" rows=").append(postSnapshot.totalStatRows())
                .append(" txSid=").append(txSid)
                .append(" postSnapSid=").append(postSnapshot.getSid()).append('\n');
        return plan;
    }

    /**
     * 汇总该引擎实际轮询到的完整 [start,end) 记录；容忍回滚重放的同值重复，
     * 拒绝缺口或同偏移不同值。
     */
    private List<A03ExpectedLedger.PolledRecord> collectPolledRange(
            String label, EngineBundle bundle, String topic, long startInclusive,
            long endExclusive) {
        if (endExclusive <= startInclusive) {
            throw new AssertionError(label + ": empty polled range ["
                    + startInclusive + ", " + endExclusive + ")");
        }
        Map<Long, A03CountingConsumerFactory.PollRecord> byOffset = new LinkedHashMap<>();
        for (A03CountingConsumerFactory.Session current : bundle.factory.getSessions()) {
            for (A03CountingConsumerFactory.PollEvent poll : current.getPolls()) {
                for (A03CountingConsumerFactory.PollRecord record : poll.getRecords()) {
                    assertEquals(topic, record.getTopic(),
                            label + ": poll topic mismatch");
                    assertEquals(0, record.getPartition(),
                            label + ": poll partition must be 0");
                    assertNotNull(record.getValue(), label + ": null polled value");
                    if (record.getOffset() < startInclusive
                            || record.getOffset() >= endExclusive) {
                        continue;
                    }
                    A03CountingConsumerFactory.PollRecord existing =
                            byOffset.get(record.getOffset());
                    if (existing == null) {
                        byOffset.put(record.getOffset(), record);
                    } else if (!existing.getValue().equals(record.getValue())) {
                        throw new AssertionError(label
                                + ": replayed offset has different value: "
                                + record.getOffset());
                    }
                }
            }
        }
        List<A03ExpectedLedger.PolledRecord> range = new ArrayList<>();
        for (long offset = startInclusive; offset < endExclusive; offset++) {
            A03CountingConsumerFactory.PollRecord record = byOffset.get(offset);
            if (record == null) {
                throw new AssertionError(label + ": polled range missing offset "
                        + offset + " in [" + startInclusive + ", " + endExclusive + ")");
            }
            range.add(new A03ExpectedLedger.PolledRecord(record.getTopic(),
                    record.getPartition(), record.getOffset(), record.getValue()));
        }
        return range;
    }

    private A03ExpectedLedger.BatchPlan triggerFaultBatch(String label, EngineBundle bundle,
                                                          FaultCallback fault) {
        int attempts = 0;
        while (fault.getTriggerCount() == 0 && attempts < MAX_FAULT_ATTEMPTS) {
            A03RunFailureGuard.assertHealthy(label + "-attempt-" + attempts);
            int writesBefore = faultInterceptor.writeCount();
            int commitsBefore = bundle.committer.getCommitCallCount();
            int parsesBefore = bundle.parser.getTotalCalls();
            int pollsBefore = session(bundle).pollCount();
            bundle.engine.processOnce();
            if (fault.getTriggerCount() == 0) {
                assertEquals(commitsBefore, bundle.committer.getCommitCallCount(),
                        label + ": commit must not occur before fault trigger, attempt="
                                + attempts);
                assertEquals(writesBefore, faultInterceptor.writeCount(),
                        label + ": writes must not occur before fault trigger, attempt="
                                + attempts);
                List<A03CountingConsumerFactory.PollEvent> newPolls =
                        newPollsSince(bundle, pollsBefore);
                boolean allEmpty = true;
                for (A03CountingConsumerFactory.PollEvent poll : newPolls) {
                    if (!poll.isEmpty()) {
                        allEmpty = false;
                    }
                }
                if (allEmpty) {
                    assertEquals(parsesBefore, bundle.parser.getTotalCalls(),
                            label + ": empty poll must not parse, attempt=" + attempts);
                }
            }
            attempts++;
        }
        assertEquals(1, fault.getTriggerCount(),
                label + ": fault must trigger exactly once");
        A03ExpectedLedger.BatchPlan plan = fault.getPlan();
        assertNotNull(plan, label + ": fault batch plan must be captured");
        addAndAssertParserCounts(label + "-failed-slice-parser", bundle,
                plan.getOffsets().size(), plan.getValidCount(), plan.getInvalidCount());
        return plan;
    }

    private void assertFailedCommit(String label, EngineBundle bundle,
                                    A03ExpectedLedger.BatchPlan plan,
                                    String expectedExceptionClass, long expectedOldOffset) {
        assertEquals(1, bundle.committer.getCommitCallCount(),
                label + ": expected exactly one failed commit attempt");
        A03CommitBoundaryCommitter.CallRecord commit = bundle.committer.getLastCommit();
        assertNotNull(commit, label + ": missing commit record");
        assertTrue(commit.isFailed(), label + ": commit must be recorded as failed");
        assertFalse(commit.isSucceeded(), label + ": failed commit must not be succeeded");
        assertFalse(commit.isInjected(), label + ": commit record must not be injected-flag");
        assertEquals(expectedExceptionClass, commit.getExceptionClass(),
                label + ": unexpected commit exception class");
        assertEquals(1, commit.getInjectedFaultHits(),
                label + ": expected exactly one injected fault hit in chain");
        assertTrue(commit.hasInjectedFaultCause(),
                label + ": exception chain must contain injected fault cause");
        assertFalse(commit.isVerificationFailure(),
                label + ": injected fault must not be a verification failure");
        assertEquals(expectedExceptionClass, commit.getRootCauseClass(),
                label + ": root cause must be the injected fault");
        assertNotNull(commit.getExceptionChain(),
                label + ": exception chain description missing");
        assertTrue(commit.exceptionChainContains(
                        A03MyBatisFaultInterceptor.InjectedFaultException.class),
                label + ": exception chain must contain interceptor fault type");
        assertNull(commit.getPostCommitHookExceptionClass(),
                label + ": unexpected post-commit hook exception");
        assertEquals(expectedOldOffset, commit.getOldOffset().longValue(),
                label + ": failed commit old offset mismatch");
        assertEquals(plan.getNewOffset(), commit.getNewOffset().longValue(),
                label + ": failed commit new offset mismatch");
        assertEquals(Boolean.valueOf(plan.isHasIncrements()), commit.getHasIncrements(),
                label + ": failed commit hasIncrements mismatch");
        assertEquals(plan.getBatchSuccess(), commit.getTotalSuccess(),
                label + ": failed commit success increment mismatch");
        assertEquals(plan.getBatchError(), commit.getTotalError(),
                label + ": failed commit error increment mismatch");
    }

    private void assertRecoveredAfterRollback(String label, EngineBundle bundle,
                                              long expectedOffset) {
        assertTrue(bundle.engine.isOpen(), label + ": engine must remain open");
        assertEquals(KafkaStatsConsumerEngine.State.READY, bundle.engine.getState(),
                label + ": engine must recover to READY after rollback");
        assertEquals(expectedOffset, bundle.engine.getCurrentOffset(),
                label + ": engine must recover to committed P");
        assertEquals(2, bundle.committer.getReadCallCount(),
                label + ": expected open read plus one recovery read");
        A03CommitBoundaryCommitter.CallRecord recoveryRead =
                bundle.committer.getLastRead();
        assertNotNull(recoveryRead, label + ": missing recovery read record");
        assertTrue(recoveryRead.isSucceeded(), label + ": recovery read must succeed");
        assertFalse(recoveryRead.isFailed());
        assertFalse(recoveryRead.isInjected());
        assertEquals(expectedOffset, recoveryRead.getReturnedOffset().longValue(),
                label + ": recovery read must return P");
        assertEquals(0, bundle.committer.getInitializeCallCount(),
                label + ": recovery read must not initialize offset");
        assertEquals(expectedOffset, lastSeekOffset(session(bundle)),
                label + ": recovery must seek back to P");
        assertEquals(0, bundle.committer.getPostCommitHookInvocationCount(),
                label + ": post-commit hook must not be invoked");
    }

    private void assertSingleFailedCommit(String label,
                                          A03CommitBoundaryCommitter committer,
                                          long startOffset,
                                          A03ExpectedLedger.BatchPlan failedPlan) {
        List<A03CommitBoundaryCommitter.CallRecord> commits = commitRecords(committer);
        assertEquals(1, commits.size(),
                label + ": expected exactly one failed commit attempt");
        assertFailedCommitRecord(label, commits.get(0), startOffset, failedPlan);
    }

    private void assertCommitChainAfterFailure(String label,
                                               A03CommitBoundaryCommitter committer,
                                               long startOffset,
                                               A03ExpectedLedger.BatchPlan failedPlan,
                                               long expectedEndOffset) {
        List<A03CommitBoundaryCommitter.CallRecord> commits = commitRecords(committer);
        assertTrue(commits.size() >= 2,
                label + ": expected failed commit plus at least one successful retry");
        assertFailedCommitRecord(label, commits.get(0), startOffset, failedPlan);
        long cursor = startOffset;
        for (int i = 1; i < commits.size(); i++) {
            A03CommitBoundaryCommitter.CallRecord call = commits.get(i);
            assertTrue(call.isSucceeded(), label + ": retry commit must succeed");
            assertFalse(call.isFailed());
            assertFalse(call.isInjected());
            assertNull(call.getExceptionClass());
            assertNull(call.getPostCommitHookExceptionClass());
            assertEquals(cursor, call.getOldOffset().longValue(),
                    label + ": retry commit chain old offset mismatch");
            assertTrue(call.getNewOffset().longValue() > cursor,
                    label + ": retry commit must advance offset");
            cursor = call.getNewOffset().longValue();
        }
        assertEquals(expectedEndOffset, cursor,
                label + ": commit chain must end at expected offset");
    }

    private void assertFailedCommitRecord(String label,
                                          A03CommitBoundaryCommitter.CallRecord failed,
                                          long startOffset,
                                          A03ExpectedLedger.BatchPlan failedPlan) {
        assertTrue(failed.isFailed(), label + ": first commit must be failed");
        assertFalse(failed.isSucceeded());
        assertFalse(failed.isInjected());
        assertEquals("InjectedFaultException", failed.getExceptionClass(),
                label + ": first failure must come from interceptor injection");
        assertEquals(1, failed.getInjectedFaultHits(),
                label + ": first failure must have exactly one injected fault hit");
        assertTrue(failed.hasInjectedFaultCause());
        assertFalse(failed.isVerificationFailure(),
                label + ": first failure must not be a verification failure");
        assertEquals("InjectedFaultException", failed.getRootCauseClass(),
                label + ": first failure root cause must be the injected fault");
        assertNotNull(failed.getExceptionChain());
        assertTrue(failed.exceptionChainContains(
                        A03MyBatisFaultInterceptor.InjectedFaultException.class),
                label + ": first failure chain must contain interceptor fault type");
        assertEquals(startOffset, failed.getOldOffset().longValue(),
                label + ": first failed commit old offset");
        assertEquals(failedPlan.getNewOffset(), failed.getNewOffset().longValue(),
                label + ": first failed commit new offset");
        assertNull(failed.getPostCommitHookExceptionClass());
    }

    private void assertPostCommitChain(String label, A03CommitBoundaryCommitter committer,
                                       long startOffset, long firstNewOffset,
                                       long endOffset) {
        List<A03CommitBoundaryCommitter.CallRecord> commits = commitRecords(committer);
        assertFalse(commits.isEmpty(), label + ": expected at least one commit call");
        A03CommitBoundaryCommitter.CallRecord first = commits.get(0);
        assertTrue(first.isSucceeded(), label + ": first commit must succeed");
        assertFalse(first.isFailed());
        assertFalse(first.isInjected());
        assertNull(first.getExceptionClass());
        assertNull(first.getRootCauseClass());
        assertEquals(0, first.getInjectedFaultHits());
        assertFalse(first.isVerificationFailure());
        assertEquals("PostCommitInjectedException", first.getPostCommitHookExceptionClass(),
                label + ": first commit hook exception class mismatch");
        assertEquals("PostCommitInjectedException",
                first.getPostCommitHookRootCauseClass());
        assertTrue(first.getPostCommitHookExceptionChain()
                        .contains("PostCommitInjectedException"),
                label + ": first commit hook chain must name the injected exception");
        assertEquals(0, first.getPostCommitHookInjectedFaultHits());
        assertFalse(first.hasPostCommitHookInjectedFaultCause());
        assertFalse(first.isPostCommitHookVerificationFailure(),
                label + ": post-commit failure is injected, not verification failure");
        assertEquals(startOffset, first.getOldOffset().longValue(),
                label + ": first commit old offset mismatch");
        assertEquals(firstNewOffset, first.getNewOffset().longValue(),
                label + ": first commit new offset mismatch");
        long cursor = firstNewOffset;
        for (int i = 1; i < commits.size(); i++) {
            A03CommitBoundaryCommitter.CallRecord call = commits.get(i);
            assertTrue(call.isSucceeded(), label + ": subsequent commit must succeed");
            assertFalse(call.isFailed());
            assertFalse(call.isInjected());
            assertNull(call.getExceptionClass());
            assertNull(call.getPostCommitHookExceptionClass(),
                    label + ": post-commit hook must be one-shot");
            assertEquals(cursor, call.getOldOffset().longValue(),
                    label + ": commit chain old offset mismatch");
            assertTrue(call.getNewOffset().longValue() > cursor,
                    label + ": commit chain must advance offset");
            cursor = call.getNewOffset().longValue();
        }
        assertEquals(endOffset, cursor, label + ": commit chain final offset mismatch");
    }

    private void assertSuccessfulCommitChain(String label,
                                             A03CommitBoundaryCommitter committer,
                                             long startOffset, long endOffset) {
        List<A03CommitBoundaryCommitter.CallRecord> commits = commitRecords(committer);
        assertFalse(commits.isEmpty(), label + ": expected at least one commit call");
        long cursor = startOffset;
        for (A03CommitBoundaryCommitter.CallRecord call : commits) {
            assertTrue(call.isSucceeded(), label + ": commit must succeed");
            assertFalse(call.isFailed());
            assertFalse(call.isInjected());
            assertNull(call.getExceptionClass());
            assertNull(call.getPostCommitHookExceptionClass());
            assertEquals(cursor, call.getOldOffset().longValue(),
                    label + ": commit chain old offset mismatch");
            assertTrue(call.getNewOffset().longValue() > cursor,
                    label + ": commit must strictly advance offset");
            cursor = call.getNewOffset().longValue();
        }
        assertEquals(endOffset, cursor, label + ": commit chain final offset mismatch");
    }

    private static List<A03CommitBoundaryCommitter.CallRecord> commitRecords(
            A03CommitBoundaryCommitter committer) {
        List<A03CommitBoundaryCommitter.CallRecord> list = new ArrayList<>();
        for (A03CommitBoundaryCommitter.CallRecord call : committer.getCalls()) {
            if (A03CommitBoundaryCommitter.KIND_COMMIT.equals(call.getKind())) {
                list.add(call);
            }
        }
        return list;
    }

    private static int countCommitFailures(A03CommitBoundaryCommitter committer) {
        int count = 0;
        for (A03CommitBoundaryCommitter.CallRecord call : commitRecords(committer)) {
            if (call.isFailed()) {
                count++;
            }
        }
        return count;
    }

    private void assertWritesMatchPlan(String label,
                                       A03ExpectedLedger.BatchPlan plan,
                                       List<A03MyBatisFaultInterceptor.WriteEvent> writes,
                                       int fromIndex, int expectedCount) {
        if (plan == null) {
            throw new AssertionError(label + ": plan is null");
        }
        if (fromIndex < 0 || writes.size() - fromIndex != expectedCount) {
            throw new AssertionError(label + ": unexpected write count: expected="
                    + expectedCount + ", actual=" + (writes.size() - fromIndex));
        }
        if (expectedCount > plan.getWrites().size()) {
            throw new AssertionError(label + ": expected write prefix exceeds planned writes: "
                    + expectedCount + " > " + plan.getWrites().size());
        }
        for (int i = 0; i < expectedCount; i++) {
            assertWriteMatchesExpected(label + "-write#" + (i + 1),
                    writes.get(fromIndex + i), plan.getWrites().get(i));
        }
        assertWritePrefixConsistency(label, writes, fromIndex, expectedCount);
    }

    private void validateBatchWrites(String label, A03ExpectedLedger.BatchPlan plan,
                                     List<A03MyBatisFaultInterceptor.WriteEvent> writes,
                                     int fromIndex) {
        assertWritesMatchPlan(label, plan, writes, fromIndex, plan.getWrites().size());
    }

    private void assertWriteMatchesExpected(String label,
                                            A03MyBatisFaultInterceptor.WriteEvent event,
                                            A03ExpectedLedger.WriteExpectation expected) {
        if (!expected.getStatementId().equals(event.getStatementId())) {
            throw new AssertionError(label + ": statementId mismatch: expected="
                    + expected.getStatementId() + ", actual=" + event.getStatementId());
        }
        if (event.getRows() != 1) {
            throw new AssertionError(label + ": write affected rows must be 1, actual="
                    + event.getRows() + "; " + event);
        }
        if (!event.isTxActive()) {
            throw new AssertionError(label + ": write must execute inside active transaction; "
                    + event);
        }
        assertEquals(A03IndependentSnapshotVerifier.EXPECTED_USER, event.getUser(),
                label + ": write USER mismatch");
        assertEquals(A03IndependentSnapshotVerifier.EXPECTED_USER, event.getSessionUser(),
                label + ": write SESSION_USER mismatch");
        assertEquals(A03IndependentSnapshotVerifier.EXPECTED_USER, event.getCurrentSchema(),
                label + ": write CURRENT_SCHEMA mismatch");
        assertNotNull(event.getConnectionSid(), label + ": null write connection SID");
        assertFalse(event.getConnectionSid().trim().isEmpty(),
                label + ": blank write connection SID");
        Map<String, Object> actual = event.getParams();
        Map<String, Object> expectedParams = expected.getParams();
        Set<String> allowedKeys = new HashSet<>(expectedParams.keySet());
        allowedKeys.add("batchTime");
        assertEquals(allowedKeys, actual.keySet(),
                label + ": bound parameter key set mismatch; actual=" + actual);
        for (Map.Entry<String, Object> entry : expectedParams.entrySet()) {
            Object actualValue = actual.get(entry.getKey());
            if (!entry.getValue().equals(actualValue)) {
                throw new AssertionError(label + ": parameter " + entry.getKey()
                        + " mismatch: expected=" + entry.getValue()
                        + ", actual=" + actualValue + "; " + event);
            }
        }
        Object batchTime = actual.get("batchTime");
        if (!(batchTime instanceof String) || ((String) batchTime).trim().isEmpty()) {
            throw new AssertionError(label + ": batchTime parameter missing or blank; "
                    + event);
        }
    }

    private void assertWritePrefixConsistency(String label,
                                              List<A03MyBatisFaultInterceptor.WriteEvent> writes,
                                              int fromIndex, int count) {
        if (count <= 0) {
            return;
        }
        A03MyBatisFaultInterceptor.WriteEvent first = writes.get(fromIndex);
        String sid = first.getConnectionSid();
        Object batchTime = first.getParams().get("batchTime");
        for (int i = 1; i < count; i++) {
            A03MyBatisFaultInterceptor.WriteEvent event = writes.get(fromIndex + i);
            assertEquals(sid, event.getConnectionSid(),
                    label + ": write SID must be identical within transaction at index " + i);
            assertEquals(batchTime, event.getParams().get("batchTime"),
                    label + ": batchTime must be identical within transaction at index " + i);
        }
    }

    private static List<String> statementIds(
            List<A03MyBatisFaultInterceptor.WriteEvent> writes,
            int fromIndex, int count) {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            ids.add(writes.get(fromIndex + i).getStatementId());
        }
        return ids;
    }

    private void addAndAssertParserCounts(String label, EngineBundle bundle,
                                         int deltaTotal, int deltaValid, int deltaInvalid) {
        bundle.trackedParseTotal += deltaTotal;
        bundle.trackedParseValid += deltaValid;
        bundle.trackedParseInvalid += deltaInvalid;
        assertTrackedParserCounts(label, bundle);
    }

    private void assertTrackedParserCounts(String label, EngineBundle bundle) {
        bundle.parser.assertCounts(bundle.trackedParseTotal, bundle.trackedParseValid,
                bundle.trackedParseInvalid);
        assertEquals(bundle.trackedParseTotal, bundle.parser.getTotalCalls(),
                label + ": parse total calls mismatch");
        assertEquals(bundle.trackedParseValid, bundle.parser.getValidCalls(),
                label + ": parse valid calls mismatch");
        assertEquals(bundle.trackedParseInvalid, bundle.parser.getInvalidCalls(),
                label + ": parse invalid calls mismatch");
    }

    private void closeAndVerifyClosed(String label, EngineBundle bundle) {
        A03CountingConsumerFactory.Session session = session(bundle);
        assertFalse(session.isClosed(), label + ": consumer must be open before close");
        bundle.engine.close();
        assertFalse(bundle.engine.isOpen(), label + ": engine must not expose an open consumer");
        assertEquals(KafkaStatsConsumerEngine.State.CLOSED, bundle.engine.getState(),
                label + ": engine state must be CLOSED");
        assertTrue(session.isClosed(), label + ": real consumer session must be closed");
        boolean sawClose = false;
        for (String operation : session.getOperations()) {
            assertFalse(operation.startsWith("forbidden:"),
                    label + ": forbidden consumer operation " + operation);
            if ("close".equals(operation)) {
                sawClose = true;
            }
        }
        assertTrue(sawClose, label + ": close operation missing from consumer session");
        evidence.append(label).append(" closed=true session=")
                .append(session.getLabel()).append('\n');
    }

    private List<A03CountingConsumerFactory.PollRecord> assertPolledSlicesWithin(
            String label, A03CountingConsumerFactory factory, String topic,
            long startInclusive, long endExclusive, String businessOffsetPrefix) {
        List<A03CountingConsumerFactory.PollRecord> all = new ArrayList<>();
        String marker = "\"businessOffset\":" + businessOffsetPrefix;
        for (A03CountingConsumerFactory.Session current : factory.getSessions()) {
            for (A03CountingConsumerFactory.PollEvent poll : current.getPolls()) {
                for (A03CountingConsumerFactory.PollRecord record : poll.getRecords()) {
                    assertEquals(topic, record.getTopic(), label + ": poll topic mismatch");
                    assertEquals(0, record.getPartition(), label + ": poll partition must be 0");
                    assertTrue(record.getOffset() >= startInclusive
                                    && record.getOffset() < endExclusive,
                            label + ": poll offset out of range: " + record.getOffset()
                                    + " not in [" + startInclusive + ", " + endExclusive + ")");
                    assertNotNull(record.getValue(), label + ": null polled value");
                    assertTrue(record.getValue().contains(marker),
                            label + ": polled value missing marker " + marker
                                    + " at offset " + record.getOffset());
                    all.add(record);
                }
            }
        }
        evidence.append(label).append(" polledOffsets=");
        List<Long> offsets = new ArrayList<>();
        for (A03CountingConsumerFactory.PollRecord record : all) {
            offsets.add(record.getOffset());
        }
        evidence.append(offsets).append('\n');
        return all;
    }

    private static A03CountingConsumerFactory.Session session(EngineBundle bundle) {
        return bundle.factory.lastSession();
    }

    private static long lastSeekOffset(A03CountingConsumerFactory.Session session) {
        List<A03CountingConsumerFactory.SeekRecord> seeks = session.getSeeks();
        if (seeks.isEmpty()) {
            throw new AssertionError("No seek recorded for session " + session.getLabel());
        }
        return seeks.get(seeks.size() - 1).getOffset();
    }

    private static List<A03CountingConsumerFactory.PollEvent> newPollsSince(
            EngineBundle bundle, int pollsBefore) {
        List<A03CountingConsumerFactory.PollEvent> polls = session(bundle).getPolls();
        if (pollsBefore < 0 || pollsBefore > polls.size()) {
            throw new AssertionError("Invalid poll baseline: " + pollsBefore
                    + " vs " + polls.size());
        }
        return new ArrayList<>(polls.subList(pollsBefore, polls.size()));
    }

    private static List<A03ExpectedLedger.PolledRecord> toPolledRecords(
            A03CountingConsumerFactory.PollEvent poll) {
        List<A03ExpectedLedger.PolledRecord> records = new ArrayList<>();
        for (A03CountingConsumerFactory.PollRecord record : poll.getRecords()) {
            records.add(new A03ExpectedLedger.PolledRecord(record.getTopic(),
                    record.getPartition(), record.getOffset(), record.getValue()));
        }
        return records;
    }

    private static String requireProperty(String name) {
        String value = System.getProperty(name);
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalStateException("Required system property is missing: " + name);
        }
        return value.trim();
    }

    private static final class FakeMonotonicClock
            implements KafkaStatsConsumerEngine.MonotonicClock {
        private long nanos;

        @Override
        public synchronized long nanoTime() {
            return nanos;
        }

        synchronized void advanceSeconds(long seconds) {
            if (seconds <= 0) {
                throw new IllegalArgumentException("seconds must be positive");
            }
            nanos = Math.addExact(nanos, Math.multiplyExact(seconds, 1_000_000_000L));
        }
    }

    private static final class RecordingSleeper implements KafkaStatsConsumerEngine.Sleeper {
        private final List<Long> sleeps = new ArrayList<>();

        @Override
        public void sleep(long millis) {
            sleeps.add(millis);
        }

        synchronized List<Long> getSleeps() {
            return new ArrayList<>(sleeps);
        }
    }

    private static final class EngineBundle {
        private final String label;
        private final String taskCode;
        private final String topic;
        private final A03CountingConsumerFactory factory;
        private final A03CountingParser parser;
        private final A03CommitBoundaryCommitter committer;
        private final RecordingSleeper sleeper;
        private final FakeMonotonicClock clock;
        private final KafkaStatsConsumerEngine engine;
        private int trackedParseTotal;
        private int trackedParseValid;
        private int trackedParseInvalid;

        private EngineBundle(String label, String taskCode, String topic,
                             A03CountingConsumerFactory factory, A03CountingParser parser,
                             A03CommitBoundaryCommitter committer,
                             RecordingSleeper sleeper, FakeMonotonicClock clock,
                             KafkaStatsConsumerEngine engine) {
            this.label = label;
            this.taskCode = taskCode;
            this.topic = topic;
            this.factory = factory;
            this.parser = parser;
            this.committer = committer;
            this.sleeper = sleeper;
            this.clock = clock;
            this.engine = engine;
        }
    }

    private final class FaultCallback implements A03MyBatisFaultInterceptor.WriteCallback {
        private final String label;
        private final EngineBundle bundle;
        private final A03ExpectedLedger ledger;
        private final long expectedStartOffset;
        private final int targetWriteIndex;
        private final boolean captureInTxSnapshot;
        private final int baseWriteCount;
        private boolean triggered;
        private int triggerCount;
        private A03ExpectedLedger.BatchPlan plan;
        private A03IndependentSnapshotVerifier.DbSnapshot inTxSnapshot;

        private FaultCallback(String label, EngineBundle bundle, A03ExpectedLedger ledger,
                              long expectedStartOffset, int targetWriteIndex,
                              boolean captureInTxSnapshot) {
            this.label = label;
            this.bundle = bundle;
            this.ledger = ledger;
            this.expectedStartOffset = expectedStartOffset;
            this.targetWriteIndex = targetWriteIndex;
            this.captureInTxSnapshot = captureInTxSnapshot;
            this.baseWriteCount = faultInterceptor.writeCount();
        }

        void install() {
            faultInterceptor.setCallback(this);
        }

        int getTriggerCount() {
            return triggerCount;
        }

        A03ExpectedLedger.BatchPlan getPlan() {
            return plan;
        }

        A03IndependentSnapshotVerifier.DbSnapshot getInTxSnapshot() {
            return inTxSnapshot;
        }

        @Override
        public void onWrite(A03MyBatisFaultInterceptor.WriteEvent event,
                            List<A03MyBatisFaultInterceptor.WriteEvent> allEvents) {
            if (triggered) {
                throw new AssertionError(label + ": fault callback invoked after trigger");
            }
            int writeIndex = allEvents.size() - baseWriteCount;
            if (writeIndex <= 0) {
                throw new AssertionError(label + ": invalid write index " + writeIndex);
            }
            if (plan == null) {
                long targetQ = bundle.engine.getCurrentOffset();
                List<A03ExpectedLedger.PolledRecord> range = collectPolledRange(
                        label, bundle, ledger.getTopic(), expectedStartOffset, targetQ);
                plan = ledger.previewCommitRange(expectedStartOffset, range);
                if (plan.getValidCount() < 1) {
                    throw new AssertionError(label
                            + ": fault batch must contain at least one valid record");
                }
                if (plan.getWrites().size() < 2) {
                    throw new AssertionError(label
                            + ": fault batch must plan CAS plus at least one MERGE");
                }
            }
            if (writeIndex > plan.getWrites().size()) {
                throw new AssertionError(label + ": observed writes exceed plan: "
                        + writeIndex + " > " + plan.getWrites().size());
            }
            int expectedTrigger = targetWriteIndex > 0
                    ? targetWriteIndex : plan.getWrites().size();
            if (expectedTrigger > plan.getWrites().size()) {
                throw new AssertionError(label + ": trigger index " + expectedTrigger
                        + " exceeds planned writes " + plan.getWrites().size());
            }
            assertWriteMatchesExpected(label + "-write#" + writeIndex, event,
                    plan.getWrites().get(writeIndex - 1));
            assertWritePrefixConsistency(label, allEvents, baseWriteCount, writeIndex);
            if (writeIndex == expectedTrigger) {
                triggered = true;
                triggerCount++;
                if (captureInTxSnapshot) {
                    if (writeIndex != plan.getWrites().size()) {
                        throw new AssertionError(label
                                + ": in-tx capture requires full write sequence");
                    }
                    A03IndependentSnapshotVerifier.DbSnapshot snapshot =
                            verifier.readInTransaction(event.getConnection(),
                                    ledger.getTaskCode(), ledger.getTopic());
                    assertEquals(event.getConnectionSid(), snapshot.getSid(),
                            label + ": in-tx snapshot SID must match write connection SID");
                    assertFalse(snapshot.isNewPhysicalConnection(),
                            label + ": in-tx snapshot must use transaction connection");
                    assertFalse(snapshot.isReadOnlyTransaction(),
                            label + ": in-tx snapshot must not be read-only");
                    assertEquals(plan.getNewOffset(), snapshot.getNextOffset(),
                            label + ": in-tx snapshot must observe tentative nextOffset");
                    assertEquals(7, snapshot.totalStatRows(),
                            label + ": in-tx snapshot must observe 7 tentative stat rows");
                    verifier.assertRowsMatch(label + "-in-tx", snapshot,
                            ledger.batchExpectedSnapshot(plan, plan.getNewOffset()));
                    inTxSnapshot = snapshot;
                    evidence.append(label).append(" in_tx_snapshot sid=")
                            .append(snapshot.getSid())
                            .append(" tentativeNextOffset=").append(snapshot.getNextOffset())
                            .append(" rows=").append(snapshot.totalStatRows())
                            .append(" txActive=").append(event.isTxActive()).append('\n');
                }
                throw new A03MyBatisFaultInterceptor.InjectedFaultException(
                        label + " injected fault after write index " + writeIndex);
            }
        }
    }
}
