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
import org.apache.kafka.common.config.SaslConfigs;
import org.apache.kafka.common.config.types.Password;
import org.apache.kafka.common.security.JaasContext;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.core.env.MapPropertySource;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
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

class KafkaStatsSpringContextTest {

    private static final String TASK = "LARGE_SCREEN_KAFKA_STATS";
    private static final String TOPIC = "cdc.sync.server.logs.v1";
    private static final TopicPartition TP = new TopicPartition(TOPIC, 0);
    private static final String USER_MARKER = "USER_MARKER_7a1";
    private static final String PASS_MARKER = "PASS_MARKER_9b2";
    private static final String VALID_USER = USER_MARKER + "\"\\u";
    private static final String VALID_PASS = PASS_MARKER + "\"\\p\\\"";

    private Logger startupLogger;
    private Logger engineLogger;
    private ListAppender<ILoggingEvent> appender;
    private Level originalStartupLevel;
    private Level originalEngineLevel;

    @BeforeEach
    void setUp() {
        LoggerContext loggerContext = (LoggerContext) LoggerFactory.getILoggerFactory();
        startupLogger = loggerContext.getLogger(KafkaStatsConsumerStartup.class);
        engineLogger = loggerContext.getLogger(KafkaStatsConsumerEngine.class);
        originalStartupLevel = startupLogger.getLevel();
        originalEngineLevel = engineLogger.getLevel();
        appender = new ListAppender<>();
        appender.setContext(loggerContext);
        appender.start();
        startupLogger.addAppender(appender);
        engineLogger.addAppender(appender);
        startupLogger.setLevel(Level.INFO);
        engineLogger.setLevel(Level.INFO);
    }

    @AfterEach
    void tearDown() {
        startupLogger.detachAppender(appender);
        engineLogger.detachAppender(appender);
        appender.stop();
        startupLogger.setLevel(originalStartupLevel);
        engineLogger.setLevel(originalEngineLevel);
    }

    @Test
    void connectionPropertiesIsCreatedBySpringContainer() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            Map<String, Object> properties = fullProperties();
            context.getEnvironment().getPropertySources()
                    .addFirst(new MapPropertySource("springContextTest", properties));
            context.registerBean(Environment.class, context::getEnvironment);
            context.register(KafkaConnectionProperties.class);
            context.refresh();

