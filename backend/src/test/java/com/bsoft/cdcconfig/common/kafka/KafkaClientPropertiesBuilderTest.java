package com.bsoft.cdcconfig.common.kafka;

import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.config.SaslConfigs;
import org.apache.kafka.common.config.types.Password;
import org.apache.kafka.common.security.JaasContext;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;

import javax.security.auth.login.AppConfigurationEntry;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class KafkaClientPropertiesBuilderTest {

    private final KafkaClientPropertiesBuilder builder = new KafkaClientPropertiesBuilder();

    private KafkaConnectionProperties valid() {
        return KafkaConnectionProperties.of("broker:9092", "SASL_PLAINTEXT", "PLAIN",
                "test-user", "test-pass");
    }

    @Test
    void buildsOnlyConnectionPropertiesWithNewMapPerCall() {
        Map<String, Object> first = builder.build(valid());
        Map<String, Object> second = builder.build(valid());

        assertNotSame(first, second);
        assertEquals(4, first.size());
        assertEquals("broker:9092", first.get(CommonClientConfigs.BOOTSTRAP_SERVERS_CONFIG));
        assertEquals("SASL_PLAINTEXT", first.get(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG));
        assertEquals("PLAIN", first.get(SaslConfigs.SASL_MECHANISM));
        assertEquals("org.apache.kafka.common.security.plain.PlainLoginModule required "
                        + "username=\"test-user\" password=\"test-pass\";",
                first.get(SaslConfigs.SASL_JAAS_CONFIG));
        assertFalse(first.containsKey("client.id"));
        assertFalse(first.containsKey("auto.offset.reset"));
        assertFalse(first.containsKey("enable.auto.commit"));
    }

    @Test
    void builtMapParsesWithKafkaConsumerConfigAsPasswordJaas() {
        Map<String, Object> configs = builder.build(valid());
        Map<String, Object> consumerConfigs = new HashMap<>(configs);
        consumerConfigs.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG,
                StringDeserializer.class.getName());
        consumerConfigs.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG,
                StringDeserializer.class.getName());
        ConsumerConfig consumerConfig = new ConsumerConfig(consumerConfigs);
        assertEquals("broker:9092",
                consumerConfig.getList(CommonClientConfigs.BOOTSTRAP_SERVERS_CONFIG).get(0));
        assertEquals("SASL_PLAINTEXT",
                consumerConfig.getString(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG));
        assertEquals("PLAIN", consumerConfig.getString(SaslConfigs.SASL_MECHANISM));
        Password jaas = consumerConfig.getPassword(SaslConfigs.SASL_JAAS_CONFIG);
        assertNotNull(jaas);
        assertEquals(configs.get(SaslConfigs.SASL_JAAS_CONFIG), jaas.value());
    }

    @Test
    void missingOrBlankFieldsAreRejectedAndNamedIndividually() {
        List<Object[]> cases = Arrays.asList(
                new Object[]{null, "cdc.kafka.bootstrap-servers"},
                new Object[]{"", "cdc.kafka.bootstrap-servers"},
                new Object[]{"   ", "cdc.kafka.bootstrap-servers"});

        for (Object[] item : cases) {
            KafkaConnectionProperties props = KafkaConnectionProperties.of(
                    (String) item[0], "SASL_PLAINTEXT", "PLAIN", "user", "pass");
            KafkaClientConfigurationException e = assertThrows(
                    KafkaClientConfigurationException.class, () -> builder.build(props));
            assertTrue(e.getMessage().contains((String) item[1]), e.getMessage());
        }

        assertMissingField(KafkaConnectionProperties.of(
                "broker:9092", null, "PLAIN", "user", "pass"), "cdc.kafka.security-protocol");
        assertMissingField(KafkaConnectionProperties.of(
                "broker:9092", "", "PLAIN", "user", "pass"), "cdc.kafka.security-protocol");
        assertMissingField(KafkaConnectionProperties.of(
                "broker:9092", "   ", "PLAIN", "user", "pass"), "cdc.kafka.security-protocol");
        assertMissingField(KafkaConnectionProperties.of(
                "broker:9092", "SASL_PLAINTEXT", null, "user", "pass"), "cdc.kafka.sasl-mechanism");
        assertMissingField(KafkaConnectionProperties.of(
                "broker:9092", "SASL_PLAINTEXT", " ", "user", "pass"), "cdc.kafka.sasl-mechanism");
        assertMissingField(KafkaConnectionProperties.of(
                "broker:9092", "SASL_PLAINTEXT", "PLAIN", null, "pass"), "cdc.kafka.username");
        assertMissingField(KafkaConnectionProperties.of(
                "broker:9092", "SASL_PLAINTEXT", "PLAIN", "  ", "pass"), "cdc.kafka.username");
        assertMissingField(KafkaConnectionProperties.of(
                "broker:9092", "SASL_PLAINTEXT", "PLAIN", "user", null), "cdc.kafka.password");
        assertMissingField(KafkaConnectionProperties.of(
                "broker:9092", "SASL_PLAINTEXT", "PLAIN", "user", "  "), "cdc.kafka.password");
    }

    private void assertMissingField(KafkaConnectionProperties props, String field) {
        KafkaClientConfigurationException e = assertThrows(
                KafkaClientConfigurationException.class, () -> builder.build(props));
        assertTrue(e.getMessage().contains(field), e.getMessage());
        assertTrue(e.getMessage().contains("修正"), e.getMessage());
    }

    @Test
    void reportsAllMissingFieldsTogether() {
        KafkaConnectionProperties props = KafkaConnectionProperties.of(
                "", null, "", null, "  ");
        KafkaClientConfigurationException e = assertThrows(
                KafkaClientConfigurationException.class, () -> builder.build(props));
        String message = e.getMessage();
        assertTrue(message.contains("cdc.kafka.bootstrap-servers"), message);
        assertTrue(message.contains("cdc.kafka.security-protocol"), message);
        assertTrue(message.contains("cdc.kafka.sasl-mechanism"), message);
        assertTrue(message.contains("cdc.kafka.username"), message);
        assertTrue(message.contains("cdc.kafka.password"), message);
    }

    @Test
    void rejectsUnsupportedProtocolAndMechanismWithoutUnauthenticatedFallback() {
        String[] protocols = {"PLAINTEXT", "SASL_SSL", "SSL", "sasl_plaintext"};
        for (String protocol : protocols) {
            KafkaConnectionProperties props = KafkaConnectionProperties.of(
                    "broker:9092", protocol, "PLAIN", "user", "secret-marker");
            KafkaClientConfigurationException e = assertThrows(
                    KafkaClientConfigurationException.class, () -> builder.build(props));
            assertTrue(e.getMessage().contains("cdc.kafka.security-protocol"), e.getMessage());
            assertTrue(e.getMessage().contains("仅支持 SASL_PLAINTEXT"), e.getMessage());
            assertFalse(e.getMessage().contains("secret-marker"));
        }

        String[] mechanisms = {"SCRAM-SHA-256", "GSSAPI", "PLAIN_OTHER", "plain"};
        for (String mechanism : mechanisms) {
            KafkaConnectionProperties props = KafkaConnectionProperties.of(
                    "broker:9092", "SASL_PLAINTEXT", mechanism, "user", "secret-marker");
            KafkaClientConfigurationException e = assertThrows(
                    KafkaClientConfigurationException.class, () -> builder.build(props));
            assertTrue(e.getMessage().contains("cdc.kafka.sasl-mechanism"), e.getMessage());
            assertTrue(e.getMessage().contains("仅支持 PLAIN"), e.getMessage());
            assertFalse(e.getMessage().contains("secret-marker"));
        }
    }

    @Test
    void escapesQuotesAndBackslashesAndRoundTripsThroughKafkaJaasParser() {
        String username = "u\"ser\\name";
        String password = "pa\"ss\\wo\\\\rd\"end";
        KafkaConnectionProperties props = KafkaConnectionProperties.of(
                "broker:9092", "SASL_PLAINTEXT", "PLAIN", username, password);
        Map<String, Object> configs = builder.build(props);

        String jaas = (String) configs.get(SaslConfigs.SASL_JAAS_CONFIG);
        assertEquals("org.apache.kafka.common.security.plain.PlainLoginModule required "
                + "username=\"u\\\"ser\\\\name\" password=\"pa\\\"ss\\\\wo\\\\\\\\rd\\\"end\";", jaas);

        JaasContext context = parseJaas(configs);
        List<AppConfigurationEntry> entries = context.configurationEntries();
        assertEquals(1, entries.size());
        Map<String, ?> options = entries.get(0).getOptions();
        assertEquals(username, options.get("username"));
        assertEquals(password, options.get("password"));
    }

    @Test
    void preservesSpacesInsideValidCredentialsVerbatim() {
        String username = " user ";
        String password = "  pa ss  ";
        Map<String, Object> configs = builder.build(KafkaConnectionProperties.of(
                "broker:9092", "SASL_PLAINTEXT", "PLAIN", username, password));
        JaasContext context = parseJaas(configs);
        Map<String, ?> options = context.configurationEntries().get(0).getOptions();
        assertEquals(username, options.get("username"));
        assertEquals(password, options.get("password"));
    }

    @Test
    void stringRepresentationAndErrorsDoNotContainCredentialsOrFullJaas() {
        String usernameMarker = "USER_MARKER_7a1";
        String passwordMarker = "PASSWORD_MARKER_9b2\\\"";
        KafkaConnectionProperties props = KafkaConnectionProperties.of(
                "broker:9092", "SASL_PLAINTEXT", "PLAIN", usernameMarker, passwordMarker);
        String propsText = props.toString();
        assertFalse(propsText.contains(usernameMarker));
        assertFalse(propsText.contains("PASSWORD_MARKER_9b2"));
        assertFalse(propsText.contains("PlainLoginModule"));

        KafkaClientConfigurationException e = assertThrows(
                KafkaClientConfigurationException.class,
                () -> builder.build(KafkaConnectionProperties.of(
                        "broker:9092", "", "PLAIN", usernameMarker, passwordMarker)));
        assertFalse(e.getMessage().contains(usernameMarker));
        assertFalse(e.getMessage().contains("PASSWORD_MARKER_9b2"));
        assertFalse(e.getMessage().contains("PlainLoginModule"));
    }

    private static JaasContext parseJaas(Map<String, Object> configs) {
        Map<String, Object> parsed = new java.util.HashMap<>(configs);
        parsed.put(SaslConfigs.SASL_JAAS_CONFIG,
                new Password((String) configs.get(SaslConfigs.SASL_JAAS_CONFIG)));
        return JaasContext.loadClientContext(parsed);
    }
}
