package com.bsoft.cdcconfig.largescreen.stats.kafka;

import com.bsoft.cdcconfig.largescreen.stats.kafka.consumer.KafkaStatsConsumerEngine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * R1 共用的有界轮询与到期提交驱动：按实际返回记录累计位置，等待期间冻结时钟，
 * 每轮最多一次 poll；空轮不制造进度、不重发；按每次实际 poll 独立校验解析次数、
 * 位置与 [P,Q) 账本；到期允许批后、空 poll 或追平无 poll 尾批提交一次；无增量不写入。
 * 超过总轮次或墙钟超时上限时报告场景、P、Q、目标位置与实际轮次后失败。
 * 本驱动不捕获引擎异常，也不重试已触发的提交。
 */
public final class A03FlushDriver {

    public static final int DEFAULT_MAX_ROUNDS = 20;
    public static final long DEFAULT_MAX_ELAPSED_MILLIS = 10_000L;

    public interface Port {
        String scenario();

        String topic();

        int batchSize();

        void processOnce();

        long engineP();

        long engineQ();

        KafkaStatsConsumerEngine.State state();

        int pollCount();

        List<PollView> pollsSince(int pollsBefore);

        List<PollView> allPollEvents();

        int parseTotal();

        int parseValid();

        int parseInvalid();

        int writeCount();

        List<WriteView> writesSince(int writesBefore);

        List<Long> sleeps();

        long clockNanos();

        long wallNanos();

        void advanceSeconds(long seconds);

        String verifyPersisted(String label, A03ExpectedLedger.ExpectedSnapshot expected);

        A03CommitBoundaryCommitter committer();

        void appendEvidence(String line);

        long pollTimeoutMs();

        long retryBackoffMs();

        long flushIntervalSeconds();
    }

    public static final class PollView {
        private final List<A03ExpectedLedger.PolledRecord> records;

        public PollView(List<A03ExpectedLedger.PolledRecord> records) {
            this.records = Collections.unmodifiableList(new ArrayList<>(records));
        }

        public boolean isEmpty() {
            return records.isEmpty();
        }

        public List<A03ExpectedLedger.PolledRecord> getRecords() {
            return records;
        }

        public List<Long> getOffsets() {
            List<Long> offsets = new ArrayList<>();
            for (A03ExpectedLedger.PolledRecord record : records) {
                offsets.add(record.getOffset());
            }
            return offsets;
        }
    }

    public static final class WriteView {
        private final String statementId;
        private final Map<String, Object> params;
        private final int rows;
        private final boolean txActive;
        private final String connectionSid;
        private final String user;
        private final String sessionUser;
        private final String currentSchema;

        public WriteView(String statementId, Map<String, Object> params, int rows,
                         boolean txActive, String connectionSid, String user,
                         String sessionUser, String currentSchema) {
            this.statementId = statementId;
            this.params = Collections.unmodifiableMap(new LinkedHashMap<>(params));
            this.rows = rows;
            this.txActive = txActive;
            this.connectionSid = connectionSid;
            this.user = user;
            this.sessionUser = sessionUser;
            this.currentSchema = currentSchema;
        }

        public String getStatementId() { return statementId; }

        public Map<String, Object> getParams() { return params; }

        public int getRows() { return rows; }

        public boolean isTxActive() { return txActive; }

        public String getConnectionSid() { return connectionSid; }

        public String getUser() { return user; }

        public String getSessionUser() { return sessionUser; }

        public String getCurrentSchema() { return currentSchema; }

        @Override
        public String toString() {
            return "WriteView{statementId='" + statementId + "', params=" + params
                    + ", rows=" + rows + ", txActive=" + txActive
                    + ", connectionSid='" + connectionSid + "'}";
        }
    }

    public static final class BatchEvidence {
        private final String label;
        private final int pollRound;
        private final long startOffset;
        private final long endOffset;
        private final List<Long> offsets;
        private final int validCount;
        private final int invalidCount;

        private BatchEvidence(String label, int pollRound, long startOffset, long endOffset,
                              List<Long> offsets, int validCount, int invalidCount) {
            this.label = label;
            this.pollRound = pollRound;
            this.startOffset = startOffset;
            this.endOffset = endOffset;
            this.offsets = Collections.unmodifiableList(new ArrayList<>(offsets));
            this.validCount = validCount;
            this.invalidCount = invalidCount;
        }

        public String getLabel() { return label; }

        public int getPollRound() { return pollRound; }

        public long getStartOffset() { return startOffset; }

        public long getEndOffset() { return endOffset; }

        public List<Long> getOffsets() { return offsets; }

        public int getValidCount() { return validCount; }

        public int getInvalidCount() { return invalidCount; }

        public String toShortString() {
            return "round#" + pollRound + "[" + startOffset + "," + endOffset
                    + ") offsets=" + offsets + " valid=" + validCount
                    + " invalid=" + invalidCount;
        }
    }

    private enum PollKind { NONE, EMPTY, NON_EMPTY }

    private static final class RoundPre {
        long p;
        long qBefore;
        int pollsBefore;
        int writesBefore;
        int commitsBefore;
        int readsBefore;
        int initBefore;
        int injectedReadsBefore;
        int hooksBefore;
        int sleepsBefore;
        long clockBefore;
        String preSid;
    }

    private final Port port;
    private final A03ExpectedLedger ledger;
    private int trackedParseTotal;
    private int trackedParseValid;
    private int trackedParseInvalid;
    private Long pendingNextOffset;
    private int pollRoundCounter;
    private final List<BatchEvidence> allBatches = new ArrayList<>();
    private final List<BatchEvidence> epochBatches = new ArrayList<>();

    public A03FlushDriver(Port port, A03ExpectedLedger ledger) {
        if (port == null) {
            throw new IllegalArgumentException("port is null");
        }
        if (ledger == null) {
            throw new IllegalArgumentException("ledger is null");
        }
        this.port = port;
        this.ledger = ledger;
        this.trackedParseTotal = port.parseTotal();
        this.trackedParseValid = port.parseValid();
        this.trackedParseInvalid = port.parseInvalid();
    }

    /**
     * 未到提交间隔期间，按实际返回位置累计到目标 Q；等待数据时冻结时钟，空轮无进度。
     */
    public List<BatchEvidence> accumulateTo(String label, long targetQ) {
        return accumulateTo(label, targetQ, DEFAULT_MAX_ROUNDS,
                DEFAULT_MAX_ELAPSED_MILLIS);
    }

