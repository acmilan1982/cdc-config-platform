package com.bsoft.cdcconfig.largescreen.stats.kafka.consumer;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.bsoft.cdcconfig.common.kafka.KafkaClientPropertiesBuilder;
import com.bsoft.cdcconfig.common.kafka.KafkaConnectionProperties;
import com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm.KafkaBatchAggregationResult;
import com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm.KafkaBatchAggregator;
import com.bsoft.cdcconfig.largescreen.stats.kafka.config.KafkaStatsConfigLoader;
import com.bsoft.cdcconfig.largescreen.stats.kafka.config.KafkaStatsProperties;
import com.bsoft.cdcconfig.largescreen.stats.kafka.config.KafkaStatsStartupException;
import com.bsoft.cdcconfig.largescreen.stats.kafka.config.KafkaStatsTaskConfig;
import com.bsoft.cdcconfig.largescreen.stats.kafka.config.KafkaStatsTopicResolver;
import com.bsoft.cdcconfig.largescreen.stats.kafka.message.KafkaLogMessageParser;
import com.bsoft.cdcconfig.largescreen.stats.kafka.progress.KafkaStatsBatchCommitter;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.kafka.clients.CommonClientConfigs;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.common.TopicPartition;
import org.apache.kafka.common.config.ConfigException;
import org.apache.kafka.common.config.SaslConfigs;
import org.apache.kafka.common.config.types.Password;
import org.apache.kafka.common.errors.DisconnectException;
import org.apache.kafka.common.errors.SaslAuthenticationException;
import org.apache.kafka.common.errors.TimeoutException;
import org.apache.kafka.common.errors.TopicAuthorizationException;
import org.apache.kafka.common.security.JaasContext;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KafkaStatsConsumerStartupTest {

    private static final String TASK = "LARGE_SCREEN_KAFKA_STATS";
    private static final String TOPIC = "cdc.sync.server.logs.v1";
    private static final TopicPartition TP = new TopicPartition(TOPIC, 0);
    private static final String USER_MARKER = "USER_MARKER_7a1";
    private static final String PASS_MARKER = "PASS_MARKER_9b2";
    private static final String VALID_USER = USER_MARKER + "\"\\u";
    private static final String VALID_PASS = PASS_MARKER + "\"\\p\\\"";
    private static final String WRONG_PASS_MARKER = "WRONG_PASS_MARKER_8c3";

    private Logger startupLogger;
    private Logger engineLogger;
    private ListAppender<ILoggingEvent> appender;
    private Level originalStartupLevel;
    private Level originalEngineLevel;
    private final List<KafkaStatsConsumerStartup> activeStartups = new ArrayList<>();

    @BeforeEach
    void setUp() {
        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        startupLogger = context.getLogger(KafkaStatsConsumerStartup.class);
        engineLogger = context.getLogger(KafkaStatsConsumerEngine.class);
        originalStartupLevel = startupLogger.getLevel();
        originalEngineLevel = engineLogger.getLevel();
        appender = new ListAppender<>();
        appender.setContext(context);
        appender.start();
        startupLogger.addAppender(appender);
        engineLogger.addAppender(appender);
        startupLogger.setLevel(Level.INFO);
        engineLogger.setLevel(Level.INFO);
    }

    @AfterEach
    void tearDown() {
        for (KafkaStatsConsumerStartup startup : activeStartups) {
            startup.shutdown();
        }
        activeStartups.clear();
        startupLogger.detachAppender(appender);
        engineLogger.detachAppender(appender);
        appender.stop();
        startupLogger.setLevel(originalStartupLevel);
        engineLogger.setLevel(originalEngineLevel);
    }

    @Test
    void blankAddressPausesWithoutLoadingConfigOrCreatingConsumer() throws Exception {
        String[] blanks = {null, "", "   "};
        for (String blank : blanks) {
            clearLogs();
            Fixture f = new Fixture(KafkaConnectionProperties.of(
                    blank, "SASL_PLAINTEXT", "PLAIN", VALID_USER, VALID_PASS));
            start(f);

            assertNull(f.startup.getEngine());
            assertNull(f.startup.getWorker());
            assertEquals(0, f.factory.createCalls.get());
            verify(f.loader, never()).load();
            verify(f.resolver, never()).resolveTopic();

            String logs = joined(logs());
            assertTrue(logs.contains("cdc.kafka.bootstrap-servers"), logs);
            assertNoSensitive(logs);
        }
    }

    @Test
    void legacyAddressEntriesAloneDoNotConnect() throws Exception {
        MockEnvironment legacyKeyEnv = new MockEnvironment();
        Map<String, Object> legacy = new HashMap<>();
        legacy.put("cdc.large-screen.kafka.bootstrap-servers", "old-broker:9092");
        legacyKeyEnv.getPropertySources().addFirst(
                new MapPropertySource("legacyAddress", legacy));

        MockEnvironment legacyEnvVarEnv = new MockEnvironment();
        Map<String, Object> env = new HashMap<>();
        env.put("CDC_KAFKA_BOOTSTRAP_SERVERS", "old-broker:9092");
        legacyEnvVarEnv.getPropertySources().addFirst(
                new SystemEnvironmentPropertySource("systemEnvironment", env));

        List<ConfigurableEnvironment> environments = Arrays.asList(legacyKeyEnv, legacyEnvVarEnv);
        for (ConfigurableEnvironment environment : environments) {
            clearLogs();
            KafkaConnectionProperties connection = new KafkaConnectionProperties(environment);
            assertFalse(connection.isBootstrapConfigured());
            Fixture f = new Fixture(connection);
            start(f);

            assertNull(f.startup.getEngine());
            assertNull(f.startup.getWorker());
            assertEquals(0, f.factory.createCalls.get());
            verify(f.loader, never()).load();
            verify(f.resolver, never()).resolveTopic();
            String logs = joined(logs());
            assertTrue(logs.contains("cdc.kafka.bootstrap-servers"), logs);
            assertNoSensitive(logs);
        }
    }

    @Test
    void disabledTaskSkipsDependenciesAndReenabledTaskStillValidatesThem() throws Exception {
        Fixture disabled = new Fixture(validConnection());
        disabled.task(new KafkaStatsTaskConfig(TASK, 0, 100, 60));
        clearLogs();
        start(disabled);

        assertNull(disabled.startup.getEngine());
        assertNull(disabled.startup.getWorker());
        assertEquals(0, disabled.factory.createCalls.get());
        verify(disabled.loader, times(1)).load();
        verify(disabled.resolver, never()).resolveTopic();
        assertTrue(joined(logs()).contains("已停用"), joined(logs()));

        clearLogs();
        Fixture invalidTask = new Fixture(validConnection());
        invalidTask.configLoadFails(new KafkaStatsStartupException(
                "CDC_STATS_TASK_CONFIG 缺少 TASK_CODE='" + TASK + "' 配置"));
        start(invalidTask);
        assertNull(invalidTask.startup.getEngine());
        assertEquals(0, invalidTask.factory.createCalls.get());
        verify(invalidTask.resolver, never()).resolveTopic();
        assertTrue(joined(logs()).contains("缺少"), joined(logs()));

        clearLogs();
        Fixture missingTopic = new Fixture(validConnection());
        missingTopic.topicFails(new KafkaStatsStartupException("中心端未登记"));
        start(missingTopic);
        assertNull(missingTopic.startup.getEngine());
        assertEquals(0, missingTopic.factory.createCalls.get());
        verify(missingTopic.resolver, times(1)).resolveTopic();
        assertTrue(joined(logs()).contains("中心端未登记"), joined(logs()));

        clearLogs();
        Fixture enabled = new Fixture(validConnection());
        enabled.task(new KafkaStatsTaskConfig(TASK, 1, 100, 60));
        ScriptedConsumer consumer = consumer(0L, 1L);
        addRecord(consumer, 0L, success("1"));
        enabled.factory.enqueue(consumer);
        start(enabled);

        assertNotNull(enabled.startup.getEngine());
        assertNotNull(enabled.startup.getWorker());
        assertTrue(enabled.committer.commitLatch.await(3, TimeUnit.SECONDS));
        enabled.startup.shutdown();

        assertEquals(1, enabled.committer.commits);
        assertEquals(1, enabled.factory.createCalls.get());
        assertEquals(100, number(enabled.factory.configs.get(0)
                .get(ConsumerConfig.MAX_POLL_RECORDS_CONFIG)).intValue());
        verify(enabled.loader, times(1)).load();
        verify(enabled.resolver, times(1)).resolveTopic();
        String logs = joined(logs());
        assertTrue(logs.contains("大屏 Kafka 消费线程已启动"), logs);
        assertTrue(logs.contains("flushIntervalSeconds=60"), logs);
        assertNoSensitive(logs);
    }

    @Test
    void missingOrBlankAuthFieldsPauseAndNameEveryField() throws Exception {
        Object[][] cases = {
                {null, "PLAIN", VALID_USER, VALID_PASS, "cdc.kafka.security-protocol"},
                {"   ", "PLAIN", VALID_USER, VALID_PASS, "cdc.kafka.security-protocol"},
                {"SASL_PLAINTEXT", null, VALID_USER, VALID_PASS, "cdc.kafka.sasl-mechanism"},
                {"SASL_PLAINTEXT", "  ", VALID_USER, VALID_PASS, "cdc.kafka.sasl-mechanism"},
                {"SASL_PLAINTEXT", "PLAIN", null, VALID_PASS, "cdc.kafka.username"},
                {"SASL_PLAINTEXT", "PLAIN", "   ", VALID_PASS, "cdc.kafka.username"},
                {"SASL_PLAINTEXT", "PLAIN", VALID_USER, null, "cdc.kafka.password"},
                {"SASL_PLAINTEXT", "PLAIN", VALID_USER, "  ", "cdc.kafka.password"}
        };
        for (Object[] item : cases) {
            clearLogs();
            Fixture f = new Fixture(KafkaConnectionProperties.of(
                    "broker:19092", (String) item[0], (String) item[1],
                    (String) item[2], (String) item[3]));
            start(f);

            assertNull(f.startup.getEngine());
            assertNull(f.startup.getWorker());
            assertEquals(0, f.factory.createCalls.get());
            verify(f.loader, times(1)).load();
            verify(f.resolver, never()).resolveTopic();
            String logs = joined(logs());
            assertTrue(logs.contains((String) item[4]), logs);
            assertTrue(logs.contains("暂停"), logs);
            assertNoSensitive(logs);
        }

        clearLogs();
        Fixture all = new Fixture(KafkaConnectionProperties.of(
                "broker:19092", null, null, null, null));
        start(all);
        assertNull(all.startup.getEngine());
        assertEquals(0, all.factory.createCalls.get());
        verify(all.resolver, never()).resolveTopic();
        String logs = joined(logs());
        assertTrue(logs.contains("cdc.kafka.security-protocol"), logs);
        assertTrue(logs.contains("cdc.kafka.sasl-mechanism"), logs);
        assertTrue(logs.contains("cdc.kafka.username"), logs);
        assertTrue(logs.contains("cdc.kafka.password"), logs);
        assertNoSensitive(logs);
    }

    @Test
    void unsupportedProtocolOrMechanismIsRejectedWithoutFallback() throws Exception {
        String[][] protocolCases = {
                {"PLAINTEXT", "仅支持 SASL_PLAINTEXT"},
                {"SASL_SSL", "仅支持 SASL_PLAINTEXT"},
                {"sasl_plaintext", "仅支持 SASL_PLAINTEXT"}
        };
        for (String[] item : protocolCases) {
            clearLogs();
            Fixture f = new Fixture(KafkaConnectionProperties.of(
                    "broker:19092", item[0], "PLAIN", VALID_USER, VALID_PASS));
            start(f);

            assertNull(f.startup.getEngine());
            assertNull(f.startup.getWorker());
            assertEquals(0, f.factory.createCalls.get());
            verify(f.resolver, never()).resolveTopic();
            String logs = joined(logs());
            assertTrue(logs.contains("cdc.kafka.security-protocol"), logs);
            assertTrue(logs.contains(item[1]), logs);
            assertNoSensitive(logs);
        }

        String[][] mechanismCases = {
                {"SCRAM-SHA-256", "仅支持 PLAIN"},
                {"GSSAPI", "仅支持 PLAIN"},
                {"plain", "仅支持 PLAIN"}
        };
        for (String[] item : mechanismCases) {
            clearLogs();
            Fixture f = new Fixture(KafkaConnectionProperties.of(
                    "broker:19092", "SASL_PLAINTEXT", item[0], VALID_USER, VALID_PASS));
            start(f);

            assertNull(f.startup.getEngine());
            assertNull(f.startup.getWorker());
            assertEquals(0, f.factory.createCalls.get());
            verify(f.resolver, never()).resolveTopic();
            String logs = joined(logs());
            assertTrue(logs.contains("cdc.kafka.sasl-mechanism"), logs);
            assertTrue(logs.contains(item[1]), logs);
            assertNoSensitive(logs);
        }
    }

    @Test
    void validConfigBuildsIndependentClientPropertiesAndConsumes() throws Exception {
        Fixture f = new Fixture(validConnection());
        ScriptedConsumer consumer = consumer(0L, 1L);
        addRecord(consumer, 0L, success("1"));
        f.factory.enqueue(consumer);
        clearLogs();
        start(f);

        assertTrue(f.committer.commitLatch.await(3, TimeUnit.SECONDS));
        f.startup.shutdown();

        assertEquals(1, f.factory.createCalls.get());
        assertEquals(1, f.committer.commits);
        assertEquals(1L, f.committer.dbOffset.longValue());
        assertEquals(10, f.factory.configs.get(0).size());
        Map<String, Object> configs = f.factory.configs.get(0);
        assertEquals("broker:19092", configs.get(CommonClientConfigs.BOOTSTRAP_SERVERS_CONFIG));
        assertEquals("SASL_PLAINTEXT", configs.get(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG));
        assertEquals("PLAIN", configs.get(SaslConfigs.SASL_MECHANISM));
        assertEquals("cdc-config-large-screen-stats", configs.get(ConsumerConfig.CLIENT_ID_CONFIG));
        assertEquals(Boolean.FALSE, configs.get(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG));
        assertEquals("none", configs.get(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG));
        assertEquals(StringDeserializer.class.getName(),
                configs.get(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG));
        assertEquals(StringDeserializer.class.getName(),
                configs.get(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG));
        assertEquals(100, number(configs.get(ConsumerConfig.MAX_POLL_RECORDS_CONFIG)).intValue());

        JaasContext context = parseJaas(configs);
        assertEquals(1, context.configurationEntries().size());
        Map<String, ?> options = context.configurationEntries().get(0).getOptions();
        assertEquals(VALID_USER, options.get("username"));
        assertEquals(VALID_PASS, options.get("password"));

        String logs = joined(logs());
        assertTrue(logs.contains("大屏 Kafka 消费线程已启动"), logs);
        assertTrue(logs.contains("Kafka 认证及分区边界读取成功"), logs);
        assertTrue(logs.contains("Kafka 消费位点就绪"), logs);
        assertNoSensitive(logs);
    }

    @Test
    void authenticationFailurePausesWithoutProgressAndFixedRestartConsumes()
            throws Exception {
        Fixture failed = new Fixture(KafkaConnectionProperties.of(
                "broker:19092", "SASL_PLAINTEXT", "PLAIN", VALID_USER, WRONG_PASS_MARKER));
        ScriptedConsumer denied = new ScriptedConsumer();
        denied.failBeginning(new SaslAuthenticationException(
                "bad credentials RAW_AUTH_MARKER"));
        failed.factory.enqueue(denied);
        clearLogs();
        start(failed);
        awaitWorkerStopped(failed.startup.getWorker());
        failed.startup.shutdown();

        assertEquals(1, failed.factory.createCalls.get());
        assertEquals(1, denied.closeCount());
        assertEquals(0, failed.committer.reads);
        assertEquals(0, failed.committer.initializes);
        assertEquals(0, failed.committer.commits);
        assertEquals(0, failed.sleeper.sleepCount());
        String failureLogs = joined(logs());
        assertTrue(failureLogs.contains("认证失败"), failureLogs);
        assertTrue(failureLogs.contains("重启"), failureLogs);
        assertTrue(failureLogs.contains(TOPIC), failureLogs);
        assertTrue(failureLogs.contains("SaslAuthenticationException"), failureLogs);
        assertFalse(failureLogs.contains("Kafka 认证及分区边界读取成功"), failureLogs);
        assertFalse(failureLogs.contains("Kafka 消费位点就绪"), failureLogs);
        assertFalse(failureLogs.contains("RAW_AUTH_MARKER"), failureLogs);
        assertFalse(failureLogs.contains(WRONG_PASS_MARKER), failureLogs);
        assertNoSensitive(failureLogs);

        clearLogs();
        Fixture fixed = new Fixture(validConnection());
        ScriptedConsumer consumer = consumer(0L, 1L);
        addRecord(consumer, 0L, success("1"));
        fixed.factory.enqueue(consumer);
        start(fixed);
        assertTrue(fixed.committer.commitLatch.await(3, TimeUnit.SECONDS));
        fixed.startup.shutdown();

        assertEquals(1, fixed.committer.commits);
        assertEquals(1L, fixed.committer.dbOffset.longValue());
        JaasContext context = parseJaas(fixed.factory.configs.get(0));
        assertEquals(VALID_PASS, context.configurationEntries().get(0).getOptions().get("password"));
        String fixedLogs = joined(logs());
        assertTrue(fixedLogs.contains("大屏 Kafka 消费线程已启动"), fixedLogs);
        assertTrue(fixedLogs.contains("Kafka 认证及分区边界读取成功"), fixedLogs);
        assertTrue(fixedLogs.contains("Kafka 消费位点就绪"), fixedLogs);
        assertNoSensitive(fixedLogs);
    }

    @Test
    void nestedAuthenticationFailureStopsWithoutRetryOrLeakingCauseMessage()
            throws Exception {
        Fixture f = new Fixture(validConnection());
        ScriptedConsumer consumer = new ScriptedConsumer();
        consumer.failBeginning(new RuntimeException("outer RAW_OUTER_MARKER",
                new RuntimeException(new SaslAuthenticationException(
                        "mechanism mismatch RAW_NESTED_MARKER"))));
        f.factory.enqueue(consumer);
        clearLogs();
        start(f);
        awaitWorkerStopped(f.startup.getWorker());
        f.startup.shutdown();

        assertEquals(1, f.factory.createCalls.get());
        assertEquals(1, consumer.closeCount());
        assertEquals(0, f.committer.reads);
        assertEquals(0, f.committer.initializes);
        assertEquals(0, f.committer.commits);
        assertEquals(0, f.sleeper.sleepCount());
        String logs = joined(logs());
        assertTrue(logs.contains("认证失败"), logs);
        assertTrue(logs.contains("重启"), logs);
        assertTrue(logs.contains("RuntimeException"), logs);
        assertFalse(logs.contains("RAW_OUTER_MARKER"), logs);
        assertFalse(logs.contains("RAW_NESTED_MARKER"), logs);
        assertFalse(logs.contains("Kafka 认证及分区边界读取成功"), logs);
        assertFalse(logs.contains("Kafka 消费位点就绪"), logs);
        assertNoSensitive(logs);
    }

    @Test
    void topicAuthorizationFailureIsDistinctAndTerminal() throws Exception {
        Fixture f = new Fixture(validConnection());
        ScriptedConsumer consumer = new ScriptedConsumer();
        consumer.failEnd(new TopicAuthorizationException("denied RAW_AUTHZ_MARKER"));
        f.factory.enqueue(consumer);
        clearLogs();
        start(f);
        awaitWorkerStopped(f.startup.getWorker());
        f.startup.shutdown();

        assertEquals(1, f.factory.createCalls.get());
        assertEquals(1, consumer.closeCount());
        assertEquals(0, f.committer.reads);
        assertEquals(0, f.committer.initializes);
        assertEquals(0, f.committer.commits);
        assertEquals(0, f.sleeper.sleepCount());
        String logs = joined(logs());
        assertTrue(logs.contains("Topic 访问被拒绝"), logs);
        assertTrue(logs.contains("权限"), logs);
        assertTrue(logs.contains("重启"), logs);
        assertTrue(logs.contains(TOPIC), logs);
        assertTrue(logs.contains("TopicAuthorizationException"), logs);
        assertFalse(logs.contains("认证失败"), logs);
        assertFalse(logs.contains("RAW_AUTHZ_MARKER"), logs);
        assertFalse(logs.contains("Kafka 认证及分区边界读取成功"), logs);
        assertFalse(logs.contains("Kafka 消费位点就绪"), logs);
        assertNoSensitive(logs);
    }

    @Test
    void invalidClientConfigurationInsideWorkerIsTerminalAndSanitized() throws Exception {
        Fixture f = new Fixture(validConnection());
        ScriptedConsumer consumer = new ScriptedConsumer();
        consumer.failBeginning(new ConfigException("RAW_CONFIG_MARKER"));
        f.factory.enqueue(consumer);
        clearLogs();
        start(f);
        awaitWorkerStopped(f.startup.getWorker());
        f.startup.shutdown();

        assertEquals(1, f.factory.createCalls.get());
        assertEquals(1, consumer.closeCount());
        assertEquals(0, f.committer.reads);
        assertEquals(0, f.committer.initializes);
        assertEquals(0, f.committer.commits);
        assertEquals(0, f.sleeper.sleepCount());
        String logs = joined(logs());
        assertTrue(logs.contains("客户端配置错误"), logs);
        assertTrue(logs.contains("cdc.kafka"), logs);
        assertTrue(logs.contains("修正"), logs);
        assertTrue(logs.contains("ConfigException"), logs);
        assertTrue(logs.contains("bootstrap-servers"), logs);
        assertTrue(logs.contains("security-protocol"), logs);
        assertTrue(logs.contains("sasl-mechanism"), logs);
        assertTrue(logs.contains("username"), logs);
        assertTrue(logs.contains("password"), logs);
        assertFalse(logs.contains("RAW_CONFIG_MARKER"), logs);
        assertFalse(logs.contains("Kafka 认证及分区边界读取成功"), logs);
        assertFalse(logs.contains("Kafka 消费位点就绪"), logs);
        assertNoSensitive(logs);
    }

    @Test
    void startupTimeoutRetriesWithBackoffThenConsumesOnSecondConnection() throws Exception {
        Fixture f = new Fixture(validConnection());
        ScriptedConsumer first = new ScriptedConsumer();
        first.failBeginning(new TimeoutException("broker timeout RAW_TIMEOUT_MARKER"));
        ScriptedConsumer second = consumer(0L, 1L);
        addRecord(second, 0L, success("1"));
        f.factory.enqueue(first).enqueue(second);
        clearLogs();
        start(f);

        assertTrue(f.committer.commitLatch.await(3, TimeUnit.SECONDS));
        f.startup.shutdown();

        assertEquals(2, f.factory.createCalls.get());
        assertEquals(1, first.closeCount());
        assertBackoffThenPollPauses(f.sleeper.durationsSnapshot());
        assertEquals(1, f.committer.commits);
        assertEquals(1L, f.committer.dbOffset.longValue());
        String logs = joined(logs());
        assertTrue(logs.contains("临时失败"), logs);
        assertTrue(logs.contains("退避 7ms"), logs);
        assertTrue(logs.contains("TimeoutException"), logs);
        assertTrue(logs.contains("Kafka 认证及分区边界读取成功"), logs);
        assertTrue(logs.contains("Kafka 消费位点就绪"), logs);
        assertFalse(logs.contains("RAW_TIMEOUT_MARKER"), logs);
        assertNoSensitive(logs);
    }

    @Test
    void runtimeDisconnectBacksOffAndResumesFromCommittedProgressWithoutDoubleCounting()
            throws Exception {
        Fixture f = new Fixture(validConnection());
        f.task(new KafkaStatsTaskConfig(TASK, 1, 100, 60));
        ScriptedConsumer consumer = consumer(0L, 2L);
        addRecord(consumer, 0L, success("1"));
        addRecord(consumer, 1L, success("2"));
        consumer.failNextPoll(new DisconnectException("disconnect RAW_DISCONNECT_MARKER"));
        f.factory.enqueue(consumer);
        clearLogs();
        start(f);

        awaitCondition(() -> f.committer.commits == 1, "one timed interval commit");
        f.startup.shutdown();

        assertEquals(1, f.committer.commits);
        assertEquals(2L, f.committer.dbOffset.longValue());
        assertEquals(1, f.committer.committedRanges.size());
        assertEquals(0L, f.committer.committedRanges.get(0)[0]);
        assertEquals(2L, f.committer.committedRanges.get(0)[1]);
        assertEquals(1, f.factory.createCalls.get());
        assertBackoffThenPollPauses(f.sleeper.durationsSnapshot());
        assertEquals(2, consumer.pollAttempts());
        String logs = joined(logs());
        assertTrue(logs.contains("临时失败"), logs);
        assertTrue(logs.contains("退避 7ms"), logs);
        assertTrue(logs.contains("DisconnectException"), logs);
        assertTrue(logs.contains("Kafka 认证及分区边界读取成功"), logs);
        assertTrue(logs.contains("Kafka 消费位点就绪"), logs);
        assertFalse(logs.contains("RAW_DISCONNECT_MARKER"), logs);
        assertNoSensitive(logs);
    }

    @Test
    void runtimeReauthenticationFailureIsTerminalWithoutProgressWrites() throws Exception {
        Fixture f = new Fixture(validConnection());
        f.committer.dbOffset = 0L;
        ScriptedConsumer consumer = consumer(0L, 1L);
        consumer.failNextPoll(new SaslAuthenticationException(
                "runtime reauth RAW_REAUTH_MARKER"));
        f.factory.enqueue(consumer);
        clearLogs();
        start(f);
        awaitWorkerStopped(f.startup.getWorker());
        f.startup.shutdown();

        assertEquals(1, f.factory.createCalls.get());
        assertEquals(1, consumer.closeCount());
        assertEquals(0, f.committer.initializes);
        assertEquals(0, f.committer.commits);
        assertEquals(0, f.sleeper.sleepCount());
        assertEquals(0L, f.startup.getEngine().getCurrentOffset());
        String logs = joined(logs());
        assertTrue(logs.contains("认证失败"), logs);
        assertTrue(logs.contains("重启"), logs);
        assertTrue(logs.contains("SaslAuthenticationException"), logs);
        assertFalse(logs.contains("RAW_REAUTH_MARKER"), logs);
        assertNoSensitive(logs);
    }

    @Test
    void outOfRangeProgressDoesNotLogOffsetReady() throws Exception {
        Fixture f = new Fixture(validConnection());
        f.committer.dbOffset = 205L;
        ScriptedConsumer consumer = consumer(100L, 200L);
        f.factory.enqueue(consumer);
        clearLogs();
        start(f);

        assertTrue(f.committer.readLatch.await(3, TimeUnit.SECONDS));
        f.startup.shutdown();

        assertEquals(1, f.factory.createCalls.get());
        assertEquals(0, f.committer.initializes);
        assertEquals(0, f.committer.commits);
        String logs = joined(logs());
        assertTrue(logs.contains("Kafka 认证及分区边界读取成功"), logs);
        assertTrue(logs.contains("超出末尾位置"), logs);
        assertFalse(logs.contains("Kafka 消费位点就绪"), logs);
        assertNoSensitive(logs);
    }

    @Test
    void recoveryBoundaryTerminalFailuresStopWorkerWithoutRetryOrLeak() throws Exception {
        String[] kinds = {"AUTH", "AUTH_WRAPPED", "AUTHZ", "AUTHZ_WRAPPED",
                "CONFIG", "CONFIG_WRAPPED"};
        for (String kind : kinds) {
            for (boolean failBeginning : new boolean[]{true, false}) {
                assertRecoveryBoundaryTerminal(boundaryFailure(kind), failBeginning,
                        expectedTerminalLog(kind));
            }
        }
    }

    @Test
    void outOfRangeBoundaryTerminalFailuresStopWorkerWithoutRetryOrLeak() throws Exception {
        String[] kinds = {"AUTH", "AUTH_WRAPPED", "AUTHZ", "AUTHZ_WRAPPED",
                "CONFIG", "CONFIG_WRAPPED"};
        for (String kind : kinds) {
            for (boolean failBeginning : new boolean[]{true, false}) {
                assertOutOfRangeBoundaryTerminal(boundaryFailure(kind), failBeginning,
                        expectedTerminalLog(kind));
            }
        }
    }

    @Test
    void transientBoundaryFailuresInRecoveryAndOutOfRangeBackOffThenRecover()
            throws Exception {
        for (boolean failBeginning : new boolean[]{true, false}) {
            assertRecoveryBoundaryTransient(failBeginning);
        }
        for (boolean failBeginning : new boolean[]{true, false}) {
            assertOutOfRangeBoundaryTransient(failBeginning);
        }
    }

    private void assertRecoveryBoundaryTerminal(RuntimeException failure,
                                                boolean failBeginning,
                                                String expectedLog) throws Exception {
        Fixture f = new Fixture(validConnection());
        ScriptedConsumer consumer = consumer(0L, 1L);
        addRecord(consumer, 0L, success("1"));
        if (failBeginning) {
            consumer.failBeginningOnCall(3, failure);
        } else {
            consumer.failEndOnCall(3, failure);
        }
        f.factory.enqueue(consumer);
        f.committer.nextCommitFailure = new RuntimeException("write failed RAW_WRITE_ONCE");
        clearLogs();
        start(f);
        awaitWorkerStopped(f.startup.getWorker());
        f.startup.shutdown();

        assertEquals(1, f.factory.createCalls.get());
        assertEquals(1, consumer.closeCount());
        assertEquals(1, consumer.pollAttempts());
        assertEquals(3, consumer.beginningCalls());
        assertEquals(failBeginning ? 2 : 3, consumer.endCalls());
        assertEquals(2, f.committer.reads);
        assertEquals(1, f.committer.initializes);
        assertEquals(1, f.committer.commitAttempts);
        assertEquals(0, f.committer.commits);
        assertTrue(f.committer.committedRanges.isEmpty());
        assertEquals(0, f.sleeper.sleepCount());
        assertEquals(0L, f.startup.getEngine().getCurrentOffset());
        assertEquals(0L, f.startup.getEngine().getCommittedOffset());
        String logs = joined(logs());
        assertTrue(logs.contains(expectedLog), logs);
        assertTrue(logs.contains(failure.getClass().getSimpleName()), logs);
        assertTrue(logs.contains("Kafka 待提交区间异常"), logs);
        assertFalse(logs.contains("RAW_"), logs);
        assertFalse(logs.contains("Kafka 进度恢复完成"), logs);
        assertFalse(logs.contains("恢复确认"), logs);
        assertNoSensitive(logs);
    }

    private void assertOutOfRangeBoundaryTerminal(RuntimeException failure,
                                                  boolean failBeginning,
                                                  String expectedLog) throws Exception {
        Fixture f = new Fixture(validConnection());
        ScriptedConsumer consumer = consumer(0L, 1L);
        addRecord(consumer, 0L, success("1"));
        consumer.failNextPollsWithOutOfRange(1);
        if (failBeginning) {
            consumer.failBeginningOnCall(3, failure);
        } else {
            consumer.failEndOnCall(3, failure);
        }
        f.factory.enqueue(consumer);
        clearLogs();
        start(f);
        awaitWorkerStopped(f.startup.getWorker());
        f.startup.shutdown();

        assertEquals(1, f.factory.createCalls.get());
        assertEquals(1, consumer.closeCount());
        assertEquals(1, consumer.pollAttempts());
        assertEquals(3, consumer.beginningCalls());
        assertEquals(failBeginning ? 2 : 3, consumer.endCalls());
        assertEquals(2, f.committer.reads);
        assertEquals(1, f.committer.initializes);
        assertEquals(0, f.committer.commitAttempts);
        assertEquals(0, f.committer.commits);
        assertTrue(f.committer.committedRanges.isEmpty());
        assertEquals(0, f.sleeper.sleepCount());
        assertEquals(0L, f.startup.getEngine().getCurrentOffset());
        assertEquals(0L, f.startup.getEngine().getCommittedOffset());
        String logs = joined(logs());
        assertTrue(logs.contains(expectedLog), logs);
        assertTrue(logs.contains(failure.getClass().getSimpleName()), logs);
        assertFalse(logs.contains("RAW_"), logs);
        assertFalse(logs.contains("Kafka 进度恢复完成"), logs);
        assertFalse(logs.contains("Kafka 待提交区间异常"), logs);
        assertNoSensitive(logs);
    }

    private void assertRecoveryBoundaryTransient(boolean failBeginning) throws Exception {
        Fixture f = new Fixture(validConnection());
        ScriptedConsumer consumer = consumer(0L, 1L);
        addRecord(consumer, 0L, success("1"));
        RuntimeException timeout = new TimeoutException(
                "boundary timeout RAW_TIMEOUT");
        if (failBeginning) {
            consumer.failBeginningOnCall(3, timeout);
        } else {
            consumer.failEndOnCall(3, timeout);
        }
        f.factory.enqueue(consumer);
        f.committer.nextCommitFailure = new RuntimeException("write failed RAW_WRITE_ONCE");
        clearLogs();
        start(f);

        assertTrue(f.committer.commitLatch.await(3, TimeUnit.SECONDS));
        f.startup.shutdown();

        assertEquals(1, f.factory.createCalls.get());
        assertEquals(1, consumer.closeCount());
        assertEquals(2, consumer.pollAttempts());
        assertTrue(consumer.beginningCalls() >= 5, "beg=" + consumer.beginningCalls());
        assertTrue(consumer.endCalls() >= (failBeginning ? 4 : 5),
                "end=" + consumer.endCalls());
        assertEquals(3, f.committer.reads);
        assertEquals(1, f.committer.initializes);
        assertEquals(2, f.committer.commitAttempts);
        assertEquals(1, f.committer.commits);
        assertEquals(1L, f.committer.dbOffset.longValue());
        assertEquals(1, f.committer.committedRanges.size());
        assertEquals(0L, f.committer.committedRanges.get(0)[0]);
        assertEquals(1L, f.committer.committedRanges.get(0)[1]);
        assertEquals(1L, f.startup.getEngine().getCommittedOffset());
        assertEquals(1L, f.startup.getEngine().getCurrentOffset());
        String logs = joined(logs());
        assertTrue(logs.contains("恢复时读取 Kafka 分区边界失败"), logs);
        assertTrue(logs.contains("TimeoutException"), logs);
        assertTrue(logs.contains("Kafka 进度恢复完成"), logs);
        assertFalse(logs.contains("RAW_"), logs);
        assertNoSensitive(logs);
    }

    private void assertOutOfRangeBoundaryTransient(boolean failBeginning) throws Exception {
        Fixture f = new Fixture(validConnection());
        ScriptedConsumer consumer = consumer(0L, 1L);
        addRecord(consumer, 0L, success("1"));
        consumer.failNextPollsWithOutOfRange(1);
        RuntimeException timeout = new TimeoutException(
                "boundary timeout RAW_TIMEOUT");
        if (failBeginning) {
            consumer.failBeginningOnCall(3, timeout);
        } else {
            consumer.failEndOnCall(3, timeout);
        }
        f.factory.enqueue(consumer);
        clearLogs();
        start(f);

        assertTrue(f.committer.commitLatch.await(3, TimeUnit.SECONDS));
        f.startup.shutdown();

        assertEquals(1, f.factory.createCalls.get());
        assertEquals(1, consumer.closeCount());
        assertEquals(2, consumer.pollAttempts());
        assertTrue(consumer.beginningCalls() >= 5, "beg=" + consumer.beginningCalls());
        assertTrue(consumer.endCalls() >= (failBeginning ? 4 : 5),
                "end=" + consumer.endCalls());
        assertEquals(3, f.committer.reads);
        assertEquals(1, f.committer.initializes);
        assertEquals(1, f.committer.commitAttempts);
        assertEquals(1, f.committer.commits);
        assertEquals(1L, f.committer.dbOffset.longValue());
        assertEquals(1, f.committer.committedRanges.size());
        assertEquals(0L, f.committer.committedRanges.get(0)[0]);
        assertEquals(1L, f.committer.committedRanges.get(0)[1]);
        assertEquals(1L, f.startup.getEngine().getCommittedOffset());
        assertEquals(1L, f.startup.getEngine().getCurrentOffset());
        String logs = joined(logs());
        assertTrue(logs.contains("越界处理时读取 Kafka 分区边界失败"), logs);
        assertTrue(logs.contains("TimeoutException"), logs);
        assertTrue(logs.contains("Kafka 进度恢复完成"), logs);
        assertFalse(logs.contains("RAW_"), logs);
        assertNoSensitive(logs);
    }

    private RuntimeException boundaryFailure(String kind) {
        switch (kind) {
            case "AUTH":
                return new SaslAuthenticationException("boundary auth RAW_DIRECT_AUTH");
            case "AUTH_WRAPPED":
                return new RuntimeException("outer RAW_WRAP_AUTH",
                        new SaslAuthenticationException("inner RAW_NESTED_AUTH"));
            case "AUTHZ":
                return new TopicAuthorizationException("boundary authz RAW_DIRECT_AUTHZ");
            case "AUTHZ_WRAPPED":
                return new RuntimeException("outer RAW_WRAP_AUTHZ",
                        new TopicAuthorizationException("inner RAW_NESTED_AUTHZ"));
            case "CONFIG":
                return new ConfigException("boundary config RAW_DIRECT_CONFIG");
            default:
                return new RuntimeException("outer RAW_WRAP_CONFIG",
                        new ConfigException("inner RAW_NESTED_CONFIG"));
        }
    }

    private String expectedTerminalLog(String kind) {
        if (kind.startsWith("AUTHZ")) {
            return "Topic 访问被拒绝";
        }
        if (kind.startsWith("AUTH")) {
            return "认证失败";
        }
        return "客户端配置错误";
    }

    private KafkaConnectionProperties validConnection() {
        return KafkaConnectionProperties.of(
                "broker:19092", "SASL_PLAINTEXT", "PLAIN", VALID_USER, VALID_PASS);
    }

    private Fixture start(Fixture fixture) {
        activeStartups.add(fixture.startup);
        fixture.startup.startIfConfigured();
        return fixture;
    }

    private void clearLogs() {
        appender.list.clear();
    }

    private List<String> logs() {
        List<String> messages = new ArrayList<>();
        for (ILoggingEvent event : new ArrayList<>(appender.list)) {
            messages.add(event.getFormattedMessage());
        }
        return messages;
    }

    private static String joined(List<String> messages) {
        return String.join("\n", messages);
    }

    private static Number number(Object value) {
        return (Number) value;
    }

    private static void assertNoSensitive(String logs) {
        assertFalse(logs.contains(USER_MARKER), logs);
        assertFalse(logs.contains(PASS_MARKER), logs);
        assertFalse(logs.contains("PlainLoginModule"), logs);
        assertFalse(logs.contains("sasl.jaas.config"), logs);
    }

    private static void awaitCondition(BooleanSupplier condition, String what)
            throws InterruptedException {
        long deadline = System.currentTimeMillis() + 3000L;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(5L);
        }
        fail("timed out waiting for " + what);
    }

    private static void awaitWorkerStopped(Thread worker) throws InterruptedException {
        assertNotNull(worker);
        worker.join(3000L);
        assertFalse(worker.isAlive(), "worker thread should stop");
    }

    private static void assertBackoffThenPollPauses(List<Long> durations) {
        assertFalse(durations.isEmpty(), "expected at least one backoff sleep");
        assertEquals(7L, durations.get(0).longValue(), durations.toString());
        for (int i = 1; i < durations.size(); i++) {
            assertEquals(10L, durations.get(i).longValue(), durations.toString());
        }
    }

    private ScriptedConsumer consumer(long beginning, long end) {
        ScriptedConsumer consumer = new ScriptedConsumer();
        consumer.setBeginning(TP, beginning);
        consumer.setEnd(TP, end);
        return consumer;
    }

    private static void addRecord(RetainingMockConsumer consumer, long offset, String value) {
        consumer.addRecord(new ConsumerRecord<>(TOPIC, 0, offset, null, value));
    }

    private static String success(String id) {
        return "{\"resultCode\":0,\"targetTime\":\"2026-01-02 03:04:05\","
                + "\"sourceDataSourceId\":\"DS" + id + "\",\"targetDataSourceId\":\"TD" + id + "\"}";
    }

    private final class Fixture {

        final KafkaStatsConfigLoader loader = mock(KafkaStatsConfigLoader.class);
        final KafkaStatsTopicResolver resolver = mock(KafkaStatsTopicResolver.class);
        final ScriptedFactory factory = new ScriptedFactory();
        final RecordingCommitter committer = new RecordingCommitter();
        final RecordingSleeper sleeper = new RecordingSleeper();
        final SteppingMonotonicClock monotonicClock = new SteppingMonotonicClock();
        final KafkaStatsConsumerStartup startup;

        Fixture(KafkaConnectionProperties connection) {
            when(loader.load()).thenReturn(new KafkaStatsTaskConfig(TASK, 1, 100, 60));
            when(resolver.resolveTopic()).thenReturn(TOPIC);
            KafkaStatsProperties properties = new KafkaStatsProperties();
            properties.setPollTimeoutMs(10L);
            properties.setAlarmIntervalSeconds(0L);
            properties.setRetryBackoffMs(7L);
            startup = new KafkaStatsConsumerStartup(connection,
                    new KafkaClientPropertiesBuilder(), properties, loader, resolver, factory,
                    committer, new KafkaLogMessageParser(new ObjectMapper()),
                    new KafkaBatchAggregator(), Clock.systemUTC(), monotonicClock, sleeper);
        }

        void task(KafkaStatsTaskConfig taskConfig) {
            when(loader.load()).thenReturn(taskConfig);
        }

        void configLoadFails(KafkaStatsStartupException exception) {
            when(loader.load()).thenThrow(exception);
        }

        void topicFails(KafkaStatsStartupException exception) {
            when(resolver.resolveTopic()).thenThrow(exception);
        }
    }

    @SuppressWarnings("unchecked")
    private static final class ScriptedFactory implements KafkaConsumerFactory {

        final Deque<Object> script = new ArrayDeque<>();
        final List<Map<String, Object>> configs = new CopyOnWriteArrayList<>();
        final AtomicInteger createCalls = new AtomicInteger();

        synchronized ScriptedFactory enqueue(Consumer<String, String> consumer) {
            script.addLast(consumer);
            return this;
        }

        synchronized ScriptedFactory enqueueFailure(RuntimeException failure) {
            script.addLast(failure);
            return this;
        }

        @Override
        public Consumer<String, String> create(Map<String, Object> configsMap) {
            createCalls.incrementAndGet();
            configs.add(new HashMap<>(configsMap));
            synchronized (this) {
                if (script.isEmpty()) {
                    throw new IllegalStateException("no scripted consumer remaining");
                }
                Object next = script.removeFirst();
                if (next instanceof RuntimeException) {
                    throw (RuntimeException) next;
                }
                return (Consumer<String, String>) next;
            }
        }
    }

    private static final class ScriptedConsumer extends RetainingMockConsumer {

        private RuntimeException assignFailure;
        private RuntimeException beginningFailure;
        private RuntimeException endFailure;
        private final Map<Integer, RuntimeException> beginningFailuresByCall = new HashMap<>();
        private final Map<Integer, RuntimeException> endFailuresByCall = new HashMap<>();
        private final Deque<RuntimeException> pollFailures = new ArrayDeque<>();
        private int beginningCalls;
        private int endCalls;
        private int closeCount;
        private int pollAttempts;

        synchronized void failAssign(RuntimeException failure) {
            this.assignFailure = failure;
        }

        synchronized void failBeginning(RuntimeException failure) {
            this.beginningFailure = failure;
        }

        synchronized void failBeginningOnCall(int call, RuntimeException failure) {
            this.beginningFailuresByCall.put(call, failure);
        }

        synchronized void failEnd(RuntimeException failure) {
            this.endFailure = failure;
        }

        synchronized void failEndOnCall(int call, RuntimeException failure) {
            this.endFailuresByCall.put(call, failure);
        }

        synchronized void failNextPoll(RuntimeException failure) {
            pollFailures.addLast(failure);
        }

        @Override
        public synchronized void assign(Collection<TopicPartition> partitions) {
            if (assignFailure != null) {
                throw assignFailure;
            }
            super.assign(partitions);
        }

        @Override
        public synchronized Map<TopicPartition, Long> beginningOffsets(
                Collection<TopicPartition> partitions) {
            beginningCalls++;
            RuntimeException callFailure = beginningFailuresByCall.remove(beginningCalls);
            if (callFailure != null) {
                throw callFailure;
            }
            if (beginningFailure != null) {
                throw beginningFailure;
            }
            return super.beginningOffsets(partitions);
        }

        @Override
        public synchronized Map<TopicPartition, Long> endOffsets(
                Collection<TopicPartition> partitions) {
            endCalls++;
            RuntimeException callFailure = endFailuresByCall.remove(endCalls);
            if (callFailure != null) {
                throw callFailure;
            }
            if (endFailure != null) {
                throw endFailure;
            }
            return super.endOffsets(partitions);
        }

        synchronized int beginningCalls() {
            return beginningCalls;
        }

        synchronized int endCalls() {
            return endCalls;
        }

        @Override
        public synchronized ConsumerRecords<String, String> poll(Duration timeout) {
            pollAttempts++;
            if (!pollFailures.isEmpty()) {
                throw pollFailures.removeFirst();
            }
            return super.poll(timeout);
        }

        @Override
        public synchronized void close() {
            closeCount++;
            super.close();
        }

        synchronized int closeCount() {
            return closeCount;
        }

        synchronized int pollAttempts() {
            return pollAttempts;
        }
    }

    private static final class RecordingCommitter implements KafkaStatsBatchCommitter {

        Long dbOffset;
        int reads;
        int initializes;
        int commitAttempts;
        int commits;
        RuntimeException nextCommitFailure;
        final List<long[]> committedRanges = new ArrayList<>();
        final CountDownLatch commitLatch = new CountDownLatch(1);
        final CountDownLatch readLatch = new CountDownLatch(1);

        @Override
        public synchronized Long readNextOffset(String taskCode, String topic, int partition) {
            reads++;
            readLatch.countDown();
            return dbOffset;
        }

        @Override
        public synchronized long initializeOffset(String taskCode, String topic, int partition,
                                                   long beginningOffset) {
            initializes++;
            if (dbOffset == null) {
                dbOffset = beginningOffset;
            }
            return dbOffset;
        }

        @Override
        public synchronized void commitBatch(String taskCode, String topic, int partition,
                                             long expectedOldOffset, long newOffset,
                                             KafkaBatchAggregationResult result) {
            commitAttempts++;
            if (dbOffset == null || dbOffset.longValue() != expectedOldOffset) {
                throw new IllegalStateException(
                        "expected offset " + expectedOldOffset + " but was " + dbOffset);
            }
            if (nextCommitFailure != null) {
                RuntimeException failure = nextCommitFailure;
                nextCommitFailure = null;
                throw failure;
            }
            commits++;
            committedRanges.add(new long[]{expectedOldOffset, newOffset});
            dbOffset = newOffset;
            commitLatch.countDown();
        }
    }

    private static final class SteppingMonotonicClock
            implements KafkaStatsConsumerEngine.MonotonicClock {

        private long nanos;

        @Override
        public synchronized long nanoTime() {
            nanos += 61_000_000_000L;
            return nanos;
        }
    }

    private static final class RecordingSleeper implements KafkaStatsConsumerEngine.Sleeper {

        private final List<Long> durations = new ArrayList<>();

        @Override
        public synchronized void sleep(long millis) {
            durations.add(millis);
        }

        synchronized List<Long> durationsSnapshot() {
            return new ArrayList<>(durations);
        }

        synchronized int sleepCount() {
            return durations.size();
        }
    }

    private static JaasContext parseJaas(Map<String, Object> configs) {
        Map<String, Object> parsed = new HashMap<>(configs);
        parsed.put(SaslConfigs.SASL_JAAS_CONFIG,
                new Password((String) configs.get(SaslConfigs.SASL_JAAS_CONFIG)));
        return JaasContext.loadClientContext(parsed);
    }
}
