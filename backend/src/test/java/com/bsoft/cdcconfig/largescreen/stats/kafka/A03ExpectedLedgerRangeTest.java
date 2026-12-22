package com.bsoft.cdcconfig.largescreen.stats.kafka;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 跨批提交区间独立预期账本离线正反例：不使用生产解析器/聚合器，
 * 由合成消息与实际 poll 位置计算 [P,Q) 预期；覆盖坏消息跳过、跨批同键合并、
 * 连续性/缺口/重复/已提交/错误消息文本/错误起点拒绝。
 */
class A03ExpectedLedgerRangeTest {

    @Test
    void previewCommitRangeAcrossPollsMergesKeysAndSkipsBadMessages() {
        String topic = A03TestMessages.TOPIC_T01;
        A03ExpectedLedger ledger = new A03ExpectedLedger(A03TestMessages.TASK_T01, topic);
        ledger.setBaselineOffset(100L);
        List<A03TestMessages.Message> messages = A03TestMessages.t01Messages();
        List<A03ExpectedLedger.PolledRecord> records = new ArrayList<>();
        for (int i = 0; i < messages.size(); i++) {
            long offset = 100L + i;
            ledger.registerMessage(offset, messages.get(i));
            records.add(record(messages.get(i), offset));
        }

        A03ExpectedLedger.BatchPlan plan = ledger.previewCommitRange(100L, records);
        assertEquals(100L, plan.getOldOffset());
        assertEquals(105L, plan.getNewOffset());
        assertEquals(Arrays.asList(100L, 101L, 102L, 103L, 104L), plan.getOffsets());
        assertEquals(4, plan.getValidCount());
        assertEquals(1, plan.getInvalidCount());
        assertEquals(2L, plan.getBatchSuccess());
        assertEquals(2L, plan.getBatchError());

        List<A03ExpectedLedger.WriteExpectation> writes = plan.getWrites();
        assertEquals(14, writes.size());
        assertEquals(A03ExpectedLedger.STMT_CAS, writes.get(0).getStatementId());
        assertEquals(100L, writes.get(0).getParams().get("oldOffset"));
        assertEquals(105L, writes.get(0).getParams().get("newOffset"));
        assertEquals(A03ExpectedLedger.STMT_CUMULATIVE, writes.get(1).getStatementId());
        assertEquals(2L, writes.get(1).getParams().get("successInc"));
        assertEquals(2L, writes.get(1).getParams().get("errorInc"));

        int hourly = 0;
        int dimDaily = 0;
        for (A03ExpectedLedger.WriteExpectation write : writes) {
            if (A03ExpectedLedger.STMT_DAILY.equals(write.getStatementId())) {
                assertEquals("2026-12-16", write.getParams().get("statDate"));
                assertEquals(2L, write.getParams().get("successInc"));
                assertEquals(2L, write.getParams().get("errorInc"));
            } else if (A03ExpectedLedger.STMT_HOURLY.equals(write.getStatementId())) {
                hourly++;
                String hour = (String) write.getParams().get("statHour");
                long increment = (Long) write.getParams().get("increment");
                if (hour.endsWith(" 09:00:00")) {
                    assertEquals(1L, increment);
                } else if (hour.endsWith(" 10:00:00")) {
                    assertEquals(2L, increment);
                } else if (hour.endsWith(" 11:00:00")) {
                    assertEquals(1L, increment);
                } else {
                    throw new AssertionError("Unexpected hour: " + hour);
                }
            } else if (A03ExpectedLedger.STMT_DIM_CUMULATIVE.equals(write.getStatementId())) {
                String key = write.getParams().get("dimType") + "|"
                        + write.getParams().get("dimValue");
                if ("TARGET_DB|A03TR01-TGT-A".equals(key)) {
                    assertEquals(2L, write.getParams().get("successInc"));
                    assertEquals(1L, write.getParams().get("errorInc"));
                } else if ("TARGET_DB|A03TR01-TGT-B".equals(key)) {
                    assertEquals(0L, write.getParams().get("successInc"));
                    assertEquals(1L, write.getParams().get("errorInc"));
                } else if ("SOURCE_DATA_SOURCE|A03TR01-SRC-A".equals(key)
                        || "SOURCE_DATA_SOURCE|A03TR01-SRC-B".equals(key)) {
                    assertEquals(1L, write.getParams().get("successInc"));
                    assertEquals(1L, write.getParams().get("errorInc"));
                } else {
                    throw new AssertionError("Unexpected dim cumulative key: " + key);
                }
            } else if (A03ExpectedLedger.STMT_DIM_DAILY.equals(write.getStatementId())) {
                dimDaily++;
                assertEquals("2026-12-16", write.getParams().get("statDate"));
            }
        }
        assertEquals(3, hourly);
        assertEquals(4, dimDaily);

        ledger.commitPreview(plan);
        assertEquals(105L, ledger.expectedNextOffset());
        A03ExpectedLedger.ExpectedSnapshot snapshot = ledger.expectedSnapshot();
        assertEquals(105L, snapshot.getNextOffset());
        assertEquals(2L, snapshot.getCumulativeSuccess());
        assertEquals(2L, snapshot.getCumulativeError());
        assertEquals(13, snapshot.totalStatRows());
    }