            KafkaConnectionProperties bean = context.getBean(KafkaConnectionProperties.class);
            assertNotNull(bean);
            assertEquals(1, context.getBeansOfType(KafkaConnectionProperties.class).size());
            assertEquals("broker:19092", bean.getBootstrapServers());
            assertEquals("SASL_PLAINTEXT", bean.getSecurityProtocol());
            assertEquals("PLAIN", bean.getSaslMechanism());
            assertEquals(VALID_USER, bean.getUsername());
            assertEquals(VALID_PASS, bean.getPassword());
        }
    }

    @Test
    void consumerStartupIsCreatedBySpringContainer() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources()
                    .addFirst(new MapPropertySource("springContextTest", new HashMap<>()));
            context.registerBean(Environment.class, context::getEnvironment);
            KafkaConnectionProperties connection = mock(KafkaConnectionProperties.class);
            when(connection.isBootstrapConfigured()).thenReturn(true);
            KafkaStatsConfigLoader loader = mock(KafkaStatsConfigLoader.class);
            when(loader.load()).thenReturn(new KafkaStatsTaskConfig(TASK, 0, 100, 60));
            KafkaStatsTopicResolver resolver = mock(KafkaStatsTopicResolver.class);
            KafkaConsumerFactory factory = mock(KafkaConsumerFactory.class);
            KafkaStatsBatchCommitter committer = mock(KafkaStatsBatchCommitter.class);
            context.registerBean(KafkaConnectionProperties.class, () -> connection);
            context.registerBean(KafkaClientPropertiesBuilder.class,
                    KafkaClientPropertiesBuilder::new);
            context.registerBean(KafkaStatsProperties.class, KafkaStatsProperties::new);
            context.registerBean(KafkaStatsConfigLoader.class, () -> loader);
            context.registerBean(KafkaStatsTopicResolver.class, () -> resolver);
            context.registerBean(KafkaConsumerFactory.class, () -> factory);
            context.registerBean(KafkaStatsBatchCommitter.class, () -> committer);
            context.registerBean(KafkaLogMessageParser.class,
                    () -> new KafkaLogMessageParser(new ObjectMapper()));
            context.registerBean(KafkaBatchAggregator.class, KafkaBatchAggregator::new);
            context.registerBean(Clock.class, Clock::systemUTC);
            context.registerBean(KafkaStatsConsumerEngine.MonotonicClock.class,
                    () -> (KafkaStatsConsumerEngine.MonotonicClock) System::nanoTime);
            context.register(KafkaStatsConsumerStartup.class);
            context.refresh();

            KafkaStatsConsumerStartup bean =
                    context.getBean(KafkaStatsConsumerStartup.class);
            assertNotNull(bean);
            assertEquals(1, context.getBeansOfType(KafkaStatsConsumerStartup.class).size());
            assertTrue(context.getBeansOfType(KafkaStatsConsumerEngine.Sleeper.class).isEmpty());

            publishReadyEvent(context);
            verify(loader, times(1)).load();
            verify(resolver, never()).resolveTopic();
            assertNull(bean.getEngine());
            assertNull(bean.getWorker());
        }
    }

    @Test
    void bothComponentsAreAssembledTogetherBySpringContainer() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(
                    new MapPropertySource("springContextTest", new HashMap<>()));
            context.registerBean(Environment.class, context::getEnvironment);
            context.registerBean(KafkaClientPropertiesBuilder.class,
                    KafkaClientPropertiesBuilder::new);
            context.registerBean(KafkaStatsProperties.class, KafkaStatsProperties::new);
            context.registerBean(KafkaStatsConfigLoader.class,
                    () -> mock(KafkaStatsConfigLoader.class));
            context.registerBean(KafkaStatsTopicResolver.class,
                    () -> mock(KafkaStatsTopicResolver.class));
            context.registerBean(KafkaConsumerFactory.class, () -> mock(KafkaConsumerFactory.class));
            context.registerBean(KafkaStatsBatchCommitter.class,
                    () -> mock(KafkaStatsBatchCommitter.class));
            context.registerBean(KafkaLogMessageParser.class,
                    () -> new KafkaLogMessageParser(new ObjectMapper()));
            context.registerBean(KafkaBatchAggregator.class, KafkaBatchAggregator::new);
            context.registerBean(Clock.class, Clock::systemUTC);
            context.registerBean(KafkaStatsConsumerEngine.MonotonicClock.class,
                    () -> (KafkaStatsConsumerEngine.MonotonicClock) System::nanoTime);
            context.register(KafkaConnectionProperties.class);
            context.register(KafkaStatsConsumerStartup.class);
            context.refresh();

            assertNotNull(context.getBean(KafkaConnectionProperties.class));
            assertNotNull(context.getBean(KafkaStatsConsumerStartup.class));
        }
    }

    @Test
    void blankBrokerPausesAfterReadyEventWithoutCreatingConsumer() {
        MappingFixture fixture = new MappingFixture(blankBrokerProperties());
        try (AnnotationConfigApplicationContext context = fixture.context()) {
            KafkaStatsConsumerStartup startup =
                    context.getBean(KafkaStatsConsumerStartup.class);
            publishReadyEvent(context);

            assertNull(startup.getEngine());
            assertNull(startup.getWorker());
            assertEquals(0, fixture.factory.createCalls.get());
            assertEquals(0, fixture.committer.reads);
            assertEquals(0, fixture.committer.initializes);
            assertEquals(0, fixture.committer.commits);
            verify(fixture.loader, never()).load();
            verify(fixture.resolver, never()).resolveTopic();
            String logs = joined(logs());
            assertTrue(logs.contains("cdc.kafka.bootstrap-servers"), logs);
            assertTrue(logs.contains("暂停"), logs);
        }
    }

    @Test
    void missingAuthParametersPauseAfterReadyEventWithoutCreatingConsumer() {
        Object[][] cases = {
                {"", "SYNTH_PASS_MARKER_9x", "cdc.kafka.username"},
                {"SYNTH_USER_MARKER_7y", "", "cdc.kafka.password"}
        };
        for (Object[] item : cases) {
            clearLogs();
            Map<String, Object> props = new HashMap<>();
            props.put("cdc.kafka.bootstrap-servers", "broker:19092");
            props.put("cdc.kafka.security-protocol", "SASL_PLAINTEXT");
            props.put("cdc.kafka.sasl-mechanism", "PLAIN");
            props.put("cdc.kafka.username", item[0]);
            props.put("cdc.kafka.password", item[1]);
            MappingFixture fixture = new MappingFixture(props);
            try (AnnotationConfigApplicationContext context = fixture.context()) {
                KafkaStatsConsumerStartup startup =
                        context.getBean(KafkaStatsConsumerStartup.class);
                publishReadyEvent(context);

                assertNull(startup.getEngine());
                assertNull(startup.getWorker());
                assertEquals(0, fixture.factory.createCalls.get());
                assertEquals(0, fixture.committer.reads);
                assertEquals(0, fixture.committer.initializes);
                assertEquals(0, fixture.committer.commits);
                verify(fixture.loader, times(1)).load();
                verify(fixture.resolver, never()).resolveTopic();
                String logs = joined(logs());
                assertTrue(logs.contains((String) item[2]), logs);
                assertTrue(logs.contains("暂停"), logs);
                assertFalse(logs.contains("SYNTH_PASS_MARKER_9x"), logs);
                assertFalse(logs.contains("SYNTH_USER_MARKER_7y"), logs);
                assertFalse(logs.contains("PlainLoginModule"), logs);
                assertFalse(logs.contains("sasl.jaas.config"), logs);
            }
        }
    }

    @Test
    void disabledTaskSkipsConsumerAfterReadyEvent() {
        Map<String, Object> props = fullProperties();
        MappingFixture fixture = new MappingFixture(props);
        fixture.task(new KafkaStatsTaskConfig(TASK, 0, 100, 60));
        try (AnnotationConfigApplicationContext context = fixture.context()) {
            KafkaStatsConsumerStartup startup =
                    context.getBean(KafkaStatsConsumerStartup.class);
            publishReadyEvent(context);

            assertNull(startup.getEngine());
            assertNull(startup.getWorker());
            assertEquals(0, fixture.factory.createCalls.get());
            assertEquals(0, fixture.committer.reads);
            assertEquals(0, fixture.committer.initializes);
            assertEquals(0, fixture.committer.commits);
            verify(fixture.loader, times(1)).load();
            verify(fixture.resolver, never()).resolveTopic();
            String logs = joined(logs());
            assertTrue(logs.contains("已停用"), logs);
            assertNoSensitive(logs);
        }
    }

    @Test
    void fullSimulatedConfigurationAssemblesAndConsumesThroughFactoryMock() throws Exception {
        MappingFixture fixture = new MappingFixture(fullProperties());
        fixture.task(new KafkaStatsTaskConfig(TASK, 1, 100, 60));
        CloseTrackingConsumer consumer = consumer(0L, 1L);
        addRecord(consumer, 0L, success("1"));
        fixture.factory.enqueue(consumer);
        try (AnnotationConfigApplicationContext context = fixture.context()) {
            KafkaStatsConsumerStartup startup =
                    context.getBean(KafkaStatsConsumerStartup.class);
            publishReadyEvent(context);

            assertTrue(fixture.committer.commitLatch.await(3, TimeUnit.SECONDS));
            assertEquals(1, fixture.factory.createCalls.get());
            assertEquals(1, fixture.committer.commits);
            assertEquals(1L, fixture.committer.dbOffset.longValue());
            verify(fixture.loader, times(1)).load();
            verify(fixture.resolver, times(1)).resolveTopic();

            Map<String, Object> configs = fixture.factory.configs.get(0);
            assertEquals("broker:19092",
                    configs.get(CommonClientConfigs.BOOTSTRAP_SERVERS_CONFIG));
            assertEquals("SASL_PLAINTEXT",
                    configs.get(CommonClientConfigs.SECURITY_PROTOCOL_CONFIG));
            assertEquals("PLAIN", configs.get(SaslConfigs.SASL_MECHANISM));
            assertEquals("cdc-config-large-screen-stats",
                    configs.get(ConsumerConfig.CLIENT_ID_CONFIG));
            assertEquals(Boolean.FALSE,
                    configs.get(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG));
            assertEquals("none", configs.get(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG));
            assertEquals(StringDeserializer.class.getName(),
                    configs.get(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG));
            assertEquals(StringDeserializer.class.getName(),
                    configs.get(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG));
            assertEquals(100, ((Number) configs.get(
                    ConsumerConfig.MAX_POLL_RECORDS_CONFIG)).intValue());

            JaasContext jaas = parseJaas(configs);
            assertEquals(1, jaas.configurationEntries().size());
            Map<String, ?> options = jaas.configurationEntries().get(0).getOptions();
            assertEquals(VALID_USER, options.get("username"));
            assertEquals(VALID_PASS, options.get("password"));

            String logs = joined(logs());
            assertTrue(logs.contains("大屏 Kafka 消费线程已启动"), logs);
            assertTrue(logs.contains("flushIntervalSeconds=60"), logs);
            assertTrue(logs.contains("Kafka 认证及分区边界读取成功"), logs);
            assertTrue(logs.contains("Kafka 消费位点就绪"), logs);
            assertNoSensitive(logs);
            assertNotNull(startup.getEngine());
        }
    }

    @Test
    void closingSpringContextRunsDestroyCallbackAndReleasesConsumer() throws Exception {
        MappingFixture fixture = new MappingFixture(fullProperties());
        fixture.task(new KafkaStatsTaskConfig(TASK, 1, 100, 60));
        CloseTrackingConsumer consumer = consumer(0L, 0L);
        fixture.factory.enqueue(consumer);
        AnnotationConfigApplicationContext context = fixture.context();
        KafkaStatsConsumerStartup startup =
                context.getBean(KafkaStatsConsumerStartup.class);
        try {
            publishReadyEvent(context);
            awaitCondition(() -> startup.getWorker() != null
                    && startup.getEngine() != null
                    && fixture.committer.reads >= 1, "consumer worker startup");
            Thread worker = startup.getWorker();
            assertTrue(worker.isAlive());
            assertNotNull(startup.getEngine());
            assertEquals(0, fixture.committer.commits);

            context.close();

            worker.join(3000L);
            assertFalse(worker.isAlive(), "worker thread should stop after context close");
            assertTrue(consumer.closeCount() >= 1, "mock consumer should be closed");
            assertEquals(KafkaStatsConsumerEngine.State.CLOSED,
                    startup.getEngine().getState());
            String logs = joined(logs());
            assertTrue(logs.contains("Kafka 消费位点就绪"), logs);
            assertNoSensitive(logs);
            assertNoAliveWorkerThread();
        } finally {
            context.close();
        }
    }

    private Map<String, Object> fullProperties() {
        Map<String, Object> props = new HashMap<>();
        props.put("cdc.kafka.bootstrap-servers", "broker:19092");
        props.put("cdc.kafka.security-protocol", "SASL_PLAINTEXT");
        props.put("cdc.kafka.sasl-mechanism", "PLAIN");
        props.put("cdc.kafka.username", VALID_USER);
        props.put("cdc.kafka.password", VALID_PASS);
        return props;
    }

    private Map<String, Object> blankBrokerProperties() {
        Map<String, Object> props = new HashMap<>();
        props.put("cdc.kafka.bootstrap-servers", "");
        return props;
    }

    private static void publishReadyEvent(AnnotationConfigApplicationContext context) {
        context.publishEvent(new ApplicationReadyEvent(
                mock(SpringApplication.class), new String[0], context));
    }

    private AnnotationConfigApplicationContext createContext(
            Map<String, Object> props,
            KafkaStatsConfigLoader loader,
            KafkaStatsTopicResolver resolver,
            KafkaConsumerFactory factory,
            KafkaStatsBatchCommitter committer) {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.getEnvironment().getPropertySources().addFirst(
                new MapPropertySource("springContextTest", new HashMap<>(props)));
        context.registerBean(Environment.class, context::getEnvironment);
        context.register(KafkaConnectionProperties.class);
        context.registerBean(KafkaClientPropertiesBuilder.class,
                KafkaClientPropertiesBuilder::new);
        context.registerBean(KafkaStatsProperties.class, KafkaStatsProperties::new);
        context.registerBean(KafkaStatsConfigLoader.class, () -> loader);
        context.registerBean(KafkaStatsTopicResolver.class, () -> resolver);
        context.registerBean(KafkaConsumerFactory.class, () -> factory);
        context.registerBean(KafkaStatsBatchCommitter.class, () -> committer);
        context.registerBean(KafkaLogMessageParser.class,
                () -> new KafkaLogMessageParser(new ObjectMapper()));
        context.registerBean(KafkaBatchAggregator.class, KafkaBatchAggregator::new);
        context.registerBean(Clock.class, Clock::systemUTC);
        context.registerBean(KafkaStatsConsumerEngine.MonotonicClock.class,
                () -> (KafkaStatsConsumerEngine.MonotonicClock) new SteppingMonotonicClock());
        context.register(KafkaStatsConsumerStartup.class);
        context.refresh();
        return context;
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

    private static void assertNoSensitive(String logs) {
        assertFalse(logs.contains(USER_MARKER), logs);
        assertFalse(logs.contains(PASS_MARKER), logs);
        assertFalse(logs.contains("PlainLoginModule"), logs);
        assertFalse(logs.contains("sasl.jaas.config"), logs);
    }

    private static void assertNoAliveWorkerThread() {
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if ("large-screen-kafka-stats".equals(thread.getName())) {
                assertFalse(thread.isAlive(), "residual worker thread: " + thread);
            }
        }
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

    private static CloseTrackingConsumer consumer(long beginning, long end) {
        CloseTrackingConsumer consumer = new CloseTrackingConsumer();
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

    private static JaasContext parseJaas(Map<String, Object> configs) {
        Map<String, Object> parsed = new HashMap<>(configs);
        parsed.put(SaslConfigs.SASL_JAAS_CONFIG,
                new Password((String) configs.get(SaslConfigs.SASL_JAAS_CONFIG)));
        return JaasContext.loadClientContext(parsed);
    }

    private final class MappingFixture {

        final KafkaStatsConfigLoader loader = mock(KafkaStatsConfigLoader.class);
        final KafkaStatsTopicResolver resolver = mock(KafkaStatsTopicResolver.class);
        final ScriptedFactory factory = new ScriptedFactory();
        final RecordingCommitter committer = new RecordingCommitter();
        private final Map<String, Object> props;

        MappingFixture(Map<String, Object> props) {
            this.props = props;
            when(loader.load()).thenReturn(new KafkaStatsTaskConfig(TASK, 1, 100, 60));
            when(resolver.resolveTopic()).thenReturn(TOPIC);
        }

        void task(KafkaStatsTaskConfig taskConfig) {
            when(loader.load()).thenReturn(taskConfig);
        }

        AnnotationConfigApplicationContext context() {
            return createContext(props, loader, resolver, factory, committer);
        }
    }

    @SuppressWarnings("unchecked")
    private static final class ScriptedFactory implements KafkaConsumerFactory {

        final Deque<Consumer<String, String>> script = new ArrayDeque<>();
        final List<Map<String, Object>> configs = new CopyOnWriteArrayList<>();
        final AtomicInteger createCalls = new AtomicInteger();

        synchronized ScriptedFactory enqueue(Consumer<String, String> consumer) {
            script.addLast(consumer);
            return this;
        }

        @Override
        public synchronized Consumer<String, String> create(Map<String, Object> configsMap) {
            createCalls.incrementAndGet();
            configs.add(new HashMap<>(configsMap));
            if (script.isEmpty()) {
                throw new IllegalStateException("no scripted consumer remaining");
            }
            return script.removeFirst();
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

    private static final class CloseTrackingConsumer extends RetainingMockConsumer {

        private final AtomicInteger closeCount = new AtomicInteger();

        @Override
        public synchronized void close() {
            closeCount.incrementAndGet();
            super.close();
        }

        int closeCount() {
            return closeCount.get();
        }
    }

    private static final class RecordingCommitter implements KafkaStatsBatchCommitter {

        Long dbOffset;
        int reads;
        int initializes;
        int commits;
        final CountDownLatch commitLatch = new CountDownLatch(1);

        @Override
        public synchronized Long readNextOffset(String taskCode, String topic, int partition) {
            reads++;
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
            if (dbOffset == null || dbOffset.longValue() != expectedOldOffset) {
                throw new IllegalStateException(
                        "expected offset " + expectedOldOffset + " but was " + dbOffset);
            }
            commits++;
            dbOffset = newOffset;
            commitLatch.countDown();
        }
    }
}
