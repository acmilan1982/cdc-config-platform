package com.bsoft.cdcconfig.largescreen.stats.kafka;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * 独立预期账本：仅由测试侧合成消息定义与实际 poll 切片手工计算有效/无效、
 * 成功/错误、日/小时/两维度预期增量与行级快照；不使用生产解析器、聚合器或写入器。
 */
public final class A03ExpectedLedger {

    public static final String MAPPER_PACKAGE =
            "com.bsoft.cdcconfig.largescreen.stats.mapper.";
    public static final String STMT_CAS =
            MAPPER_PACKAGE + "KafkaOffsetMapper.casAdvance";
    public static final String STMT_CUMULATIVE =
            MAPPER_PACKAGE + "CumulativeOverviewMapper.mergeIncrement";
    public static final String STMT_DAILY =
            MAPPER_PACKAGE + "DailyOverviewMapper.mergeIncrement";
    public static final String STMT_HOURLY =
            MAPPER_PACKAGE + "HourlyOverviewMapper.mergeIncrement";
    public static final String STMT_DIM_CUMULATIVE =
            MAPPER_PACKAGE + "DimCumulativeMapper.mergeIncrement";
    public static final String STMT_DIM_DAILY =
            MAPPER_PACKAGE + "DimDailyMapper.mergeIncrement";

    private static final DateTimeFormatter HOUR_KEY_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH");
    private static final DateTimeFormatter DATE_TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final String taskCode;
    private final String topic;

    private final Map<Long, A03TestMessages.Message> messagesByOffset = new HashMap<>();
    private final Set<Long> committedOffsets = new HashSet<>();

    private boolean baselineSet;
    private long baselineOffset;
    private boolean committedAny;
    private long committedNextOffset;

    private long committedSuccess;
    private long committedError;
    private final Map<LocalDate, long[]> daily = new TreeMap<>();
    private final Map<LocalDateTime, long[]> hourly = new TreeMap<>();
    private final Map<String, long[]> dimCumulative = new TreeMap<>();
    private final Map<String, long[]> dimDaily = new TreeMap<>();

    public A03ExpectedLedger(String taskCode, String topic) {
        this.taskCode = taskCode;
        this.topic = topic;
    }

    public String getTaskCode() { return taskCode; }

    public String getTopic() { return topic; }

    public synchronized void setBaselineOffset(long offset) {
        if (committedAny || baselineSet) {
            throw new IllegalStateException("baseline offset already fixed");
        }
        this.baselineOffset = offset;
        this.baselineSet = true;
    }

    public synchronized void registerMessage(long offset, A03TestMessages.Message message) {
        if (message == null) {
            throw new IllegalArgumentException("message is null");
        }
        if (!topic.equals(message.getTopic())) {
            throw new IllegalArgumentException("message topic mismatch: " + message.getTopic());
        }
        A03TestMessages.Message existing = messagesByOffset.get(offset);
        if (existing != null && existing != message) {
            throw new IllegalStateException("offset already registered with a different message: " + offset);
        }
        messagesByOffset.put(offset, message);
    }

    public synchronized long expectedNextOffset() {
        if (committedAny) {
            return committedNextOffset;
        }
        if (baselineSet) {
            return baselineOffset;
        }
        throw new IllegalStateException("baseline offset not set");
    }

    public static final class PolledRecord {
        private final String topic;
        private final int partition;
        private final long offset;
        private final String value;

        public PolledRecord(String topic, int partition, long offset, String value) {
            this.topic = topic;
            this.partition = partition;
            this.offset = offset;
            this.value = value;
        }

        public String getTopic() { return topic; }

        public int getPartition() { return partition; }

        public long getOffset() { return offset; }

        public String getValue() { return value; }
    }

    public static final class WriteExpectation {
        private final String statementId;
        private final Map<String, Object> params;

        WriteExpectation(String statementId, Map<String, Object> params) {
            this.statementId = statementId;
            this.params = Collections.unmodifiableMap(new LinkedHashMap<>(params));
        }