    @Test
    void previewCommitRangeMergesSameKeyAcrossPollBoundaries() {
        String topic = A03TestMessages.TOPIC_T02;
        A03ExpectedLedger ledger = new A03ExpectedLedger(A03TestMessages.TASK_T02, topic);
        ledger.setBaselineOffset(10L);
        List<A03TestMessages.Message> messages =
                A03TestMessages.compactMessages(topic, 700001L, 700002L, 700003L);
        List<A03ExpectedLedger.PolledRecord> records = new ArrayList<>();
        for (int i = 0; i < messages.size(); i++) {
            long offset = 10L + i;
            ledger.registerMessage(offset, messages.get(i));
            records.add(record(messages.get(i), offset));
        }

        A03ExpectedLedger.BatchPlan plan = ledger.previewCommitRange(10L, records);
        assertEquals(10L, plan.getOldOffset());
        assertEquals(13L, plan.getNewOffset());
        assertEquals(2, plan.getValidCount());
        assertEquals(1, plan.getInvalidCount());
        assertEquals(1L, plan.getBatchSuccess());
        assertEquals(1L, plan.getBatchError());
        // CAS + CUMULATIVE + DAILY + HOURLY + 2 DIM_CUMULATIVE + 2 DIM_DAILY
        assertEquals(8, plan.getWrites().size());
        int dimCumulativeKeys = 0;
        for (A03ExpectedLedger.WriteExpectation write : plan.getWrites()) {
            if (A03ExpectedLedger.STMT_DIM_CUMULATIVE.equals(write.getStatementId())) {
                dimCumulativeKeys++;
                // 同一来源/目标键跨两条消息合并为单行 (1,1)
                assertEquals(1L, write.getParams().get("successInc"));
                assertEquals(1L, write.getParams().get("errorInc"));
            }
            if (A03ExpectedLedger.STMT_HOURLY.equals(write.getStatementId())) {
                assertEquals(2L, write.getParams().get("increment"));
            }
        }
        assertEquals(2, dimCumulativeKeys);
    }

    @Test
    void previewCommitRangeRejectsGapsDuplicatesWrongStartAndCommittedOffsets() {
        String topic = A03TestMessages.TOPIC_T01;
        A03ExpectedLedger ledger = new A03ExpectedLedger(A03TestMessages.TASK_T01, topic);
        ledger.setBaselineOffset(50L);
        List<A03TestMessages.Message> messages = A03TestMessages.t01Messages();
        List<A03ExpectedLedger.PolledRecord> all = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            long offset = 50L + i;
            ledger.registerMessage(offset, messages.get(i));
            all.add(record(messages.get(i), offset));
        }