    public List<BatchEvidence> accumulateTo(String label, long targetQ, int maxRounds,
                                            long maxElapsedMillis) {
        requirePositiveBounds(maxRounds, maxElapsedMillis);
        long timeoutNanos = TimeUnit.MILLISECONDS.toNanos(maxElapsedMillis);
        ensureTrackingStart(label);
        if (pendingNextOffset.longValue() > targetQ) {
            throw targetFailure(label, "accumulate", targetQ, 0,
                    "pending Q already exceeds target");
        }
        List<BatchEvidence> added = new ArrayList<>();
        long initialP = ledger.expectedNextOffset();
        int rounds = 0;
        long startWall = port.wallNanos();
        long frozenClock = port.clockNanos();
        while (pendingNextOffset.longValue() < targetQ) {
            long elapsedNanos = port.wallNanos() - startWall;
            if (rounds >= maxRounds) {
                throw boundFailure(label, "accumulate", targetQ, rounds, maxRounds,
                        maxElapsedMillis, false, elapsedNanos);
            }
            if (elapsedNanos > timeoutNanos) {
                throw boundFailure(label, "accumulate", targetQ, rounds, maxRounds,
                        maxElapsedMillis, true, elapsedNanos);
            }
            rounds++;
            long p = ledger.expectedNextOffset();
            long qBefore = port.engineQ();
            assertEquals(pendingNextOffset.longValue(), qBefore,
                    label + ": engine Q must equal tracked pending Q before round " + rounds);
            assertEquals(p, port.engineP(),
                    label + ": engine committed P must equal ledger P before round " + rounds);
            RoundPre pre = capture(label + "-acc-" + rounds, true);
            assertEquals(frozenClock, pre.clockBefore,
                    label + ": accumulation clock must stay frozen across rounds");
            port.processOnce();
            assertEquals(pre.clockBefore, port.clockNanos(),
                    label + ": clock must stay frozen during accumulate round " + rounds);
            assertEquals(pre.writesBefore, port.writeCount(),
                    label + ": write occurred before expiry in round " + rounds);
            assertEquals(pre.commitsBefore, port.committer().getCommitCallCount(),
                    label + ": commit occurred before expiry in round " + rounds);
            assertEquals(pre.readsBefore, port.committer().getReadCallCount(),
                    label + ": recovery read occurred in accumulate round " + rounds);
            assertEquals(pre.initBefore, port.committer().getInitializeCallCount(),
                    label + ": init occurred in accumulate round " + rounds);
            assertEquals(pre.hooksBefore,
                    port.committer().getPostCommitHookInvocationCount(),
                    label + ": post-commit hook occurred in accumulate round " + rounds);
            List<PollView> newPolls = port.pollsSince(pre.pollsBefore);
            assertTrue(newPolls.size() <= 1,
                    label + ": each round must perform at most one poll, actual="
                            + newPolls.size() + " in round " + rounds);
            long qAfter = port.engineQ();
            if (newPolls.isEmpty()) {
                assertEquals(qBefore, qAfter,
                        label + ": no-poll wait round must not move Q");
                assertParserEqualsTracked(label + "-acc-" + rounds + "-nopoll");
                assertEquals(KafkaStatsConsumerEngine.State.WAITING_END, port.state(),
                        label + ": no-poll wait round must enter WAITING_END");
                List<Long> deltaSleeps = sleepsSince(pre.sleepsBefore);
                assertEquals(Collections.singletonList(port.pollTimeoutMs()), deltaSleeps,
                        label + ": no-poll wait round must pause pollTimeoutMs only");
                port.verifyPersisted(label + "-acc-" + rounds + "-post",
                        ledger.expectedSnapshot());
                appendEvidence(label + " accumulateRound=" + rounds
                        + " noPoll wait Q=" + qAfter + " P=" + p
                        + " sleeps=" + deltaSleeps);
                continue;
            }
            PollView poll = newPolls.get(0);
            if (poll.isEmpty()) {
                assertEquals(qBefore, qAfter,
                        label + ": empty poll must not manufacture progress");
                assertParserEqualsTracked(label + "-acc-" + rounds + "-empty");
                assertEquals(KafkaStatsConsumerEngine.State.READY, port.state(),
                        label + ": empty poll in accumulation must keep READY");
                assertTrue(sleepsSince(pre.sleepsBefore).isEmpty(),
                        label + ": empty non-due poll must not sleep");
                port.verifyPersisted(label + "-acc-" + rounds + "-post",
                        ledger.expectedSnapshot());
                appendEvidence(label + " accumulateRound=" + rounds
                        + " emptyPoll Q=" + qAfter + " P=" + p);
                continue;
            }
            long pollEnd = verifyPollSlice(label + "-acc-" + rounds, qBefore, poll);
            assertEquals(pollEnd, qAfter,
                    label + ": engine Q after poll must match returned records");
            if (pollEnd > targetQ) {
                throw targetFailure(label, "accumulate", targetQ, rounds,
                        "poll advanced Q past target; pollOffsets=" + poll.getOffsets());
            }
            pendingNextOffset = pollEnd;
            assertEquals(KafkaStatsConsumerEngine.State.READY, port.state(),
                    label + ": non-expired batch poll must keep READY");
            assertTrue(sleepsSince(pre.sleepsBefore).isEmpty(),
                    label + ": non-expired batch poll must not sleep");
            assertEquals(p, port.engineP(),
                    label + ": engine P must remain unchanged before expiry");
            port.verifyPersisted(label + "-acc-" + rounds + "-post",
                    ledger.expectedSnapshot());
            BatchEvidence evidence = lastBatch();
            added.add(evidence);
            appendEvidence(label + " accumulateRound=" + rounds
                    + " poll=" + evidence.toShortString()
                    + " P=" + p + " Q=" + pollEnd + " writesDelta=0 commitsDelta=0");
        }
        assertEquals(targetQ, pendingNextOffset.longValue(),
                label + ": tracked pending Q must reach target");
        assertEquals(targetQ, port.engineQ(),
                label + ": engine Q must reach target");
        assertEquals(initialP, ledger.expectedNextOffset(),
                label + ": committed P must remain unchanged while accumulating before expiry");
        assertEquals(initialP, port.engineP(),
                label + ": engine P must remain unchanged while accumulating before expiry");
        assertParserEqualsTracked(label + "-accumulate-final");
        return added;
    }

    /**
     * 为当前未提交区间 [P,Q) 独立构造完整账本预览，不修改已提交账本。
     */
    public A03ExpectedLedger.BatchPlan previewPendingPlan(String label) {
        ensureTrackingStart(label);
        long p = ledger.expectedNextOffset();
        long q = pendingNextOffset.longValue();
        if (q <= p) {
            throw new AssertionError(label + ": no pending offsets to preview; P=" + p
                    + ", Q=" + q);
        }
        assertEquals(q, port.engineQ(),
                label + ": engine Q must equal tracked pending Q for preview");
        assertEquals(p, port.engineP(),
                label + ": engine committed P must equal ledger P for preview");
        List<A03ExpectedLedger.PolledRecord> range = collectPolledRange(label, p, q);
        return ledger.previewCommitRange(p, range);
    }

    /**
     * 未到期阶段累计口径断言（IT 与离线共用）：按实际 [P,Q) 区间预览整个累计增量，
     * 核对有效/无效数量为累计值而非本轮增量，且未提前写库或提交。
     */
    public A03ExpectedLedger.BatchPlan assertPendingStage(String label, long expectedP,
                                                         long expectedQ, int expectedValid,
                                                         int expectedInvalid) {
        ensureTrackingStart(label);
        long p = ledger.expectedNextOffset();
        long q = port.engineQ();
        assertEquals(expectedP, p, label + ": expected committed P");
        assertEquals(expectedQ, q, label + ": expected engine Q");
        assertEquals(pendingNextOffset.longValue(), q,
                label + ": tracked pending Q must equal engine Q for stage");
        assertEquals(expectedP, port.engineP(), label + ": engine committed P must equal expected P");
        A03ExpectedLedger.BatchPlan plan = previewPendingPlan(label + "-preview");
        assertEquals(expectedP, plan.getOldOffset(), label + ": stage plan oldOffset");
        assertEquals(expectedQ, plan.getNewOffset(), label + ": stage plan newOffset");
        assertEquals(expectedValid, plan.getValidCount(),
                label + ": cumulative stage valid count");
        assertEquals(expectedInvalid, plan.getInvalidCount(),
                label + ": cumulative stage invalid count");
        appendEvidence(label + " stage range=[" + expectedP + "," + expectedQ
                + ") valid=" + plan.getValidCount()
                + " invalid=" + plan.getInvalidCount()
                + " writes=" + plan.getWrites().size());
        return plan;
    }