        public String getStatementId() { return statementId; }

        public Map<String, Object> getParams() { return params; }

        @Override
        public String toString() {
            return "WriteExpectation{" + statementId + ", params=" + params + "}";
        }
    }

    public static final class BatchPlan {
        private final String taskCode;
        private final String topic;
        private final long oldOffset;
        private final long newOffset;
        private final List<Long> offsets;
        private final int validCount;
        private final int invalidCount;
        private final long batchSuccess;
        private final long batchError;
        private final Map<LocalDate, long[]> batchDaily;
        private final Map<LocalDateTime, long[]> batchHourly;
        private final Map<String, long[]> batchDimCumulative;
        private final Map<String, long[]> batchDimDaily;
        private final List<WriteExpectation> writes;

        BatchPlan(String taskCode,
                  String topic,
                  long oldOffset,
                  long newOffset,
                  List<Long> offsets,
                  int validCount,
                  int invalidCount,
                  long batchSuccess,
                  long batchError,
                  Map<LocalDate, long[]> batchDaily,
                  Map<LocalDateTime, long[]> batchHourly,
                  Map<String, long[]> batchDimCumulative,
                  Map<String, long[]> batchDimDaily,
                  List<WriteExpectation> writes) {
            this.taskCode = taskCode;
            this.topic = topic;
            this.oldOffset = oldOffset;
            this.newOffset = newOffset;
            this.offsets = Collections.unmodifiableList(new ArrayList<>(offsets));
            this.validCount = validCount;
            this.invalidCount = invalidCount;
            this.batchSuccess = batchSuccess;
            this.batchError = batchError;
            this.batchDaily = copyDateMap(batchDaily);
            this.batchHourly = copyHourlyMap(batchHourly);
            this.batchDimCumulative = copyStringMap(batchDimCumulative);
            this.batchDimDaily = copyStringMap(batchDimDaily);
            this.writes = Collections.unmodifiableList(new ArrayList<>(writes));
        }

        public String getTaskCode() { return taskCode; }

        public String getTopic() { return topic; }

        public long getOldOffset() { return oldOffset; }

        public long getNewOffset() { return newOffset; }

        public List<Long> getOffsets() { return offsets; }

        public int getValidCount() { return validCount; }

        public int getInvalidCount() { return invalidCount; }

        public long getBatchSuccess() { return batchSuccess; }

        public long getBatchError() { return batchError; }

        public boolean isHasIncrements() {
            return batchSuccess + batchError > 0;
        }

        public List<WriteExpectation> getWrites() { return writes; }

        public List<String> getExpectedStatementIds() {
            List<String> ids = new ArrayList<>();
            for (WriteExpectation write : writes) {
                ids.add(write.getStatementId());
            }
            return ids;
        }
    }

    public static final class ExpectedSnapshot {
        private final String taskCode;
        private final long nextOffset;
        private final boolean cumulativePresent;
        private final long cumulativeSuccess;
        private final long cumulativeError;
        private final Map<LocalDate, long[]> daily;
        private final Map<LocalDateTime, Long> hourlyTotals;
        private final Map<String, long[]> dimCumulative;
        private final Map<String, long[]> dimDaily;

        ExpectedSnapshot(String taskCode,
                         long nextOffset,
                         boolean cumulativePresent,
                         long cumulativeSuccess,
                         long cumulativeError,
                         Map<LocalDate, long[]> daily,
                         Map<LocalDateTime, Long> hourlyTotals,
                         Map<String, long[]> dimCumulative,
                         Map<String, long[]> dimDaily) {
            this.taskCode = taskCode;
            this.nextOffset = nextOffset;
            this.cumulativePresent = cumulativePresent;
            this.cumulativeSuccess = cumulativeSuccess;
            this.cumulativeError = cumulativeError;
            this.daily = copyDateMap(daily);
            this.hourlyTotals = Collections.unmodifiableMap(
                    new TreeMap<>(hourlyTotals));
            this.dimCumulative = copyStringMap(dimCumulative);
            this.dimDaily = copyStringMap(dimDaily);
        }