        assertThrows(IllegalArgumentException.class,
                () -> ledger.previewCommitRange(50L, null));
        assertThrows(IllegalArgumentException.class,
                () -> ledger.previewCommitRange(50L,
                        Collections.<A03ExpectedLedger.PolledRecord>emptyList()));
        assertThrows(IllegalStateException.class,
                () -> ledger.previewCommitRange(49L, all));
        // 缺口
        assertThrows(AssertionError.class,
                () -> ledger.previewCommitRange(50L,
                        Arrays.asList(all.get(0), all.get(2))));
        // 重复/回退
        assertThrows(AssertionError.class,
                () -> ledger.previewCommitRange(50L,
                        Arrays.asList(all.get(0), all.get(0))));
        assertThrows(AssertionError.class,
                () -> ledger.previewCommitRange(50L,
                        Arrays.asList(all.get(1), all.get(0))));
        // 未注册偏移
        A03ExpectedLedger.PolledRecord unregistered =
                new A03ExpectedLedger.PolledRecord(topic, 0, 50L, messages.get(0).getJson());
        A03ExpectedLedger fresh = new A03ExpectedLedger(A03TestMessages.TASK_T01, topic);
        fresh.setBaselineOffset(50L);
        assertThrows(AssertionError.class,
                () -> fresh.previewCommitRange(50L,
                        Collections.singletonList(unregistered)));
        // 消息文本不一致
        A03ExpectedLedger.PolledRecord wrongValue =
                new A03ExpectedLedger.PolledRecord(topic, 0, 50L, "{\"forged\":true}");
        assertThrows(AssertionError.class,
                () -> ledger.previewCommitRange(50L,
                        Collections.singletonList(wrongValue)));
        // 错误 topic / partition
        A03ExpectedLedger.PolledRecord wrongTopic =
                new A03ExpectedLedger.PolledRecord(A03TestMessages.TOPIC_T02, 0, 50L,
                        messages.get(0).getJson());
        assertThrows(AssertionError.class,
                () -> ledger.previewCommitRange(50L,
                        Collections.singletonList(wrongTopic)));
        A03ExpectedLedger.PolledRecord wrongPartition =
                new A03ExpectedLedger.PolledRecord(topic, 1, 50L,
                        messages.get(0).getJson());
        assertThrows(AssertionError.class,
                () -> ledger.previewCommitRange(50L,
                        Collections.singletonList(wrongPartition)));

        // 提交部分区间后，已提交偏移不得再次进入预期
        A03ExpectedLedger.BatchPlan first = ledger.previewCommitRange(50L,
                Arrays.asList(all.get(0), all.get(1)));
        ledger.commitPreview(first);
        assertEquals(52L, ledger.expectedNextOffset());
        assertThrows(AssertionError.class,
                () -> ledger.previewPollSlice(50L,
                        Arrays.asList(all.get(0), all.get(1))));
        assertThrows(IllegalStateException.class,
                () -> ledger.previewCommitRange(50L, all));
        // 已提交后从新 P 继续完整区间；已注册但尚未提交的后续位置仍可预览
        A03ExpectedLedger.BatchPlan second = ledger.previewCommitRange(52L,
                Arrays.asList(all.get(2), all.get(3)));
        assertEquals(54L, second.getNewOffset());
        assertEquals(1L, second.getBatchSuccess());
        assertEquals(1L, second.getBatchError());
    }

    @Test
    void previewPollSliceRemainsCompatibleWithSingleSliceSemantics() {
        String topic = A03TestMessages.TOPIC_T02;
        A03ExpectedLedger ledger = new A03ExpectedLedger(A03TestMessages.TASK_T02, topic);
        ledger.setBaselineOffset(0L);
        List<A03TestMessages.Message> messages =
                A03TestMessages.compactMessages(topic, 1L, 2L, 3L);
        List<A03ExpectedLedger.PolledRecord> slice = new ArrayList<>();
        for (int i = 0; i < messages.size(); i++) {
            ledger.registerMessage(i, messages.get(i));
            slice.add(record(messages.get(i), i));
        }
        A03ExpectedLedger.BatchPlan slicePlan = ledger.previewPollSlice(0L, slice);
        A03ExpectedLedger.BatchPlan rangePlan = ledger.previewCommitRange(0L, slice);
        assertEquals(slicePlan.getOldOffset(), rangePlan.getOldOffset());
        assertEquals(slicePlan.getNewOffset(), rangePlan.getNewOffset());
        assertEquals(slicePlan.getBatchSuccess(), rangePlan.getBatchSuccess());
        assertEquals(slicePlan.getBatchError(), rangePlan.getBatchError());
        assertEquals(slicePlan.getExpectedStatementIds(), rangePlan.getExpectedStatementIds());
        Map<String, Object> expectedCas = slicePlan.getWrites().get(0).getParams();
        assertEquals(0L, expectedCas.get("oldOffset"));
        assertEquals(3L, expectedCas.get("newOffset"));
        assertTrue(slicePlan.isHasIncrements());
    }

    private static A03ExpectedLedger.PolledRecord record(A03TestMessages.Message message,
                                                        long offset) {
        return new A03ExpectedLedger.PolledRecord(message.getTopic(), 0, offset,
                message.getJson());
    }
}
