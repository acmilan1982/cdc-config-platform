package com.bsoft.cdcconfig.largescreen.stats.kafka.consumer;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.MockConsumer;
import org.apache.kafka.clients.consumer.OffsetOutOfRangeException;
import org.apache.kafka.clients.consumer.OffsetResetStrategy;
import org.apache.kafka.common.TopicPartition;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 测试用消费者：保留已投递记录，像真实 broker 一样按位置重新投递。
 * MockConsumer 的 poll 会丢弃记录，无法覆盖失败重读与批次截断场景。
 */
class RetainingMockConsumer extends MockConsumer<String, String> {

    private final Map<TopicPartition, Long> beginnings = new HashMap<>();
    private final Map<TopicPartition, Long> ends = new HashMap<>();
    private final Map<TopicPartition, Long> positions = new HashMap<>();
    private final Map<TopicPartition, List<ConsumerRecord<String, String>>> records = new HashMap<>();
    private final Map<TopicPartition, SyntheticRange> syntheticRanges = new HashMap<>();
    private final Set<TopicPartition> assigned = new HashSet<>();
    private int pollCount;
    private int outOfRangePolls;

    private static final class SyntheticRange {
        final long endOffset;
        final int maxPerPoll;
        final String value;

        SyntheticRange(long endOffset, int maxPerPoll, String value) {
            this.endOffset = endOffset;
            this.maxPerPoll = maxPerPoll;
            this.value = value;
        }
    }

    RetainingMockConsumer() {
        super(OffsetResetStrategy.NONE);
    }

    @Override
    public synchronized void assign(Collection<TopicPartition> partitions) {
        for (TopicPartition partition : partitions) {
            positions.putIfAbsent(partition, 0L);
            records.putIfAbsent(partition, new ArrayList<>());
        }
        assigned.addAll(partitions);
    }

    @Override
    public synchronized void addRecord(ConsumerRecord<String, String> record) {
        TopicPartition partition = new TopicPartition(record.topic(), record.partition());
        records.computeIfAbsent(partition, key -> new ArrayList<>()).add(record);
    }

    synchronized void setBeginning(TopicPartition partition, long offset) {
        beginnings.put(partition, offset);
    }

    synchronized int getPollCount() {
        return pollCount;
    }

    /** 让接下来的若干次 poll 抛出 OffsetOutOfRangeException，模拟重定位后仍越界的 broker 竞态。 */
    synchronized void failNextPollsWithOutOfRange(int count) {
        outOfRangePolls = count;
    }

    synchronized void setEnd(TopicPartition partition, long offset) {
        ends.put(partition, offset);
    }

    /** 批量场景：按位置合成指定区间内的记录，每次 poll 最多返回 maxPerPoll 条。 */
    synchronized void enableSyntheticRange(TopicPartition partition, long endOffset,
                                           int maxPerPoll, String value) {
        ends.put(partition, endOffset);
        syntheticRanges.put(partition, new SyntheticRange(endOffset, maxPerPoll, value));
    }

    @Override
    public synchronized Map<TopicPartition, Long> beginningOffsets(Collection<TopicPartition> partitions) {
        return subset(beginnings, partitions);
    }

    @Override
    public synchronized Map<TopicPartition, Long> endOffsets(Collection<TopicPartition> partitions) {
        return subset(ends, partitions);
    }

    private Map<TopicPartition, Long> subset(Map<TopicPartition, Long> source,
                                             Collection<TopicPartition> partitions) {
        Map<TopicPartition, Long> out = new HashMap<>();
        for (TopicPartition partition : partitions) {
            Long value = source.get(partition);
            if (value != null) {
                out.put(partition, value);
            }
        }
        return out;
    }

    @Override
    public synchronized void seek(TopicPartition partition, long offset) {
        positions.put(partition, offset);
    }

    @Override
    public synchronized ConsumerRecords<String, String> poll(Duration timeout) {
        pollCount++;
        if (outOfRangePolls > 0) {
            outOfRangePolls--;
            if (!assigned.isEmpty()) {
                TopicPartition partition = assigned.iterator().next();
                throw new OffsetOutOfRangeException(Collections.singletonMap(
                        partition, positions.getOrDefault(partition, 0L)));
            }
        }
        Map<TopicPartition, List<ConsumerRecord<String, String>>> fetched = new HashMap<>();
        for (Map.Entry<TopicPartition, List<ConsumerRecord<String, String>>> entry : records.entrySet()) {
            long position = positions.getOrDefault(entry.getKey(), 0L);
            long end = ends.getOrDefault(entry.getKey(), Long.MAX_VALUE);
            List<ConsumerRecord<String, String>> picked = new ArrayList<>();
            for (ConsumerRecord<String, String> record : entry.getValue()) {
                if (record.offset() < position) {
                    continue;
                }
                if (record.offset() >= end) {
                    break;
                }
                picked.add(record);
            }
            if (!picked.isEmpty()) {
                fetched.put(entry.getKey(), picked);
                positions.put(entry.getKey(), picked.get(picked.size() - 1).offset() + 1L);
            }
        }
        for (Map.Entry<TopicPartition, SyntheticRange> entry : syntheticRanges.entrySet()) {
            TopicPartition partition = entry.getKey();
            SyntheticRange range = entry.getValue();
            long position = positions.getOrDefault(partition, 0L);
            long limitEnd = Math.min(range.endOffset, ends.getOrDefault(partition, range.endOffset));
            if (position >= limitEnd) {
                continue;
            }
            long limit = Math.min(limitEnd, position + range.maxPerPoll);
            List<ConsumerRecord<String, String>> picked = new ArrayList<>((int) (limit - position));
            for (long offset = position; offset < limit; offset++) {
                picked.add(new ConsumerRecord<>(partition.topic(), partition.partition(),
                        offset, null, range.value));
            }
            fetched.put(partition, picked);
            positions.put(partition, limit);
        }
        return new ConsumerRecords<>(fetched);
    }
}