        public String getTaskCode() { return taskCode; }

        public long getNextOffset() { return nextOffset; }

        public boolean isCumulativePresent() { return cumulativePresent; }

        public long getCumulativeSuccess() { return cumulativeSuccess; }

        public long getCumulativeError() { return cumulativeError; }

        public long getCumulativeTotal() { return cumulativeSuccess + cumulativeError; }

        public Map<LocalDate, long[]> getDaily() { return daily; }

        public Map<LocalDateTime, Long> getHourlyTotals() { return hourlyTotals; }

        public Map<String, long[]> getDimCumulative() { return dimCumulative; }

        public Map<String, long[]> getDimDaily() { return dimDaily; }

        public int totalStatRows() {
            return (cumulativePresent ? 1 : 0)
                    + daily.size()
                    + hourlyTotals.size()
                    + dimCumulative.size()
                    + dimDaily.size();
        }
    }

    /**
     * 基于实际 poll 切片验证连续性、消息文本与回执映射，并生成该批预期写入序列与增量；
     * 不改变已提交账本状态。
     */
    public synchronized BatchPlan previewPollSlice(long expectedStartOffset,
                                                   List<PolledRecord> slice) {
        if (slice == null || slice.isEmpty()) {
            throw new IllegalArgumentException("poll slice is empty");
        }
        return previewRange(expectedStartOffset, slice);
    }

    /**
     * 基于跨多个 poll 的完整提交区间 [P,Q) 独立计算预期增量、写序列与 CAS 参数；
     * 校验区间起点与账本下一偏移一致、逐条连续且未重复/回退、消息文本与合成定义一致；
     * 坏消息计入区间但跳过增量，同键跨批增量合并；不改变已提交账本状态。
     */
    public synchronized BatchPlan previewCommitRange(long expectedStartOffset,
                                                     List<PolledRecord> rangeRecords) {
        if (rangeRecords == null || rangeRecords.isEmpty()) {
            throw new IllegalArgumentException("commit range is empty");
        }
        long ledgerNext = expectedNextOffset();
        if (expectedStartOffset != ledgerNext) {
            throw new IllegalStateException(
                    "commit range start does not match ledger next offset: expected="
                            + ledgerNext + ", actual=" + expectedStartOffset);
        }
        return previewRange(expectedStartOffset, rangeRecords);
    }