    /**
     * A58/A59 注入前跨批证据校验：同一提交区间至少两次非空 poll，至少两批有有效贡献，
     * 各批位置连续覆盖 [P,Q)，且尚未发生提前写入。
     */
    public void assertCrossBatchBeforeExpiry(String label, A03ExpectedLedger.BatchPlan plan) {
        ensureTrackingStart(label);
        if (plan == null) {
            throw new AssertionError(label + ": cross-batch plan is null");
        }
        long p = ledger.expectedNextOffset();
        long q = pendingNextOffset.longValue();
        assertEquals(p, plan.getOldOffset(), label + ": plan oldOffset must equal ledger P");
        assertEquals(q, plan.getNewOffset(), label + ": plan newOffset must equal pending Q");
        assertEquals(plan.getNewOffset(), port.engineQ(),
                label + ": engine Q must equal plan newOffset before injection");
        assertEquals(p, port.engineP(),
                label + ": committed P must stay unchanged before injection");
        List<BatchEvidence> contributing = new ArrayList<>();
        for (BatchEvidence batch : epochBatches) {
            if (batch.endOffset <= p || batch.startOffset >= plan.getNewOffset()) {
                continue;
            }
            contributing.add(batch);
        }
        long cursor = p;
        for (BatchEvidence batch : contributing) {
            assertEquals(cursor, batch.startOffset,
                    label + ": cross-batch positions must be contiguous without gaps or overlap");
            cursor = batch.endOffset;
        }
        assertEquals(plan.getNewOffset(), cursor,
                label + ": cross-batch positions must cover [" + p + ", " + plan.getNewOffset()
                        + "); batches=" + describeBatches(contributing));
        int nonEmptyPolls = contributing.size();
        int validBatches = 0;
        for (BatchEvidence batch : contributing) {
            if (batch.validCount > 0) {
                validBatches++;
            }
        }
        List<Long> planOffsets = new ArrayList<>();
        for (BatchEvidence batch : contributing) {
            planOffsets.addAll(batch.offsets);
        }
        assertEquals(plan.getOffsets(), planOffsets,
                label + ": cross-batch offsets must match full plan offsets");
        assertTrue(nonEmptyPolls >= 2,
                label + ": injection precondition requires at least two non-empty polls; "
                        + "actual=" + nonEmptyPolls + ", batches="
                        + describeBatches(contributing));
        assertTrue(validBatches >= 2,
                label + ": injection precondition requires at least two batches with valid "
                        + "contributions; actual=" + validBatches + ", batches="
                        + describeBatches(contributing));
        appendEvidence(label + " crossBatch range=[" + p + "," + plan.getNewOffset()
                + ") nonEmptyPolls=" + nonEmptyPolls + " validBatches=" + validBatches
                + " batches=" + describeBatches(contributing));
    }

    /**
     * 到期成功提交轮：允许批后、空 poll 或追平无 poll 尾批提交一次；
     * 完整核对 [P,Q) 账本、写序列、提交记录、持久化快照与事务 SID。
     */
    public A03ExpectedLedger.BatchPlan commitDueRound(String label,
                                                      boolean allowPostCommitHookException,
                                                      boolean allowReplayBackoff) {
        ensureTrackingStart(label);
        long p = ledger.expectedNextOffset();
        long qBefore = port.engineQ();
        assertEquals(pendingNextOffset.longValue(), qBefore,
                label + ": engine Q must equal tracked pending Q before due round");
        assertEquals(p, port.engineP(),
                label + ": engine committed P must equal ledger P before due round");
        KafkaStatsConsumerEngine.State stateBefore = port.state();
        if (stateBefore != KafkaStatsConsumerEngine.State.READY
                && stateBefore != KafkaStatsConsumerEngine.State.WAITING_END) {
            throw new AssertionError(label + ": due round requires READY or WAITING_END, actual="
                    + stateBefore);
        }
        RoundPre pre = capture(label, true);
        port.processOnce();
        assertEquals(pre.clockBefore, port.clockNanos(),
                label + ": clock must stay frozen during due round");
        List<PollView> newPolls = port.pollsSince(pre.pollsBefore);
        assertTrue(newPolls.size() <= 1,
                label + ": due round must perform at most one poll, actual=" + newPolls.size());
        PollKind kind = handlePolls(label, qBefore, newPolls);
        long newQ = port.engineQ();
        if (newQ <= p) {
            throw new AssertionError(label + ": due round committed no pending range; P=" + p
                    + ", Q=" + newQ + ", poll=" + kind);
        }
        return finishSuccessfulCommit(label, pre, kind, newQ,
                allowPostCommitHookException, allowReplayBackoff);
    }

