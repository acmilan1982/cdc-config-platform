package com.bsoft.cdcconfig.largescreen.stats.kafka.consumer;

import com.bsoft.cdcconfig.common.kafka.KafkaClientConfigurationException;
import com.bsoft.cdcconfig.common.kafka.KafkaClientPropertiesBuilder;
import com.bsoft.cdcconfig.common.kafka.KafkaConnectionProperties;
import com.bsoft.cdcconfig.largescreen.stats.kafka.algorithm.KafkaBatchAggregator;
import com.bsoft.cdcconfig.largescreen.stats.kafka.config.KafkaStatsConfigLoader;
import com.bsoft.cdcconfig.largescreen.stats.kafka.config.KafkaStatsProperties;
import com.bsoft.cdcconfig.largescreen.stats.kafka.config.KafkaStatsStartupException;
import com.bsoft.cdcconfig.largescreen.stats.kafka.config.KafkaStatsTaskConfig;
import com.bsoft.cdcconfig.largescreen.stats.kafka.config.KafkaStatsTopicResolver;
import com.bsoft.cdcconfig.largescreen.stats.kafka.message.KafkaLogMessageParser;
import com.bsoft.cdcconfig.largescreen.stats.kafka.progress.KafkaStatsBatchCommitter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;

import javax.annotation.PreDestroy;
import java.time.Clock;
import java.util.Map;

/**
 * 应用就绪后启动单实例大屏 Kafka 消费线程。
 * 地址为空、配置错误、认证失败或 Topic 授权失败时只记录安全原因并暂停消费，不阻塞应用启动。
 * 关闭时停止循环并释放消费者，不增加任何强制提交逻辑。
 */
@Component
public class KafkaStatsConsumerStartup implements ApplicationListener<ApplicationReadyEvent> {

    private static final Logger log = LoggerFactory.getLogger(KafkaStatsConsumerStartup.class);

    private final KafkaConnectionProperties connectionProperties;
    private final KafkaClientPropertiesBuilder clientPropertiesBuilder;
    private final KafkaStatsProperties properties;
    private final KafkaStatsConfigLoader configLoader;
    private final KafkaStatsTopicResolver topicResolver;
    private final KafkaConsumerFactory consumerFactory;
    private final KafkaStatsBatchCommitter committer;
    private final KafkaLogMessageParser parser;
    private final KafkaBatchAggregator aggregator;
    private final Clock clock;
    private final KafkaStatsConsumerEngine.MonotonicClock monotonicClock;
    private final KafkaStatsConsumerEngine.Sleeper backoffSleeper;

    private volatile KafkaStatsConsumerEngine engine;
    private volatile Thread worker;
    private volatile boolean stopRequested;

    @Autowired
    public KafkaStatsConsumerStartup(KafkaConnectionProperties connectionProperties,
                                     KafkaClientPropertiesBuilder clientPropertiesBuilder,
                                     KafkaStatsProperties properties,
                                     KafkaStatsConfigLoader configLoader,
                                     KafkaStatsTopicResolver topicResolver,
                                     KafkaConsumerFactory consumerFactory,
                                     KafkaStatsBatchCommitter committer,
                                     KafkaLogMessageParser parser,
                                     KafkaBatchAggregator aggregator,
                                     Clock clock,
                                     KafkaStatsConsumerEngine.MonotonicClock monotonicClock) {
        this(connectionProperties, clientPropertiesBuilder, properties, configLoader,
                topicResolver, consumerFactory, committer, parser, aggregator, clock,
                monotonicClock, Thread::sleep);
    }

