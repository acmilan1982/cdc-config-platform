package com.bsoft.cdcconfig.largescreen.stats.kafka.consumer;

import com.bsoft.cdcconfig.common.kafka.KafkaClientConfigurationException;
import org.apache.kafka.common.config.ConfigException;
import org.apache.kafka.common.errors.AuthenticationException;
import org.apache.kafka.common.errors.AuthorizationException;
import org.apache.kafka.common.errors.InvalidConfigurationException;

import javax.security.auth.login.LoginException;
import javax.security.sasl.SaslException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * 按异常类型及包装原因链分类 Kafka 消费异常，避免认证、授权和配置错误落入重试退避。
 */
final class KafkaConsumerFailureClassifier {

    enum Category { CONFIGURATION, AUTHENTICATION, AUTHORIZATION, TRANSIENT }

    private KafkaConsumerFailureClassifier() {
    }

    static Category classify(Throwable error) {
        Set<Throwable> visited = Collections.newSetFromMap(new IdentityHashMap<Throwable, Boolean>());
        Throwable current = error;
        while (current != null && visited.add(current)) {
            if (current instanceof AuthenticationException
                    || current instanceof LoginException
                    || current instanceof SaslException) {
                return Category.AUTHENTICATION;
            }
            if (current instanceof AuthorizationException) {
                return Category.AUTHORIZATION;
            }
            if (current instanceof KafkaClientConfigurationException
                    || current instanceof ConfigException
                    || current instanceof InvalidConfigurationException) {
                return Category.CONFIGURATION;
            }
            Throwable cause = current.getCause();
            if (cause == current) {
                break;
            }
            current = cause;
        }
        return Category.TRANSIENT;
    }
}