    /**
     * 到期受控推进至目标 Q 的提交驱动：每次到期轮最多一次 poll/一次提交；
     * 无待提交数据且 poll 为空时冻结时钟继续有界等待；每次成功提交后仅在仍有目标
     * 待提交数据时显式推进一个提交间隔，随后再次到期；不重试已触发提交。
     */
    public List<A03ExpectedLedger.BatchPlan> commitToTarget(String label, long targetQ,
                                                            int maxRounds, long maxElapsedMillis,
                                                            boolean allowReplayBackoffFirst) {
        requirePositiveBounds(maxRounds, maxElapsedMillis);
        long timeoutNanos = TimeUnit.MILLISECONDS.toNanos(maxElapsedMillis);
        ensureTrackingStart(label);
        List<A03ExpectedLedger.BatchPlan> plans = new ArrayList<>();
        int rounds = 0;
        long startWall = port.wallNanos();
        while (ledger.expectedNextOffset() < targetQ) {
            long elapsedNanos = port.wallNanos() - startWall;
            if (rounds >= maxRounds) {
                throw boundFailure(label, "commitToTarget", targetQ, rounds, maxRounds,
                        maxElapsedMillis, false, elapsedNanos);
            }
            if (elapsedNanos > timeoutNanos) {
                throw boundFailure(label, "commitToTarget", targetQ, rounds, maxRounds,
                        maxElapsedMillis, true, elapsedNanos);
            }
            rounds++;
            long p = ledger.expectedNextOffset();
            long qBefore = port.engineQ();
            if (qBefore != p) {
                throw new AssertionError(label + ": commitToTarget requires no pending range at "
                        + "expiry round start; P=" + p + ", Q=" + qBefore
                        + ", pending=" + pendingNextOffset + ", round=" + rounds);
            }
            assertEquals(pendingNextOffset.longValue(), qBefore,
                    label + ": tracked pending Q must equal engine Q before expiry round "
                            + rounds);
            assertEquals(p, port.engineP(),
                    label + ": engine P must equal ledger P before expiry round " + rounds);
            KafkaStatsConsumerEngine.State stateBefore = port.state();
            if (stateBefore != KafkaStatsConsumerEngine.State.READY
                    && stateBefore != KafkaStatsConsumerEngine.State.WAITING_END) {
                throw new AssertionError(label + ": expiry round requires READY or WAITING_END, "
                        + "actual=" + stateBefore + ", round=" + rounds);
            }
            boolean allowBackoff = allowReplayBackoffFirst && rounds == 1;
            RoundPre pre = capture(label + "-r" + rounds, true);
            port.processOnce();
            assertEquals(pre.clockBefore, port.clockNanos(),
                    label + ": clock must stay frozen during expiry round " + rounds);
            List<PollView> newPolls = port.pollsSince(pre.pollsBefore);
            assertTrue(newPolls.size() <= 1,
                    label + ": expiry round must perform at most one poll, actual="
                            + newPolls.size() + ", round=" + rounds);
            PollKind kind = handlePolls(label + "-r" + rounds, qBefore, newPolls);
            long newQ = port.engineQ();
            if (kind == PollKind.NON_EMPTY && newQ > targetQ) {
                throw targetFailure(label, "commitToTarget", targetQ, rounds,
                        "poll advanced Q past target after expiry");
            }
            int commitDelta = port.committer().getCommitCallCount() - pre.commitsBefore;
            if (commitDelta > 1) {
                throw new AssertionError(label + ": expiry round must commit at most once, "
                        + "actual=" + commitDelta + ", round=" + rounds);
            }
            if (commitDelta == 1) {
                A03ExpectedLedger.BatchPlan plan = finishSuccessfulCommit(
                        label + "-r" + rounds, pre, kind, newQ, false, allowBackoff);
                plans.add(plan);
                if (ledger.expectedNextOffset() < targetQ) {
                    port.advanceSeconds(port.flushIntervalSeconds());
                }
                continue;
            }
            assertEquals(0, port.writeCount() - pre.writesBefore,
                    label + ": expiry round without commit must not write");
            assertEquals(0, port.committer().getReadCallCount() - pre.readsBefore,
                    label + ": expiry round without commit must not read");
            assertEquals(0, port.committer().getInitializeCallCount() - pre.initBefore,
                    label + ": expiry round without commit must not init");
            assertEquals(0, port.committer().getPostCommitHookInvocationCount() - pre.hooksBefore,
                    label + ": expiry round without commit must not invoke hook");
            long pending = pendingNextOffset.longValue();
            if (pending != p) {
                throw new AssertionError(label + ": pending range [" + p + "," + pending
                        + ") was not committed at expiry; round=" + rounds
                        + ", poll=" + kind + ", P=" + p + ", Q=" + port.engineQ());
            }
            assertEquals(p, port.engineP(),
                    label + ": engine P must remain unchanged on idle expiry round");
            assertEquals(p, port.engineQ(),
                    label + ": engine Q must remain unchanged on idle expiry round");
            List<Long> deltaSleeps = sleepsSince(pre.sleepsBefore);
            int sleepIndex = 0;
            if (allowBackoff && sleepIndex < deltaSleeps.size()
                    && deltaSleeps.get(sleepIndex).longValue() == port.retryBackoffMs()) {
                sleepIndex++;
            }
            KafkaStatsConsumerEngine.State stateAfter = port.state();
            if (kind == PollKind.NONE) {
                assertEquals(KafkaStatsConsumerEngine.State.WAITING_END, stateAfter,
                        label + ": idle no-poll expiry round must enter WAITING_END");
                if (sleepIndex >= deltaSleeps.size()
                        || deltaSleeps.get(sleepIndex).longValue() != port.pollTimeoutMs()) {
                    throw new AssertionError(label + ": idle tail expiry round must pause "
                            + "pollTimeoutMs=" + port.pollTimeoutMs()
                            + ", actual sleeps=" + deltaSleeps);
                }
                sleepIndex++;
            } else {
                assertEquals(PollKind.EMPTY, kind, label + ": idle poll must be empty");
                assertEquals(KafkaStatsConsumerEngine.State.READY, stateAfter,
                        label + ": idle empty-poll expiry round must stay READY");
            }
            assertEquals(deltaSleeps.size(), sleepIndex,
                    label + ": unexpected sleeps on idle expiry round: " + deltaSleeps);
            assertParserEqualsTracked(label + "-r" + rounds + "-idle");
            port.verifyPersisted(label + "-r" + rounds + "-idle",
                    ledger.expectedSnapshot());
            appendEvidence(label + " expiryRound=" + rounds + " idle kind=" + kind
                    + " P=" + p + " Q=" + p + " sleeps=" + deltaSleeps);
        }
        assertEquals(targetQ, ledger.expectedNextOffset(),
                label + ": commitToTarget must reach target");
        assertEquals(targetQ, pendingNextOffset.longValue(),
                label + ": tracked pending Q must equal target");
        return plans;
    }

    public static void assertInjectedFaultCommitRecord(String label,
                                                       A03CommitBoundaryCommitter.CallRecord record) {
        if (record == null) {
            throw new AssertionError(label + ": missing failed commit record");
        }
        Class<? extends Throwable> injectedType =
                A03MyBatisFaultInterceptor.InjectedFaultException.class;
        int actualHits = record.countExceptionType(injectedType);
        boolean rootIsInjected = record.exceptionRootCauseIs(injectedType);
        boolean chainComplete = record.exceptionChainComplete();
        boolean verificationFailure = record.exceptionChainHasVerificationFailure();
        boolean injectedOnly = record.exceptionChainIsInjectedFaultOnly(1);
        boolean valid = record.hasFailureDetail()
                && actualHits == 1
                && rootIsInjected
                && chainComplete
                && !verificationFailure
                && injectedOnly
                && record.getInjectedFaultHits() == 1
                && record.hasInjectedFaultCause()
                && !record.isVerificationFailure();
        if (!valid) {
            throw new AssertionError(label + ": commit failure must contain exactly one "
                    + "interceptor-injected fault in the real cause chain with injected root cause "
                    + "and no verification failure; top=" + record.getExceptionClass()
                    + ", chain=" + record.exceptionTypeChain()
                    + ", hits=" + actualHits
                    + ", rootIsInjected=" + rootIsInjected
                    + ", chainComplete=" + chainComplete
                    + ", verificationFailure=" + verificationFailure
                    + ", injectedOnly=" + injectedOnly);
        }
    }

