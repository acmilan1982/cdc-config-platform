package com.bsoft.cdcconfig.largescreen.stats.kafka.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bsoft.cdcconfig.largescreen.stats.entity.StatsTaskConfigEntity;
import com.bsoft.cdcconfig.largescreen.stats.mapper.StatsTaskConfigMapper;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 按 TASK_CODE=LARGE_SCREEN_KAFKA_STATS 读取启停与批大小。
 * 应用启动时读取一次；缺失或字段异常时抛出带原因异常的启动异常。
 */
@Component
public class KafkaStatsConfigLoader {

    public static final String TASK_CODE = "LARGE_SCREEN_KAFKA_STATS";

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
        if (entity.getBatchSize() == null) {
            throw new KafkaStatsStartupException(
                    "TASK_CODE='" + TASK_CODE + "' 的 BATCH_SIZE 为空");
        }
        try {
            return new KafkaStatsTaskConfig(entity.getTaskCode(), entity.getEnabled(),
                    entity.getBatchSize());
        } catch (IllegalArgumentException e) {
            throw new KafkaStatsStartupException(
                    "TASK_CODE='" + TASK_CODE + "' 配置非法：" + e.getMessage(), e);
        }
    }
}
