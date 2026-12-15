package com.bsoft.cdcconfig.largescreen.stats.kafka.consumer;

import com.bsoft.cdcconfig.common.kafka.KafkaClientConfigurationException;
import org.apache.kafka.common.KafkaException;
import org.apache.kafka.common.config.ConfigException;
import org.apache.kafka.common.errors.DisconnectException;
import org.apache.kafka.common.errors.InvalidConfigurationException;
import org.apache.kafka.common.errors.SaslAuthenticationException;
import org.apache.kafka.common.errors.TimeoutException;
import org.apache.kafka.common.errors.TopicAuthorizationException;
import org.junit.jupiter.api.Test;

import javax.security.auth.login.LoginException;
import javax.security.sasl.SaslException;

import static org.junit.jupiter.api.Assertions.assertEquals;

class KafkaConsumerFailureClassifierTest {

    @Test
    void classifiesExplicitKafkaAndWrappedTerminalErrors() {
        assertEquals(KafkaConsumerFailureClassifier.Category.AUTHENTICATION,
                KafkaConsumerFailureClassifier.classify(
                        new SaslAuthenticationException("bad credentials")));
        assertEquals(KafkaConsumerFailureClassifier.Category.AUTHENTICATION,
                KafkaConsumerFailureClassifier.classify(new KafkaException("outer",
                        new RuntimeException(new SaslAuthenticationException("nested")))));
        assertEquals(KafkaConsumerFailureClassifier.Category.AUTHENTICATION,
                KafkaConsumerFailureClassifier.classify(new LoginException("login")));
        assertEquals(KafkaConsumerFailureClassifier.Category.AUTHENTICATION,
                KafkaConsumerFailureClassifier.classify(new SaslException("sasl")));

        assertEquals(KafkaConsumerFailureClassifier.Category.AUTHORIZATION,
                KafkaConsumerFailureClassifier.classify(new TopicAuthorizationException("topic")));
        assertEquals(KafkaConsumerFailureClassifier.Category.AUTHORIZATION,
                KafkaConsumerFailureClassifier.classify(new KafkaException("outer",
                        new TopicAuthorizationException("topic"))));

        assertEquals(KafkaConsumerFailureClassifier.Category.CONFIGURATION,
                KafkaConsumerFailureClassifier.classify(new ConfigException("bad")));
        assertEquals(KafkaConsumerFailureClassifier.Category.CONFIGURATION,
                KafkaConsumerFailureClassifier.classify(new KafkaException("outer",
                        new ConfigException("bad"))));
        assertEquals(KafkaConsumerFailureClassifier.Category.CONFIGURATION,
                KafkaConsumerFailureClassifier.classify(new InvalidConfigurationException("bad")));
        assertEquals(KafkaConsumerFailureClassifier.Category.CONFIGURATION,
                KafkaConsumerFailureClassifier.classify(
                        new KafkaClientConfigurationException("missing field")));
    }

    @Test
    void treatsNetworkAndBrokerFailuresAsTransient() {
        assertEquals(KafkaConsumerFailureClassifier.Category.TRANSIENT,
                KafkaConsumerFailureClassifier.classify(new TimeoutException("timeout")));
        assertEquals(KafkaConsumerFailureClassifier.Category.TRANSIENT,
                KafkaConsumerFailureClassifier.classify(new DisconnectException("down")));
        assertEquals(KafkaConsumerFailureClassifier.Category.TRANSIENT,
                KafkaConsumerFailureClassifier.classify(new KafkaException("broker unavailable")));
        assertEquals(KafkaConsumerFailureClassifier.Category.TRANSIENT,
                KafkaConsumerFailureClassifier.classify(new RuntimeException("unknown")));
    }

    @Test
    void terminatesOnCyclicCauseChains() {
        RuntimeException first = new RuntimeException("first");
        RuntimeException second = new RuntimeException("second", first);
        first.initCause(second);
        assertEquals(KafkaConsumerFailureClassifier.Category.TRANSIENT,
                KafkaConsumerFailureClassifier.classify(first));
    }
}
