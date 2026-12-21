package com.bsoft.cdcconfig.largescreen.stats.kafka.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bsoft.cdcconfig.largescreen.stats.entity.StatsTaskConfigEntity;
import com.bsoft.cdcconfig.largescreen.stats.mapper.StatsTaskConfigMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 按 TASK_CODE=LARGE_SCREEN_KAFKA_STATS 读取唯一配置行并生成不可变运行配置。
 * 缺行、重复、ENABLED 为空或超出 0/1 时阻止统计任务启动；
 * 批量和写入间隔仅按批准范围兜底，启动时每个调整字段告警一次，不回写。
 */
@Component
public class KafkaStatsConfigLoader {

    public static final String TASK_CODE = "LARGE_SCREEN_KAFKA_STATS";

    private static final Logger log = LoggerFactory.getLogger(KafkaStatsConfigLoader.class);

    private static final int FALLBACK_BATCH_SIZE = 100;
    private static final int FALLBACK_FLUSH_INTERVAL_SECONDS = 60;
    private static final String BATCH_SIZE_RANGE = "100-10000";
    private static final String FLUSH_INTERVAL_RANGE = "10-3600";

    private final StatsTaskConfigMapper configMapper;

    public KafkaStatsConfigLoader(StatsTaskConfigMapper configMapper) {
        this.configMapper = configMapper;
    }

    public KafkaStatsTaskConfig load() {
        LambdaQueryWrapper<StatsTaskConfigEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(StatsTaskConfigEntity::getTaskCode, TASK_CODE);
        List<StatsTaskConfigEntity> rows = configMapper.selectList(wrapper);

        if (rows == null || rows.isEmpty()) {
            throw new KafkaStatsStartupException(
                    "CDC_STATS_TASK_CONFIG 缺少 TASK_CODE='" + TASK_CODE + "' 配置");
        }
        if (rows.size() > 1) {
            throw new KafkaStatsStartupException(
                    "CDC_STATS_TASK_CONFIG 中 TASK_CODE='" + TASK_CODE + "' 存在 "
                            + rows.size() + " 条配置");
        }

        StatsTaskConfigEntity entity = rows.get(0);
        if (entity.getEnabled() == null) {
            throw new KafkaStatsStartupException(
                    "TASK_CODE='" + TASK_CODE + "' 的 ENABLED 为空");
        }
        if (entity.getEnabled() != 0 && entity.getEnabled() != 1) {
            throw new KafkaStatsStartupException(
                    "TASK_CODE='" + TASK_CODE + "' 的 ENABLED 非法，仅允许 0 或 1");
        }

        int batchSize = resolveBatchSize(entity.getBatchSize());
        int flushIntervalSeconds = resolveFlushIntervalSeconds(entity.getFlushIntervalSeconds());
        try {
            KafkaStatsTaskConfig config = new KafkaStatsTaskConfig(entity.getTaskCode(),
                    entity.getEnabled(), batchSize, flushIntervalSeconds);
            log.info("Kafka 统计任务配置加载成功：task={} enabled={} batchSize={} "
                            + "flushIntervalSeconds={}",
                    config.getTaskCode(), config.getEnabled(), config.getBatchSize(),
                    config.getFlushIntervalSeconds());
            return config;
        } catch (IllegalArgumentException e) {
            throw new KafkaStatsStartupException(
                    "TASK_CODE='" + TASK_CODE + "' 配置非法：" + e.getMessage(), e);
        }
    }

    private int resolveBatchSize(Integer raw) {
        int effective;
        if (raw == null || raw < KafkaStatsTaskConfig.MIN_BATCH_SIZE) {
            effective = FALLBACK_BATCH_SIZE;
        } else if (raw > KafkaStatsTaskConfig.MAX_BATCH_SIZE) {
            effective = KafkaStatsTaskConfig.MAX_BATCH_SIZE;
        } else {
            return raw;
        }
        log.warn("Kafka 统计任务配置参数已调整：task={} field={} original={} range={} effective={}",
                TASK_CODE, "BATCH_SIZE", raw, BATCH_SIZE_RANGE, effective);
        return effective;
    }

    private int resolveFlushIntervalSeconds(Integer raw) {
        int effective;
        if (raw == null || raw < KafkaStatsTaskConfig.MIN_FLUSH_INTERVAL_SECONDS) {
            effective = FALLBACK_FLUSH_INTERVAL_SECONDS;
        } else if (raw > KafkaStatsTaskConfig.MAX_FLUSH_INTERVAL_SECONDS) {
            effective = KafkaStatsTaskConfig.MAX_FLUSH_INTERVAL_SECONDS;
        } else {
            return raw;
        }
        log.warn("Kafka 统计任务配置参数已调整：task={} field={} original={} range={} effective={}",
                TASK_CODE, "FLUSH_INTERVAL_SECONDS", raw, FLUSH_INTERVAL_RANGE, effective);
        return effective;
    }
}