    private BatchPlan previewRange(long expectedStartOffset, List<PolledRecord> slice) {
        long batchSuccess = 0;
        long batchError = 0;
        int validCount = 0;
        int invalidCount = 0;
        List<Long> offsets = new ArrayList<>();
        Map<LocalDate, long[]> batchDaily = new TreeMap<>();
        Map<LocalDateTime, long[]> batchHourly = new TreeMap<>();
        Map<String, long[]> batchDimCumulative = new TreeMap<>();
        Map<String, long[]> batchDimDaily = new TreeMap<>();

        for (int i = 0; i < slice.size(); i++) {
            PolledRecord record = slice.get(i);
            if (record == null) {
                throw new AssertionError("poll slice contains null record at index " + i);
            }
            if (!topic.equals(record.getTopic())) {
                throw new AssertionError("poll record topic mismatch: expected=" + topic
                        + ", actual=" + record.getTopic());
            }
            if (record.getPartition() != 0) {
                throw new AssertionError("poll record partition must be 0, actual="
                        + record.getPartition());
            }
            long expectedOffset = expectedStartOffset + i;
            if (record.getOffset() != expectedOffset) {
                throw new AssertionError("poll slice offsets must be contiguous: expected="
                        + expectedOffset + ", actual=" + record.getOffset());
            }
            if (committedOffsets.contains(record.getOffset())) {
                throw new AssertionError("poll slice offset already committed: " + record.getOffset());
            }
            A03TestMessages.Message message = messagesByOffset.get(record.getOffset());
            if (message == null) {
                throw new AssertionError("no registered synthetic message for offset "
                        + record.getOffset());
            }
            if (!message.getJson().equals(record.getValue())) {
                throw new AssertionError("polled value does not match synthetic message at offset "
                        + record.getOffset());
            }
            offsets.add(record.getOffset());

            if (!message.isValid()) {
                invalidCount++;
                continue;
            }
            int resultCode = message.getResultCode();
            if (resultCode != 0 && resultCode != 1) {
                throw new AssertionError("invalid resultCode in synthetic message: " + resultCode);
            }
            long successInc = resultCode == 0 ? 1L : 0L;
            long errorInc = resultCode == 0 ? 0L : 1L;
            validCount++;
            batchSuccess += successInc;
            batchError += errorInc;

            String sourceKey = dimKey(message.getSourceDataSourceId(),
                    "__UNIDENTIFIED_SOURCE__");
            String targetKey = dimKey(message.getTargetDataSourceId(),
                    "__UNIDENTIFIED_TARGET__");
            add(batchDimCumulative, "SOURCE_DATA_SOURCE|" + sourceKey, successInc, errorInc);
            add(batchDimCumulative, "TARGET_DB|" + targetKey, successInc, errorInc);

            LocalDateTime effective = message.effectiveTime();
            if (effective != null) {
                LocalDate day = effective.toLocalDate();
                LocalDateTime hour = effective.truncatedTo(ChronoUnit.HOURS);
                add(batchDaily, day, successInc, errorInc);
                add(batchHourly, hour, successInc, errorInc);
                add(batchDimDaily, "SOURCE_DATA_SOURCE|" + sourceKey + "|" + day,
                        successInc, errorInc);
                add(batchDimDaily, "TARGET_DB|" + targetKey + "|" + day,
                        successInc, errorInc);
            }
        }

        long newOffset = expectedStartOffset + slice.size();
        List<WriteExpectation> writes = new ArrayList<>();

        Map<String, Object> casParams = new LinkedHashMap<>();
        casParams.put("taskCode", taskCode);
        casParams.put("topic", topic);
        casParams.put("partition", 0L);
        casParams.put("oldOffset", expectedStartOffset);
        casParams.put("newOffset", newOffset);
        writes.add(new WriteExpectation(STMT_CAS, casParams));

        if (batchSuccess + batchError > 0) {
            Map<String, Object> cumulativeParams = new LinkedHashMap<>();
            cumulativeParams.put("taskCode", taskCode);
            cumulativeParams.put("successInc", batchSuccess);
            cumulativeParams.put("errorInc", batchError);
            writes.add(new WriteExpectation(STMT_CUMULATIVE, cumulativeParams));

            for (Map.Entry<LocalDate, long[]> entry : batchDaily.entrySet()) {
                long[] inc = entry.getValue();
                if (inc[0] <= 0 && inc[1] <= 0) {
                    continue;
                }
                Map<String, Object> params = new LinkedHashMap<>();
                params.put("taskCode", taskCode);
                params.put("statDate", entry.getKey().toString());
                params.put("successInc", inc[0]);
                params.put("errorInc", inc[1]);
                writes.add(new WriteExpectation(STMT_DAILY, params));
            }

            for (Map.Entry<LocalDateTime, long[]> entry : batchHourly.entrySet()) {
                long[] inc = entry.getValue();
                long increment = inc[0] + inc[1];
                if (increment <= 0) {
                    continue;
                }
                Map<String, Object> params = new LinkedHashMap<>();
                params.put("taskCode", taskCode);
                params.put("statHour", entry.getKey().format(DATE_TIME_FORMAT));
                params.put("increment", increment);
                writes.add(new WriteExpectation(STMT_HOURLY, params));
            }

            for (Map.Entry<String, long[]> entry : batchDimCumulative.entrySet()) {
                long[] inc = entry.getValue();
                if (inc[0] <= 0 && inc[1] <= 0) {
                    continue;
                }
                String[] parts = entry.getKey().split("\\|", -1);
                if (parts.length != 2) {
                    throw new IllegalStateException("invalid dim cumulative key: " + entry.getKey());
                }
                Map<String, Object> params = new LinkedHashMap<>();
                params.put("taskCode", taskCode);
                params.put("dimType", parts[0]);
                params.put("dimValue", parts[1]);
                params.put("successInc", inc[0]);
                params.put("errorInc", inc[1]);
                writes.add(new WriteExpectation(STMT_DIM_CUMULATIVE, params));
            }

            for (Map.Entry<String, long[]> entry : batchDimDaily.entrySet()) {
                long[] inc = entry.getValue();
                if (inc[0] <= 0 && inc[1] <= 0) {
                    continue;
                }
                String[] parts = entry.getKey().split("\\|", -1);
                if (parts.length != 3) {
                    throw new IllegalStateException("invalid dim daily key: " + entry.getKey());
                }
                Map<String, Object> params = new LinkedHashMap<>();
                params.put("taskCode", taskCode);
                params.put("dimType", parts[0]);
                params.put("dimValue", parts[1]);
                params.put("statDate", parts[2]);
                params.put("successInc", inc[0]);
                params.put("errorInc", inc[1]);
                writes.add(new WriteExpectation(STMT_DIM_DAILY, params));
            }
        }

        return new BatchPlan(taskCode, topic, expectedStartOffset, newOffset, offsets,
                validCount, invalidCount, batchSuccess, batchError,
                batchDaily, batchHourly, batchDimCumulative, batchDimDaily, writes);
    }

