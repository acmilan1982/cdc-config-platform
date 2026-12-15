package com.bsoft.cdcconfig.common.kafka;

import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.common.config.SaslConfigs;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 按需校验公共 Kafka 连接配置并构造客户端连接参数。
 * 仅支持 SASL_PLAINTEXT + PLAIN，禁用无鉴权回退；
 * 保留有效凭据原文，按每个客户端独立构造 JAAS 配置。
 */
@Component
public class KafkaClientPropertiesBuilder {

    public static final String SUPPORTED_SECURITY_PROTOCOL = "SASL_PLAINTEXT";
    public static final String SUPPORTED_SASL_MECHANISM = "PLAIN";

    private static final String PLAIN_LOGIN_MODULE =
            "org.apache.kafka.common.security.plain.PlainLoginModule";

    public Map<String, Object> build(KafkaConnectionProperties properties) {
        if (properties == null) {
            throw new KafkaClientConfigurationException(
                    "Kafka 连接配置缺失，请在服务器外置配置文件中配置 cdc.kafka 五项");
        }

        List<String> problems = new ArrayList<>();
        String bootstrapServers = properties.getBootstrapServers();
        if (isBlank(bootstrapServers)) {
            problems.add("cdc.kafka.bootstrap-servers 缺失或为空白");
        }

        String securityProtocol = properties.getSecurityProtocol();
        if (isBlank(securityProtocol)) {
            problems.add("cdc.kafka.security-protocol 缺失或为空白");
        } else if (!SUPPORTED_SECURITY_PROTOCOL.equals(securityProtocol)) {
            problems.add("cdc.kafka.security-protocol 不支持，仅支持 "
                    + SUPPORTED_SECURITY_PROTOCOL);
        }

        String saslMechanism = properties.getSaslMechanism();
        if (isBlank(saslMechanism)) {
            problems.add("cdc.kafka.sasl-mechanism 缺失或为空白");
        } else if (!SUPPORTED_SASL_MECHANISM.equals(saslMechanism)) {
            problems.add("cdc.kafka.sasl-mechanism 不支持，仅支持 "
                    + SUPPORTED_SASL_MECHANISM);
        }

        if (isBlank(properties.getUsername())) {
            problems.add("cdc.kafka.username 缺失或为空白");
        }
        if (isBlank(properties.getPassword())) {
            problems.add("cdc.kafka.password 缺失或为空白");
        }

        if (!problems.isEmpty()) {
            throw new KafkaClientConfigurationException(
                    "Kafka 连接配置无效：" + String.join("；", problems)
                            + "；请在服务器外置配置文件中修正后重启");
        }

        Map<String, Object> configs = new HashMap<>();
        configs.put(CommonClientConfigs.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers.trim());
        configs.put(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG, SUPPORTED_SECURITY_PROTOCOL);
        configs.put(SaslConfigs.SASL_MECHANISM, SUPPORTED_SASL_MECHANISM);
        configs.put(SaslConfigs.SASL_JAAS_CONFIG,
                buildJaasConfig(properties.getUsername(), properties.getPassword()));
        return configs;
    }

    static String buildJaasConfig(String username, String password) {
        return PLAIN_LOGIN_MODULE + " required username=\"" + escapeJaasValue(username)
                + "\" password=\"" + escapeJaasValue(password) + "\";";
    }

    private static String escapeJaasValue(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
