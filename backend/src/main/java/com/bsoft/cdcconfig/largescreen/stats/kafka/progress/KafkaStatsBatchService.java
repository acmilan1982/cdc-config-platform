package com.bsoft.cdcconfig.largescreen.stats.kafka.progress;

import com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm.KafkaBatchAggregationResult;
import com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm.KafkaStatsResultWriter;
import com.bsoft.cdcconfig.largescreen.stats.mapper.KafkaOffsetMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Date;

/**
 * 进度 CAS 与结果表增量在同一个 Oracle 事务内提交。
 */
@Service
public class KafkaStatsBatchService implements KafkaStatsBatchCommitter {

    private static final Logger log = LoggerFactory.getLogger(KafkaStatsBatchService.class);

    private final KafkaOffsetMapper offsetMapper;
    private final KafkaStatsResultWriter resultWriter;
    private final JdbcTemplate jdbcTemplate;

    public KafkaStatsBatchService(KafkaOffsetMapper offsetMapper,
                                  KafkaStatsResultWriter resultWriter,
                                  JdbcTemplate jdbcTemplate) {
        this.offsetMapper = offsetMapper;
        this.resultWriter = resultWriter;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public Long readNextOffset(String taskCode, String topic, int partition) {
        return offsetMapper.selectNextOffset(taskCode, topic, partition);
    }

    @Override
    public long initializeOffset(String taskCode, String topic, int partition,
                                 long beginningOffset) {
        try {
            int inserted = offsetMapper.insertIfAbsent(taskCode, topic, partition, beginningOffset);
            if (inserted == 1) {
                return beginningOffset;
            }
        } catch (DuplicateKeyException e) {
            log.debug("Kafka offset row created concurrently: {} {} {}", taskCode, topic, partition);
        }

        Long winner = offsetMapper.selectNextOffset(taskCode, topic, partition);
        if (winner == null) {
            throw new IllegalStateException(
                    "Failed to initialize Kafka offset row: " + taskCode + " " + topic + " " + partition);
        }
        return winner;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void commitBatch(String taskCode, String topic, int partition,
                            long expectedOldOffset, long newOffset,
                            KafkaBatchAggregationResult result) {
        Date batchTime = jdbcTemplate.queryForObject("SELECT SYSDATE FROM DUAL", Date.class);
        if (batchTime == null) {
            throw new IllegalStateException("Database batch time is null");
        }

        int rows = offsetMapper.casAdvance(taskCode, topic, partition,
                expectedOldOffset, newOffset, batchTime);
        if (rows != 1) {
            throw new KafkaOffsetConflictException(
                    "Kafka offset CAS expected 1 row, got " + rows
                            + ". task=" + taskCode + ", topic=" + topic
                            + ", partition=" + partition + ", old=" + expectedOldOffset
                            + ", new=" + newOffset);
        }

        if (result.hasIncrements()) {
            resultWriter.mergeAll(taskCode, result, batchTime);
        }
    }
}