    /**
     * 将预览过的实际批次确认为已提交：更新独立账本累计状态。
     */
    public synchronized void commitPreview(BatchPlan plan) {
        if (plan == null) {
            throw new IllegalArgumentException("plan is null");
        }
        if (!taskCode.equals(plan.getTaskCode()) || !topic.equals(plan.getTopic())) {
            throw new IllegalStateException("plan does not belong to this ledger");
        }
        long expectedOld = expectedNextOffset();
        if (plan.getOldOffset() != expectedOld) {
            throw new IllegalStateException("batch oldOffset does not match ledger next offset: expected="
                    + expectedOld + ", planOld=" + plan.getOldOffset());
        }
        for (Long offset : plan.getOffsets()) {
            if (!committedOffsets.add(offset)) {
                throw new IllegalStateException("offset already committed: " + offset);
            }
        }
        committedSuccess += plan.getBatchSuccess();
        committedError += plan.getBatchError();
        mergeInDate(daily, plan.batchDaily);
        mergeInDateTime(hourly, plan.batchHourly);
        mergeInKey(dimCumulative, plan.batchDimCumulative);
        mergeInKey(dimDaily, plan.batchDimDaily);
        committedNextOffset = plan.getNewOffset();
        committedAny = true;
    }

    public synchronized ExpectedSnapshot expectedSnapshot() {
        return buildSnapshot(expectedNextOffset(), committedSuccess, committedError,
                daily, hourly, dimCumulative, dimDaily);
    }

    public synchronized ExpectedSnapshot expectedSnapshot(long explicitNextOffset) {
        return buildSnapshot(explicitNextOffset, committedSuccess, committedError,
                daily, hourly, dimCumulative, dimDaily);
    }

    public synchronized ExpectedSnapshot batchExpectedSnapshot(BatchPlan plan,
                                                               long explicitNextOffset) {
        if (plan == null) {
            throw new IllegalArgumentException("plan is null");
        }
        return buildSnapshot(explicitNextOffset, plan.getBatchSuccess(), plan.getBatchError(),
                plan.batchDaily, plan.batchHourly,
                plan.batchDimCumulative, plan.batchDimDaily);
    }

