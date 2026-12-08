package com.bsoft.cdcconfig.largescreen.stats.kafka.progress;

import com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm.KafkaBatchAggregationResult;

/**
 * Kafka 进度与汇总的事务提交边界。
 */
public interface KafkaStatsBatchCommitter {

    Long readNextOffset(String taskCode, String topic, int partition);

    /**
     * 首次无进度行时以 beginning offset 初始化；并发创建时返回胜者的位置。
     */
    long initializeOffset(String taskCode, String topic, int partition, long beginningOffset);

    /**
     * 同一事务内以预期旧位置推进进度，并写入五张结果表的非零增量。
     * 进度影响行数必须为 1，否则抛出冲突异常。空增量仅推进进度。
     */
    void commitBatch(String taskCode, String topic, int partition,
                     long expectedOldOffset, long newOffset,
                     KafkaBatchAggregationResult result);
}
