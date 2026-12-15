package com.bsoft.cdcconfig.common.kafka;

import com.bsoft.cdcconfig.largescreen.stats.kafka.config.KafkaStatsProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.util.StreamUtils;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class KafkaConnectionPropertiesTest {

    private final YamlPropertySourceLoader loader = new YamlPropertySourceLoader();

    private MockEnvironment environmentWithApplicationYml() throws Exception {
        MockEnvironment environment = new MockEnvironment();
        List<PropertySource<?>> sources = loader.load("classpathApplicationYml",
                new ClassPathResource("application.yml"));
        for (PropertySource<?> source : sources) {
            environment.getPropertySources().addLast(source);
        }
        return environment;
    }

    @Test
    void applicationYmlProvidesPublicDefaultsAndDedicatedParams() throws Exception {
        MockEnvironment environment = environmentWithApplicationYml();

        KafkaConnectionProperties properties = new KafkaConnectionProperties(environment);
        assertEquals("", properties.getBootstrapServers());
        assertEquals("SASL_PLAINTEXT", properties.getSecurityProtocol());
        assertEquals("PLAIN", properties.getSaslMechanism());
        assertEquals("", properties.getUsername());
        assertEquals("", properties.getPassword());
        assertFalse(properties.isBootstrapConfigured());

        assertNull(environment.getProperty("cdc.large-screen.kafka.bootstrap-servers"));

        KafkaStatsProperties stats = new KafkaStatsProperties();
        Binder.get(environment).bind("cdc.large-screen.kafka", Bindable.ofInstance(stats));
        assertEquals("cdc-config-large-screen-stats", stats.getClientId());
        assertEquals(1000L, stats.getPollTimeoutMs());
        assertEquals(60L, stats.getAlarmIntervalSeconds());
        assertEquals(5000L, stats.getRetryBackoffMs());

        String yaml = StreamUtils.copyToString(
                new ClassPathResource("application.yml").getInputStream(),
                StandardCharsets.UTF_8);
        assertFalse(yaml.contains("CDC_KAFKA_BOOTSTRAP_SERVERS"));
    }

    @Test
    void dedicatedParamsStillSupportEnvironmentOverrides() throws Exception {
        MockEnvironment environment = environmentWithApplicationYml();
        Map<String, Object> env = new HashMap<>();
        env.put("CDC_KAFKA_CLIENT_ID", "env-client-id");
        env.put("CDC_KAFKA_POLL_TIMEOUT_MS", "250");
        env.put("CDC_KAFKA_ALARM_INTERVAL_SECONDS", "7");
        env.put("CDC_KAFKA_RETRY_BACKOFF_MS", "9");
        environment.getPropertySources().addFirst(
                new SystemEnvironmentPropertySource("systemEnvironment", env));

        KafkaStatsProperties stats = new KafkaStatsProperties();
        Binder.get(environment).bind("cdc.large-screen.kafka", Bindable.ofInstance(stats));
        assertEquals("env-client-id", stats.getClientId());
        assertEquals(250L, stats.getPollTimeoutMs());
        assertEquals(7L, stats.getAlarmIntervalSeconds());
        assertEquals(9L, stats.getRetryBackoffMs());
    }

    @Test
    void legacyBootstrapEnvironmentVariableAloneDoesNotBindNewPrefix() throws Exception {
        MockEnvironment environment = environmentWithApplicationYml();
        Map<String, Object> env = new HashMap<>();
        env.put("CDC_KAFKA_BOOTSTRAP_SERVERS", "old-broker:9092");
        environment.getPropertySources().addFirst(
                new SystemEnvironmentPropertySource("systemEnvironment", env));

        // control: unmodified Boot Binder would have mapped the legacy env var to the new key
        assertEquals("old-broker:9092", Binder.get(environment)
                .bind("cdc.kafka.bootstrap-servers", String.class).orElse(null));

        KafkaConnectionProperties properties = new KafkaConnectionProperties(environment);
        assertEquals("", properties.getBootstrapServers());
        assertFalse(properties.isBootstrapConfigured());
        assertEquals("SASL_PLAINTEXT", properties.getSecurityProtocol());
        assertEquals("PLAIN", properties.getSaslMechanism());
    }

    @Test
    void legacyBootstrapPropertyKeyAloneDoesNotBindNewPrefix() throws Exception {
        MockEnvironment environment = environmentWithApplicationYml();
        Map<String, Object> legacy = new HashMap<>();
        legacy.put("cdc.large-screen.kafka.bootstrap-servers", "old-broker:9092");
        environment.getPropertySources().addFirst(
                new MapPropertySource("legacyAddress", legacy));

        KafkaConnectionProperties properties = new KafkaConnectionProperties(environment);
        assertEquals("", properties.getBootstrapServers());
        assertFalse(properties.isBootstrapConfigured());
    }

    @Test
    void externalSyntheticConfigOverridesDefaultsAndReloadsOnRestart(@TempDir Path tempDir)
            throws Exception {
        Path external = tempDir.resolve("config/application.yml");
        Files.createDirectories(external.getParent());
        String password = "syn\"the\\tic_pass";
        String yaml = "cdc:\n"
                + "  kafka:\n"
                + "    bootstrap-servers: external-broker:9092\n"
                + "    security-protocol: SASL_PLAINTEXT\n"
                + "    sasl-mechanism: PLAIN\n"
                + "    username: synthetic-user\n"
                + "    password: 'syn\"the\\tic_pass'\n";
        Files.write(external, yaml.getBytes(StandardCharsets.UTF_8));

        KafkaConnectionProperties first = bindWithExternal(tempDir, external);
        assertEquals("external-broker:9092", first.getBootstrapServers());
        assertTrue(first.isBootstrapConfigured());
        assertEquals("SASL_PLAINTEXT", first.getSecurityProtocol());
        assertEquals("PLAIN", first.getSaslMechanism());
        assertEquals("synthetic-user", first.getUsername());
        assertEquals(password, first.getPassword());
        assertFalse(first.toString().contains("synthetic-user"));
        assertFalse(first.toString().contains(password));

        String changed = "cdc:\n"
                + "  kafka:\n"
                + "    bootstrap-servers: changed-broker:9093\n"
                + "    security-protocol: SASL_PLAINTEXT\n"
                + "    sasl-mechanism: PLAIN\n"
                + "    username: changed-user\n"
                + "    password: 'changed\"pass\\word'\n";
        Files.write(external, changed.getBytes(StandardCharsets.UTF_8));

        KafkaConnectionProperties second = bindWithExternal(tempDir, external);
        assertEquals("changed-broker:9093", second.getBootstrapServers());
        assertEquals("changed-user", second.getUsername());
        assertEquals("changed\"pass\\word", second.getPassword());
    }

    private KafkaConnectionProperties bindWithExternal(Path tempDir, Path external)
            throws Exception {
        MockEnvironment environment = environmentWithApplicationYml();
        List<PropertySource<?>> externalSources = loader.load("externalConfig",
                new FileSystemResource(external.toFile()));
        for (int i = externalSources.size() - 1; i >= 0; i--) {
            environment.getPropertySources().addFirst(externalSources.get(i));
        }
        return new KafkaConnectionProperties(environment);
    }
}