    private ExpectedSnapshot buildSnapshot(long nextOffset,
                                           long success,
                                           long error,
                                           Map<LocalDate, long[]> dailyIn,
                                           Map<LocalDateTime, long[]> hourlyIn,
                                           Map<String, long[]> dimCumIn,
                                           Map<String, long[]> dimDailyIn) {
        Map<LocalDate, long[]> dailyCopy = copyDateMap(dailyIn);
        Map<LocalDateTime, Long> hourlyTotals = new TreeMap<>();
        for (Map.Entry<LocalDateTime, long[]> entry : hourlyIn.entrySet()) {
            long total = entry.getValue()[0] + entry.getValue()[1];
            if (total > 0) {
                hourlyTotals.put(entry.getKey(), total);
            }
        }
        Map<String, long[]> dimCumCopy = filterPositive(dimCumIn);
        Map<String, long[]> dimDailyCopy = filterPositive(dimDailyIn);
        return new ExpectedSnapshot(taskCode, nextOffset, success + error > 0,
                success, error, dailyCopy, hourlyTotals, dimCumCopy, dimDailyCopy);
    }

    private static Map<String, long[]> filterPositive(Map<String, long[]> source) {
        Map<String, long[]> result = new TreeMap<>();
        for (Map.Entry<String, long[]> entry : source.entrySet()) {
            long[] inc = entry.getValue();
            if (inc[0] > 0 || inc[1] > 0) {
                result.put(entry.getKey(), new long[]{inc[0], inc[1]});
            }
        }
        return result;
    }

    private static void mergeInDate(Map<LocalDate, long[]> target, Map<LocalDate, long[]> source) {
        for (Map.Entry<LocalDate, long[]> entry : source.entrySet()) {
            add(target, entry.getKey(), entry.getValue()[0], entry.getValue()[1]);
        }
    }

    private static void mergeInDateTime(Map<LocalDateTime, long[]> target,
                                        Map<LocalDateTime, long[]> source) {
        for (Map.Entry<LocalDateTime, long[]> entry : source.entrySet()) {
            add(target, entry.getKey(), entry.getValue()[0], entry.getValue()[1]);
        }
    }

    private static void mergeInKey(Map<String, long[]> target, Map<String, long[]> source) {
        for (Map.Entry<String, long[]> entry : source.entrySet()) {
            add(target, entry.getKey(), entry.getValue()[0], entry.getValue()[1]);
        }
    }

    private static <K> void add(Map<K, long[]> map, K key, long successInc, long errorInc) {
        long[] current = map.get(key);
        if (current == null) {
            map.put(key, new long[]{successInc, errorInc});
        } else {
            current[0] += successInc;
            current[1] += errorInc;
        }
    }

    private static Map<LocalDate, long[]> copyDateMap(Map<LocalDate, long[]> source) {
        Map<LocalDate, long[]> copy = new TreeMap<>();
        for (Map.Entry<LocalDate, long[]> entry : source.entrySet()) {
            copy.put(entry.getKey(), new long[]{entry.getValue()[0], entry.getValue()[1]});
        }
        return Collections.unmodifiableMap(copy);
    }

    private static Map<LocalDateTime, long[]> copyHourlyMap(Map<LocalDateTime, long[]> source) {
        Map<LocalDateTime, long[]> copy = new TreeMap<>();
        for (Map.Entry<LocalDateTime, long[]> entry : source.entrySet()) {
            copy.put(entry.getKey(), new long[]{entry.getValue()[0], entry.getValue()[1]});
        }
        return Collections.unmodifiableMap(copy);
    }

    private static Map<String, long[]> copyStringMap(Map<String, long[]> source) {
        Map<String, long[]> copy = new TreeMap<>();
        for (Map.Entry<String, long[]> entry : source.entrySet()) {
            copy.put(entry.getKey(), new long[]{entry.getValue()[0], entry.getValue()[1]});
        }
        return Collections.unmodifiableMap(copy);
    }

    private static String dimKey(String value, String fallback) {
        if (value == null) {
            return fallback;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? fallback : trimmed;
    }

    static DateTimeFormatter hourKeyFormat() {
        return HOUR_KEY_FORMAT;
    }
}
