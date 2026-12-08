package com.bsoft.cdcconfig.largescreen.stats.kafka.config;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.bsoft.cdcconfig.serverconfig.entity.CdcServer;
import com.bsoft.cdcconfig.serverconfig.entity.CdcServerConfig;
import com.bsoft.cdcconfig.serverconfig.mapper.CdcServerConfigMapper;
import com.bsoft.cdcconfig.serverconfig.mapper.CdcServerMapper;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 解析大屏日志 Topic：CDC_SERVER 唯一登记 → 该 SERVER_ID 的 server-log-topic-name。
 * 其他 SERVER_ID 的孤立配置不参与选择。
 */
@Component
public class KafkaStatsTopicResolver {

    public static final String TOPIC_CONFIG_KEY = "server-log-topic-name";

    private final CdcServerMapper serverMapper;
    private final CdcServerConfigMapper serverConfigMapper;

    public KafkaStatsTopicResolver(CdcServerMapper serverMapper,
                                   CdcServerConfigMapper serverConfigMapper) {
        this.serverMapper = serverMapper;
        this.serverConfigMapper = serverConfigMapper;
    }

    public String resolveTopic() {
        List<CdcServer> servers = serverMapper.selectList(new LambdaQueryWrapper<>());
        if (servers == null || servers.isEmpty()) {
            throw new KafkaStatsStartupException("CDC_SERVER 未登记任何中心端");
        }
        if (servers.size() > 1) {
            throw new KafkaStatsStartupException(
                    "CDC_SERVER 登记了 " + servers.size() + " 个中心端，无法唯一确定日志 Topic");
        }

        String serverId = servers.get(0).getServerId();
        LambdaQueryWrapper<CdcServerConfig> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(CdcServerConfig::getServerId, serverId)
                .eq(CdcServerConfig::getConfigKey, TOPIC_CONFIG_KEY);
        List<CdcServerConfig> configs = serverConfigMapper.selectList(wrapper);

        if (configs == null || configs.isEmpty()) {
            throw new KafkaStatsStartupException(
                    "中心端 " + serverId + " 缺少 CONFIG_KEY='" + TOPIC_CONFIG_KEY + "' 配置");
        }
        if (configs.size() > 1) {
            throw new KafkaStatsStartupException(
                    "中心端 " + serverId + " 的 CONFIG_KEY='" + TOPIC_CONFIG_KEY
                            + "' 配置重复 " + configs.size() + " 条");
        }

        String value = configs.get(0).getConfigValue();
        if (value == null || value.trim().isEmpty()) {
            throw new KafkaStatsStartupException(
                    "中心端 " + serverId + " 的 CONFIG_KEY='" + TOPIC_CONFIG_KEY + "' 配置为空白");
        }
        return value.trim();
    }
}