    KafkaStatsConsumerStartup(KafkaConnectionProperties connectionProperties,
                              KafkaClientPropertiesBuilder clientPropertiesBuilder,
                              KafkaStatsProperties properties,
                              KafkaStatsConfigLoader configLoader,
                              KafkaStatsTopicResolver topicResolver,
                              KafkaConsumerFactory consumerFactory,
                              KafkaStatsBatchCommitter committer,
                              KafkaLogMessageParser parser,
                              KafkaBatchAggregator aggregator,
                              Clock clock,
                              KafkaStatsConsumerEngine.MonotonicClock monotonicClock,
                              KafkaStatsConsumerEngine.Sleeper backoffSleeper) {
        this.connectionProperties = connectionProperties;
        this.clientPropertiesBuilder = clientPropertiesBuilder;
        this.properties = properties;
        this.configLoader = configLoader;
        this.topicResolver = topicResolver;
        this.consumerFactory = consumerFactory;
        this.committer = committer;
        this.parser = parser;
        this.aggregator = aggregator;
        this.clock = clock;
        this.monotonicClock = monotonicClock;
        this.backoffSleeper = backoffSleeper;
    }

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        try {
            startIfConfigured();
        } catch (RuntimeException e) {
            log.warn("大屏 Kafka 消费未启动，异常类型：{}", e.getClass().getSimpleName());
        }
    }

    void startIfConfigured() {
        if (!connectionProperties.isBootstrapConfigured()) {
            log.warn("未配置 cdc.kafka.bootstrap-servers，暂停大屏 Kafka 消费，不连接任何默认 broker");
            return;
        }

        KafkaStatsTaskConfig taskConfig;
        try {
            taskConfig = configLoader.load();
        } catch (KafkaStatsStartupException e) {
            log.warn("大屏 Kafka 消费未启动，原因：{}", e.getMessage());
            return;
        } catch (RuntimeException e) {
            log.warn("大屏 Kafka 消费未启动，读取任务配置异常类型：{}", e.getClass().getSimpleName());
            return;
        }

        if (!taskConfig.isEnabled()) {
            log.info("大屏 Kafka 统计任务 {} 已停用，不启动消费", taskConfig.getTaskCode());
            return;
        }

        Map<String, Object> clientProperties;
        try {
            clientProperties = clientPropertiesBuilder.build(connectionProperties);
        } catch (KafkaClientConfigurationException e) {
            log.warn("大屏 Kafka 消费已暂停：{}", e.getMessage());
            return;
        }

        String topic;
        try {
            topic = topicResolver.resolveTopic();
        } catch (KafkaStatsStartupException e) {
            log.warn("大屏 Kafka 消费未启动，原因：{}", e.getMessage());
            return;
        } catch (RuntimeException e) {
            log.warn("大屏 Kafka 消费未启动，解析日志 Topic 异常类型：{}",
                    e.getClass().getSimpleName());
            return;
        }

        KafkaStatsConsumerEngine created;
        try {
            created = new KafkaStatsConsumerEngine(taskConfig.getTaskCode(), topic,
                    taskConfig.getBatchSize(), taskConfig.getFlushIntervalSeconds(),
                    clientProperties, properties, consumerFactory, committer, parser, aggregator,
                    clock, monotonicClock);
        } catch (KafkaClientConfigurationException e) {
            log.warn("大屏 Kafka 消费已暂停：{}", e.getMessage());
            return;
        }
        this.engine = created;
        this.stopRequested = false;

        Thread thread = new Thread(() -> runLoop(created, topic), "large-screen-kafka-stats");
        thread.setDaemon(true);
        this.worker = thread;
        thread.start();
        log.info("大屏 Kafka 消费线程已启动：task={} enabled={} topic={} partition={} "
                        + "batchSize={} flushIntervalSeconds={}",
                taskConfig.getTaskCode(), taskConfig.getEnabled(), topic,
                KafkaStatsConsumerEngine.PARTITION, taskConfig.getBatchSize(),
                taskConfig.getFlushIntervalSeconds());
    }

    private void runLoop(KafkaStatsConsumerEngine target, String topic) {
        try {
            target.startTiming();
            while (!stopRequested && !Thread.currentThread().isInterrupted()) {
                try {
                    target.processOnce();
                } catch (RuntimeException e) {
                    if (stopRequested || Thread.currentThread().isInterrupted()) {
                        return;
                    }
                    KafkaConsumerFailureClassifier.Category category =
                            KafkaConsumerFailureClassifier.classify(e);
                    switch (category) {
                        case CONFIGURATION:
                            log.warn("大屏 Kafka 消费因客户端配置错误暂停，请检查 cdc.kafka 的 "
                                            + "bootstrap-servers、security-protocol、sasl-mechanism、"
                                            + "username、password 字段后修正并重启（异常类型：{}）",
                                    e.getClass().getSimpleName());
                            return;
                        case AUTHENTICATION:
                            log.warn("大屏 Kafka 认证失败，已暂停消费，请核对用户名、密码和 SASL 机制后"
                                            + "修正配置并重启（topic={}，异常类型：{}）",
                                    topic, e.getClass().getSimpleName());
                            return;
                        case AUTHORIZATION:
                            log.warn("大屏 Kafka Topic 访问被拒绝，已暂停消费，请核对 Topic 权限后重启"
                                            + "（topic={} partition={}，异常类型：{}）",
                                    topic, KafkaStatsConsumerEngine.PARTITION,
                                    e.getClass().getSimpleName());
                            return;
                        default:
                            log.error("大屏 Kafka 消费临时失败，退避 {}ms 后重试（异常类型：{}）",
                                    properties.getRetryBackoffMs(), e.getClass().getSimpleName());
                            if (!sleepBackoff()) {
                                return;
                            }
                    }
                } catch (Throwable e) {
                    log.error("大屏 Kafka 消费线程异常终止，异常类型：{}",
                            e.getClass().getSimpleName());
                    return;
                }
            }
        } finally {
            target.close();
        }
    }

    private boolean sleepBackoff() {
        try {
            backoffSleeper.sleep(properties.getRetryBackoffMs());
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    @PreDestroy
    public void shutdown() {
        stopRequested = true;
        Thread thread = worker;
        if (thread != null) {
            thread.interrupt();
            try {
                thread.join(5000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        KafkaStatsConsumerEngine target = engine;
        if (target != null) {
            target.close();
        }
    }

    KafkaStatsConsumerEngine getEngine() { return engine; }

    Thread getWorker() { return worker; }
}