    /**
     * 到期回滚故障轮：追平无 poll 尾批触发一次提交并注入故障；独立核对完整 [P,Q)
     * 账本与写入前缀、失败提交记录、恢复读与回滚后的持久化基线。
     */
    public A03ExpectedLedger.BatchPlan triggerFaultCommit(String label,
                                                          A03ExpectedLedger.BatchPlan expectedPlan,
                                                          int expectedWriteCount,
                                                          boolean expectRecoveryReadFailure) {
        ensureTrackingStart(label);
        long p = ledger.expectedNextOffset();
        long qBefore = port.engineQ();
        assertEquals(pendingNextOffset.longValue(), qBefore,
                label + ": engine Q must equal tracked pending Q before fault commit");
        assertEquals(p, port.engineP(),
                label + ": engine committed P must equal ledger P before fault commit");
        KafkaStatsConsumerEngine.State stateBefore = port.state();
        if (stateBefore != KafkaStatsConsumerEngine.State.READY
                && stateBefore != KafkaStatsConsumerEngine.State.WAITING_END) {
            throw new AssertionError(label + ": fault round requires READY or WAITING_END, "
                    + "actual=" + stateBefore);
        }
        if (qBefore <= p) {
            throw new AssertionError(label + ": fault round requires pending range; P=" + p
                    + ", Q=" + qBefore);
        }
        List<A03ExpectedLedger.PolledRecord> range = collectPolledRange(label, p, qBefore);
        A03ExpectedLedger.BatchPlan plan = ledger.previewCommitRange(p, range);
        if (expectedPlan != null) {
            assertEquals(expectedPlan.getOldOffset(), plan.getOldOffset(),
                    label + ": expected plan oldOffset mismatch");
            assertEquals(expectedPlan.getNewOffset(), plan.getNewOffset(),
                    label + ": expected plan newOffset mismatch");
            assertEquals(expectedPlan.getOffsets(), plan.getOffsets(),
                    label + ": expected plan offsets mismatch");
            assertEquals(expectedPlan.getValidCount(), plan.getValidCount(),
                    label + ": expected plan valid count mismatch");
            assertEquals(expectedPlan.getInvalidCount(), plan.getInvalidCount(),
                    label + ": expected plan invalid count mismatch");
            assertEquals(expectedPlan.getWrites().size(), plan.getWrites().size(),
                    label + ": expected plan write count mismatch");
        }
        if (expectedWriteCount < 1 || expectedWriteCount > plan.getWrites().size()) {
            throw new AssertionError(label + ": expected write prefix out of range: "
                    + expectedWriteCount + " vs " + plan.getWrites().size());
        }
        RoundPre pre = capture(label, true);
        port.processOnce();
        assertEquals(pre.clockBefore, port.clockNanos(),
                label + ": clock must stay frozen during fault round");
        List<PollView> newPolls = port.pollsSince(pre.pollsBefore);
        assertTrue(newPolls.isEmpty(),
                label + ": fault commit round must not poll; fault callback must not depend on "
                        + "the latest poll; actualPolls=" + newPolls.size());
        assertParserEqualsTracked(label + "-fault-parser");
        int commitDelta = port.committer().getCommitCallCount() - pre.commitsBefore;
        assertEquals(1, commitDelta,
                label + ": expected exactly one failed commit attempt");
        A03CommitBoundaryCommitter.CallRecord commit = port.committer().getLastCommit();
        assertNotNull(commit, label + ": missing failed commit record");
        assertTrue(commit.isFailed(), label + ": commit must be failed");
        assertFalse(commit.isSucceeded(), label + ": failed commit must not succeed");
        assertFalse(commit.isInjected(), label + ": commit record must not be injected flag");
        assertInjectedFaultCommitRecord(label, commit);
        assertNull(commit.getPostCommitHookExceptionClass(),
                label + ": unexpected post-commit hook exception");
        assertEquals(p, commit.getOldOffset().longValue(),
                label + ": failed commit oldOffset mismatch");
        assertEquals(plan.getNewOffset(), commit.getNewOffset().longValue(),
                label + ": failed commit newOffset mismatch");
        assertEquals(Boolean.valueOf(plan.isHasIncrements()), commit.getHasIncrements(),
                label + ": failed commit hasIncrements mismatch");
        assertEquals(plan.getBatchSuccess(), commit.getTotalSuccess(),
                label + ": failed commit success total mismatch");
        assertEquals(plan.getBatchError(), commit.getTotalError(),
                label + ": failed commit error total mismatch");

        List<WriteView> writes = port.writesSince(pre.writesBefore);
        assertEquals(expectedWriteCount, writes.size(),
                label + ": fault write prefix count mismatch; expected=" + expectedWriteCount
                        + ", actual=" + writes.size());
        for (int i = 0; i < expectedWriteCount; i++) {
            assertWriteMatchesExpected(label + "-fault-write#" + (i + 1), writes.get(i),
                    plan.getWrites().get(i));
        }
        assertWritePrefixConsistency(label + "-fault-writes", writes, 0, expectedWriteCount);
        String txSid = writes.get(0).getConnectionSid();

        int readDelta = port.committer().getReadCallCount() - pre.readsBefore;
        assertEquals(1, readDelta,
                label + ": failed commit must perform exactly one recovery read");
        A03CommitBoundaryCommitter.CallRecord recoveryRead = port.committer().getLastRead();
        assertNotNull(recoveryRead, label + ": missing recovery read record");
        int injectedReadDelta = port.committer().getInjectedReadFailureCount()
                - pre.injectedReadsBefore;
        List<Long> deltaSleeps = sleepsSince(pre.sleepsBefore);
        if (expectRecoveryReadFailure) {
            assertTrue(recoveryRead.isInjected(), label + ": recovery read must be injected");
            assertTrue(recoveryRead.isFailed(), label + ": recovery read must fail");
            assertEquals("InjectedRecoveryReadException", recoveryRead.getExceptionClass(),
                    label + ": recovery read exception class mismatch");
            assertNull(recoveryRead.getReturnedOffset(),
                    label + ": failed recovery read must not return offset");
            assertEquals(1, injectedReadDelta,
                    label + ": expected one injected recovery read failure");
            assertEquals(KafkaStatsConsumerEngine.State.RECOVERING, port.state(),
                    label + ": engine must remain RECOVERING after read failure");
            assertEquals(Collections.singletonList(port.retryBackoffMs()), deltaSleeps,
                    label + ": recovery read failure must back off retryBackoffMs");
        } else {
            assertTrue(recoveryRead.isSucceeded(), label + ": recovery read must succeed");
            assertFalse(recoveryRead.isFailed(), label + ": recovery read must not fail");
            assertFalse(recoveryRead.isInjected(), label + ": recovery read must not inject");
            assertEquals(p, recoveryRead.getReturnedOffset().longValue(),
                    label + ": recovery read must return P");
            assertEquals(0, injectedReadDelta,
                    label + ": unexpected injected recovery read failure");
            assertEquals(KafkaStatsConsumerEngine.State.READY, port.state(),
                    label + ": engine must recover to READY after rollback");
            assertTrue(deltaSleeps.isEmpty(),
                    label + ": successful recovery after rollback must not sleep: "
                            + deltaSleeps);
        }
        assertEquals(0, port.committer().getInitializeCallCount() - pre.initBefore,
                label + ": fault recovery must not initialize offset");
        assertEquals(0, port.committer().getPostCommitHookInvocationCount() - pre.hooksBefore,
                label + ": fault recovery must not invoke post-commit hook");
        assertEquals(p, port.engineP(), label + ": engine P must remain committed P");
        assertEquals(p, port.engineQ(), label + ": engine Q must return to committed P");
        String postSid = port.verifyPersisted(label + "-fault-rollback",
                ledger.expectedSnapshot());
        assertNonBlankSid(label + "-fault-pre", pre.preSid);
        assertNonBlankSid(label + "-fault-tx", txSid);
        assertNonBlankSid(label + "-fault-rollback", postSid);
        pendingNextOffset = p;
        epochBatches.clear();
        appendEvidence(label + " faultCommit range=[" + p + "," + plan.getNewOffset()
                + ") offsets=" + plan.getOffsets()
                + " valid=" + plan.getValidCount()
                + " invalid=" + plan.getInvalidCount()
                + " writePrefix=" + expectedWriteCount + "/" + plan.getWrites().size()
                + " txSid=" + txSid
                + " recoveryReadFailure=" + expectRecoveryReadFailure
                + " sleeps=" + deltaSleeps);
        return plan;
    }

    /**
     * 追平无积压到期尾轮：不得 poll、解析、提交或写入；保持 WAITING_END 并暂停 pollTimeoutMs。
     */
    public void idleTailExpiryRound(String label) {
        ensureTrackingStart(label);
        long p = ledger.expectedNextOffset();
        long q = port.engineQ();
        assertEquals(p, q, label + ": idle tail round requires P=Q before round");
        assertEquals(pendingNextOffset.longValue(), q,
                label + ": tracked pending Q must equal P for idle tail round");
        assertEquals(p, port.engineP(),
                label + ": engine P must equal ledger P before idle tail round");
        RoundPre pre = capture(label, true);
        port.processOnce();
        assertEquals(pre.clockBefore, port.clockNanos(),
                label + ": clock must stay frozen during idle tail round");
        assertTrue(port.pollsSince(pre.pollsBefore).isEmpty(),
                label + ": idle tail round must not poll");
        assertParserEqualsTracked(label + "-idle-tail-parser");
        assertEquals(pre.writesBefore, port.writeCount(),
                label + ": idle tail round must not write");
        assertEquals(pre.commitsBefore, port.committer().getCommitCallCount(),
                label + ": idle tail round must not commit");
        assertEquals(pre.readsBefore, port.committer().getReadCallCount(),
                label + ": idle tail round must not read");
        assertEquals(pre.initBefore, port.committer().getInitializeCallCount(),
                label + ": idle tail round must not initialize offset");
        assertEquals(KafkaStatsConsumerEngine.State.WAITING_END, port.state(),
                label + ": idle tail round must be WAITING_END");
        List<Long> deltaSleeps = sleepsSince(pre.sleepsBefore);
        assertEquals(Collections.singletonList(port.pollTimeoutMs()), deltaSleeps,
                label + ": idle tail round must pause pollTimeoutMs only");
        port.verifyPersisted(label + "-idle-tail-post", ledger.expectedSnapshot());
        appendEvidence(label + " idleTail P=" + p + " sleeps=" + deltaSleeps);
    }

    /**
     * 到期空 poll 且无待提交增量：不得写入或提交，保持 READY 与 Q 不变。
     */
    public void idleEmptyPollExpiryRound(String label) {
        ensureTrackingStart(label);
        long p = ledger.expectedNextOffset();
        long q = port.engineQ();
        assertEquals(p, q, label + ": idle empty-poll round requires P=Q before round");
        assertEquals(pendingNextOffset.longValue(), q,
                label + ": tracked pending Q must equal P for idle empty-poll round");
        assertEquals(p, port.engineP(),
                label + ": engine P must equal ledger P before idle empty-poll round");
        RoundPre pre = capture(label, true);
        port.processOnce();
        assertEquals(pre.clockBefore, port.clockNanos(),
                label + ": clock must stay frozen during idle empty-poll round");
        List<PollView> newPolls = port.pollsSince(pre.pollsBefore);
        assertEquals(1, newPolls.size(),
                label + ": idle empty-poll round must perform exactly one poll");
        assertTrue(newPolls.get(0).isEmpty(),
                label + ": idle round poll must be empty");
        assertParserEqualsTracked(label + "-idle-empty-parser");
        assertEquals(pre.writesBefore, port.writeCount(),
                label + ": idle empty-poll round must not write");
        assertEquals(pre.commitsBefore, port.committer().getCommitCallCount(),
                label + ": idle empty-poll round must not commit");
        assertEquals(pre.readsBefore, port.committer().getReadCallCount(),
                label + ": idle empty-poll round must not read");
        assertEquals(pre.initBefore, port.committer().getInitializeCallCount(),
                label + ": idle empty-poll round must not initialize offset");
        assertTrue(sleepsSince(pre.sleepsBefore).isEmpty(),
                label + ": idle empty-poll round must not sleep");
        assertEquals(KafkaStatsConsumerEngine.State.READY, port.state(),
                label + ": idle empty-poll round must stay READY");
        assertEquals(p, port.engineQ(),
                label + ": idle empty-poll round must not advance Q");
        port.verifyPersisted(label + "-idle-empty-post", ledger.expectedSnapshot());
        appendEvidence(label + " idleEmptyPoll P=" + p + " Q=" + q);
    }

    /**
     * 恢复完成后同步跟踪位置到已提交 P（例如重放路径），并开启新的跨批证据周期。
     */
    public void syncAfterRecovery(String label) {
        long p = ledger.expectedNextOffset();
        long q = port.engineQ();
        assertEquals(p, q, label + ": engine Q must equal committed P after recovery");
        assertEquals(p, port.engineP(), label + ": engine P must equal committed P after recovery");
        assertEquals(KafkaStatsConsumerEngine.State.READY, port.state(),
                label + ": engine must be READY after recovery sync");
        assertParserEqualsTracked(label + "-sync-parser");
        pendingNextOffset = q;
        epochBatches.clear();
        appendEvidence(label + " syncAfterRecovery P=" + p + " Q=" + q);
    }

    public void assertParserCounts(String label) {
        assertParserEqualsTracked(label);
    }

    public int getTrackedParseTotal() { return trackedParseTotal; }

    public int getTrackedParseValid() { return trackedParseValid; }

    public int getTrackedParseInvalid() { return trackedParseInvalid; }

    public long getPendingNextOffset() {
        if (pendingNextOffset == null) {
            throw new IllegalStateException("driver not initialized");
        }
        return pendingNextOffset;
    }

    public List<BatchEvidence> getAllBatches() {
        return Collections.unmodifiableList(new ArrayList<>(allBatches));
    }

    public List<BatchEvidence> getEpochBatches() {
        return Collections.unmodifiableList(new ArrayList<>(epochBatches));
    }

    public static void assertWriteMatchesExpected(String label, WriteView event,
                                                  A03ExpectedLedger.WriteExpectation expected) {
        if (event == null) {
            throw new AssertionError(label + ": write event is null");
        }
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

    public static void assertWritePrefixConsistency(String label, List<WriteView> writes,
                                                    int fromIndex, int count) {
        if (count <= 0) {
            return;
        }
        WriteView first = writes.get(fromIndex);
        String sid = first.getConnectionSid();
        Object batchTime = first.getParams().get("batchTime");
        for (int i = 1; i < count; i++) {
            WriteView event = writes.get(fromIndex + i);
            assertEquals(sid, event.getConnectionSid(),
                    label + ": write SID must be identical within transaction at index " + i);
            assertEquals(batchTime, event.getParams().get("batchTime"),
                    label + ": batchTime must be identical within transaction at index " + i);
        }
    }

    private static void assertNonBlankSid(String label, String sid) {
        assertNotNull(sid, label + ": null SID");
        assertFalse(sid.trim().isEmpty(), label + ": blank SID");
    }

    private A03ExpectedLedger.BatchPlan finishSuccessfulCommit(
            String label, RoundPre pre, PollKind kind, long newQ,
            boolean allowPostCommitHookException, boolean allowReplayBackoff) {
        assertEquals(pendingNextOffset.longValue(), newQ,
                label + ": engine Q must equal tracked pending Q after commit round");
        assertTrue(newQ > pre.p,
                label + ": commit round must advance beyond P; P=" + pre.p
                        + ", Q=" + newQ + ", poll=" + kind);
        int commitDelta = port.committer().getCommitCallCount() - pre.commitsBefore;
        assertEquals(1, commitDelta,
                label + ": expected exactly one commit call, actual=" + commitDelta);
        List<A03ExpectedLedger.PolledRecord> range =
                collectPolledRange(label, pre.p, newQ);
        A03ExpectedLedger.BatchPlan plan =
                ledger.previewCommitRange(pre.p, range);
        assertEquals(newQ, plan.getNewOffset(),
                label + ": plan newOffset must equal engine Q");

        A03CommitBoundaryCommitter.CallRecord commit = port.committer().getLastCommit();
        assertNotNull(commit, label + ": missing commit record");
        assertTrue(commit.isSucceeded(), label + ": commit must succeed");
        assertFalse(commit.isFailed(), label + ": commit must not fail");
        assertFalse(commit.isInjected(), label + ": commit record must not be injected flag");
        assertNull(commit.getExceptionClass(), label + ": commit exception class must be null");
        assertNull(commit.getRootCauseClass(), label + ": commit root cause must be null");
        assertEquals(0, commit.getInjectedFaultHits(),
                label + ": commit must not contain injected fault hits");
        assertFalse(commit.hasInjectedFaultCause(),
                label + ": commit must not have injected fault cause");
        assertFalse(commit.isVerificationFailure(),
                label + ": commit must not be verification failure");
        assertEquals(pre.p, commit.getOldOffset().longValue(),
                label + ": commit oldOffset mismatch");
        assertEquals(newQ, commit.getNewOffset().longValue(),
                label + ": commit newOffset mismatch");
        assertEquals(Boolean.valueOf(plan.isHasIncrements()), commit.getHasIncrements(),
                label + ": commit hasIncrements mismatch");
        assertEquals(plan.getBatchSuccess(), commit.getTotalSuccess(),
                label + ": commit success total mismatch");
        assertEquals(plan.getBatchError(), commit.getTotalError(),
                label + ": commit error total mismatch");
        int hookDelta = port.committer().getPostCommitHookInvocationCount()
                - pre.hooksBefore;
        if (allowPostCommitHookException) {
            assertEquals(1, hookDelta, label + ": expected post-commit hook invoked once");
            assertNotNull(commit.getPostCommitHookExceptionClass(),
                    label + ": expected post-commit hook exception recorded");
        } else {
            assertEquals(0, hookDelta, label + ": post-commit hook must not run");
            assertNull(commit.getPostCommitHookExceptionClass(),
                    label + ": unexpected post-commit hook exception");
        }

        int readDelta = port.committer().getReadCallCount() - pre.readsBefore;
        int initDelta = port.committer().getInitializeCallCount() - pre.initBefore;
        assertEquals(0, initDelta, label + ": commit round must not initialize offset");
        if (allowPostCommitHookException) {
            assertEquals(1, readDelta,
                    label + ": post-commit hook exception must trigger one recovery read");
            A03CommitBoundaryCommitter.CallRecord recoveryRead =
                    port.committer().getLastRead();
            assertNotNull(recoveryRead, label + ": missing post-commit recovery read");
            assertTrue(recoveryRead.isSucceeded(),
                    label + ": post-commit recovery read must succeed");
            assertFalse(recoveryRead.isFailed());
            assertFalse(recoveryRead.isInjected());
            assertEquals(newQ, recoveryRead.getReturnedOffset().longValue(),
                    label + ": post-commit recovery read must confirm Q");
        } else {
            assertEquals(0, readDelta,
                    label + ": successful commit must not perform recovery read");
        }

        List<WriteView> writes = port.writesSince(pre.writesBefore);
        assertEquals(plan.getWrites().size(), writes.size(),
                label + ": committed write count mismatch; expected="
                        + plan.getWrites().size() + ", actual=" + writes.size());
        for (int i = 0; i < plan.getWrites().size(); i++) {
            assertWriteMatchesExpected(label + "-write#" + (i + 1), writes.get(i),
                    plan.getWrites().get(i));
        }
        assertWritePrefixConsistency(label + "-writes", writes, 0, writes.size());
        String txSid = writes.get(0).getConnectionSid();

        List<Long> deltaSleeps = sleepsSince(pre.sleepsBefore);
        int sleepIndex = 0;
        if (allowReplayBackoff && sleepIndex < deltaSleeps.size()
                && deltaSleeps.get(sleepIndex).longValue() == port.retryBackoffMs()) {
            sleepIndex++;
        }
        boolean expectTailTimeout = kind == PollKind.NONE
                && !allowPostCommitHookException;
        if (expectTailTimeout) {
            if (sleepIndex >= deltaSleeps.size()
                    || deltaSleeps.get(sleepIndex).longValue() != port.pollTimeoutMs()) {
                throw new AssertionError(label + ": tail commit must pause pollTimeoutMs="
                        + port.pollTimeoutMs() + ", actual sleeps=" + deltaSleeps);
            }
            sleepIndex++;
        }
        assertEquals(deltaSleeps.size(), sleepIndex,
                label + ": unexpected sleeps during commit round: " + deltaSleeps);

        if (kind == PollKind.NONE) {
            assertEquals(KafkaStatsConsumerEngine.State.WAITING_END, port.state(),
                    label + ": no-poll tail commit must enter WAITING_END");
        } else if (!allowPostCommitHookException) {
            assertEquals(KafkaStatsConsumerEngine.State.READY, port.state(),
                    label + ": poll-based commit must keep READY");
        } else {
            KafkaStatsConsumerEngine.State state = port.state();
            assertTrue(state == KafkaStatsConsumerEngine.State.READY
                            || state == KafkaStatsConsumerEngine.State.WAITING_END,
                    label + ": post-commit recovery must be READY or WAITING_END, actual="
                            + state);
        }

        ledger.commitPreview(plan);
        String postSid = port.verifyPersisted(label + "-post", ledger.expectedSnapshot());
        assertNonBlankSid(label + "-pre", pre.preSid);
        assertNonBlankSid(label + "-tx", txSid);
        assertNonBlankSid(label + "-post", postSid);
        pendingNextOffset = newQ;
        appendEvidence(label + " commit range=[" + pre.p + "," + newQ + ") poll=" + kind
                + " offsets=" + plan.getOffsets()
                + " valid=" + plan.getValidCount()
                + " invalid=" + plan.getInvalidCount()
                + " writes=" + plan.getWrites().size()
                + " newOffset=" + plan.getNewOffset()
                + " txSid=" + txSid
                + " postSnapSid=" + postSid
                + " hookException=" + allowPostCommitHookException
                + " sleeps=" + deltaSleeps);
        return plan;
    }

    private PollKind handlePolls(String label, long qBefore, List<PollView> newPolls) {
        if (newPolls.isEmpty()) {
            assertParserEqualsTracked(label + "-nopoll");
            assertEquals(qBefore, port.engineQ(),
                    label + ": no-poll round must not move Q");
            return PollKind.NONE;
        }
        PollView poll = newPolls.get(0);
        if (poll.isEmpty()) {
            assertParserEqualsTracked(label + "-emptypoll");
            assertEquals(qBefore, port.engineQ(),
                    label + ": empty poll must not move Q");
            return PollKind.EMPTY;
        }
        long pollEnd = verifyPollSlice(label, qBefore, poll);
        assertEquals(pollEnd, port.engineQ(),
                label + ": engine Q after poll must equal returned slice end");
        pendingNextOffset = pollEnd;
        return PollKind.NON_EMPTY;
    }

    private long verifyPollSlice(String label, long expectedStart, PollView poll) {
        List<A03ExpectedLedger.PolledRecord> records = poll.getRecords();
        assertFalse(records.isEmpty(), label + ": verifyPollSlice requires non-empty poll");
        assertTrue(records.size() <= port.batchSize(),
                label + ": poll returned records above max.poll.records=" + port.batchSize()
                        + ", actual=" + records.size());
        A03ExpectedLedger.BatchPlan slicePlan =
                ledger.previewPollSlice(expectedStart, records);
        int deltaTotal = records.size();
        int deltaValid = slicePlan.getValidCount();
        int deltaInvalid = slicePlan.getInvalidCount();
        int expectedTotal = trackedParseTotal + deltaTotal;
        int expectedValid = trackedParseValid + deltaValid;
        int expectedInvalid = trackedParseInvalid + deltaInvalid;
        assertEquals(expectedTotal, port.parseTotal(),
                label + ": parser total count mismatch for poll slice " + poll.getOffsets());
        assertEquals(expectedValid, port.parseValid(),
                label + ": parser valid count mismatch for poll slice " + poll.getOffsets());
        assertEquals(expectedInvalid, port.parseInvalid(),
                label + ": parser invalid count mismatch for poll slice " + poll.getOffsets());
        trackedParseTotal = expectedTotal;
        trackedParseValid = expectedValid;
        trackedParseInvalid = expectedInvalid;
        long pollEnd = expectedStart + records.size();
        int pollRound = ++pollRoundCounter;
        BatchEvidence evidence = new BatchEvidence(label, pollRound, expectedStart, pollEnd,
                poll.getOffsets(), deltaValid, deltaInvalid);
        allBatches.add(evidence);
        epochBatches.add(evidence);
        appendEvidence(label + " pollSlice round#" + pollRound + " offsets=" + poll.getOffsets()
                + " valid=" + deltaValid + " invalid=" + deltaInvalid
                + " parserTotal=" + trackedParseTotal
                + " parserValid=" + trackedParseValid
                + " parserInvalid=" + trackedParseInvalid);
        return pollEnd;
    }

    private RoundPre capture(String label, boolean verifyPersisted) {
        RoundPre pre = new RoundPre();
        pre.p = ledger.expectedNextOffset();
        pre.qBefore = port.engineQ();
        pre.pollsBefore = port.pollCount();
        pre.writesBefore = port.writeCount();
        pre.commitsBefore = port.committer().getCommitCallCount();
        pre.readsBefore = port.committer().getReadCallCount();
        pre.initBefore = port.committer().getInitializeCallCount();
        pre.injectedReadsBefore = port.committer().getInjectedReadFailureCount();
        pre.hooksBefore = port.committer().getPostCommitHookInvocationCount();
        pre.sleepsBefore = port.sleeps().size();
        pre.clockBefore = port.clockNanos();
        if (verifyPersisted) {
            pre.preSid = port.verifyPersisted(label + "-pre", ledger.expectedSnapshot());
        }
        return pre;
    }

    private void ensureTrackingStart(String label) {
        if (pendingNextOffset != null) {
            return;
        }
        long p = ledger.expectedNextOffset();
        long q = port.engineQ();
        assertEquals(p, q, label + ": engine Q must equal committed P at driver start");
        assertEquals(p, port.engineP(),
                label + ": engine committed P must equal ledger P at driver start");
        assertParserEqualsTracked(label + "-driver-start-parser");
        pendingNextOffset = q;
    }

    private void assertParserEqualsTracked(String label) {
        assertEquals(trackedParseTotal, port.parseTotal(),
                label + ": tracked parser total mismatch");
        assertEquals(trackedParseValid, port.parseValid(),
                label + ": tracked parser valid mismatch");
        assertEquals(trackedParseInvalid, port.parseInvalid(),
                label + ": tracked parser invalid mismatch");
    }

    private List<Long> sleepsSince(int sleepsBefore) {
        List<Long> all = port.sleeps();
        if (sleepsBefore < 0 || sleepsBefore > all.size()) {
            throw new AssertionError("Invalid sleeps baseline: " + sleepsBefore
                    + " vs " + all.size());
        }
        return new ArrayList<>(all.subList(sleepsBefore, all.size()));
    }

    private List<A03ExpectedLedger.PolledRecord> collectPolledRange(String label,
                                                                    long startInclusive,
                                                                    long endExclusive) {
        if (endExclusive <= startInclusive) {
            throw new AssertionError(label + ": empty polled range ["
                    + startInclusive + ", " + endExclusive + ")");
        }
        Map<Long, A03ExpectedLedger.PolledRecord> byOffset = new LinkedHashMap<>();
        for (PollView poll : port.allPollEvents()) {
            for (A03ExpectedLedger.PolledRecord record : poll.getRecords()) {
                assertEquals(port.topic(), record.getTopic(),
                        label + ": poll topic mismatch");
                assertEquals(0, record.getPartition(),
                        label + ": poll partition must be 0");
                assertNotNull(record.getValue(), label + ": null polled value");
                if (record.getOffset() < startInclusive
                        || record.getOffset() >= endExclusive) {
                    continue;
                }
                A03ExpectedLedger.PolledRecord existing = byOffset.get(record.getOffset());
                if (existing == null) {
                    byOffset.put(record.getOffset(), record);
                } else if (!existing.getValue().equals(record.getValue())) {
                    throw new AssertionError(label
                            + ": replayed offset has different value: " + record.getOffset());
                }
            }
        }
        List<A03ExpectedLedger.PolledRecord> range = new ArrayList<>();
        for (long offset = startInclusive; offset < endExclusive; offset++) {
            A03ExpectedLedger.PolledRecord record = byOffset.get(offset);
            if (record == null) {
                throw new AssertionError(label + ": polled range missing offset "
                        + offset + " in [" + startInclusive + ", " + endExclusive + ")");
            }
            range.add(record);
        }
        return range;
    }

    private BatchEvidence lastBatch() {
        if (allBatches.isEmpty()) {
            throw new AssertionError("no batch evidence recorded");
        }
        return allBatches.get(allBatches.size() - 1);
    }

    private static String describeBatches(List<BatchEvidence> batches) {
        List<String> parts = new ArrayList<>();
        for (BatchEvidence batch : batches) {
            parts.add(batch.toShortString());
        }
        return parts.toString();
    }

    private AssertionError boundFailure(String label, String scenario, long targetQ,
                                        int rounds, int maxRounds, long maxElapsedMillis,
                                        boolean timeout, long elapsedNanos) {
        long p = ledger.expectedNextOffset();
        long q = port.engineQ();
        String reason = timeout
                ? "exceeded timeout=" + maxElapsedMillis + "ms"
                : "exceeded maxRounds=" + maxRounds;
        return new AssertionError(label + ": " + scenario + " " + reason
                + "; scenario=" + port.scenario()
                + ", P=" + p + ", Q=" + q
                + ", pendingQ=" + pendingNextOffset
                + ", target=" + targetQ
                + ", actualRounds=" + rounds
                + ", elapsedMs=" + (elapsedNanos / 1_000_000L));
    }

    private AssertionError targetFailure(String label, String scenario, long targetQ,
                                         int rounds, String detail) {
        long p = ledger.expectedNextOffset();
        long q = port.engineQ();
        return new AssertionError(label + ": " + scenario + " target mismatch: " + detail
                + "; scenario=" + port.scenario()
                + ", P=" + p + ", Q=" + q
                + ", pendingQ=" + pendingNextOffset
                + ", target=" + targetQ
                + ", actualRounds=" + rounds);
    }

    private static void requirePositiveBounds(int maxRounds, long maxElapsedMillis) {
        if (maxRounds <= 0) {
            throw new IllegalArgumentException("maxRounds must be positive");
        }
        if (maxElapsedMillis <= 0) {
            throw new IllegalArgumentException("maxElapsedMillis must be positive");
        }
    }

    private void appendEvidence(String line) {
        port.appendEvidence(line);
    }
}
