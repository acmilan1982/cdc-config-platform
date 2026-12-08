package com.bsoft.cdcconfig.largescreen.stats.kafka.consumer;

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
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;

import javax.annotation.PreDestroy;
import java.time.Clock;

/**
 * 应用就绪后启动单实例大屏 Kafka 消费线程。
 * 配置缺失或异常时只记录具体原因并暂停消费，不阻塞应用启动。
 */
@Component
public class KafkaStatsConsumerStartup implements ApplicationListener<ApplicationReadyEvent> {

    private static final Logger log = LoggerFactory.getLogger(KafkaStatsConsumerStartup.class);

    private final KafkaStatsProperties properties;
    private final KafkaStatsConfigLoader configLoader;
    private final KafkaStatsTopicResolver topicResolver;
    private final KafkaConsumerFactory consumerFactory;
    private final KafkaStatsBatchCommitter committer;
    private final KafkaLogMessageParser parser;
    private final KafkaBatchAggregator aggregator;
    private final Clock clock;

    private volatile KafkaStatsConsumerEngine engine;
    private volatile Thread worker;
    private volatile boolean stopRequested;

    public KafkaStatsConsumerStartup(KafkaStatsProperties properties,
                                     KafkaStatsConfigLoader configLoader,
                                     KafkaStatsTopicResolver topicResolver,
                                     KafkaConsumerFactory consumerFactory,
                                     KafkaStatsBatchCommitter committer,
                                     KafkaLogMessageParser parser,
                                     KafkaBatchAggregator aggregator,
                                     Clock clock) {
        this.properties = properties;
        this.configLoader = configLoader;
        this.topicResolver = topicResolver;
        this.consumerFactory = consumerFactory;
        this.committer = committer;
        this.parser = parser;
        this.aggregator = aggregator;
        this.clock = clock;
    }

    @Override
    public void onApplicationEvent(ApplicationReadyEvent event) {
        try {
            startIfConfigured();
        } catch (Exception e) {
            log.warn("大屏 Kafka 消费未启动，原因：{}", e.toString());
        }
    }

    private void startIfConfigured() {
        if (!properties.isBootstrapConfigured()) {
            log.warn("未配置 cdc.large-screen.kafka.bootstrap-servers，暂停大屏 Kafka 消费，不连接任何默认 broker");
            return;
        }

        KafkaStatsTaskConfig taskConfig;
        String topic;
        try {
            taskConfig = configLoader.load();
            topic = topicResolver.resolveTopic();
        } catch (KafkaStatsStartupException e) {
            log.warn("大屏 Kafka 消费未启动，原因：{}", e.getMessage());
            return;
        }

        if (!taskConfig.isEnabled()) {
            log.info("大屏 Kafka 统计任务 {} 已停用，不启动消费", taskConfig.getTaskCode());
            return;
        }

        KafkaStatsConsumerEngine created = new KafkaStatsConsumerEngine(
                taskConfig.getTaskCode(), topic, taskConfig.getBatchSize(), properties,
                consumerFactory, committer, parser, aggregator, clock);
        this.engine = created;
        this.stopRequested = false;

        Thread thread = new Thread(() -> runLoop(created), "large-screen-kafka-stats");
        thread.setDaemon(true);
        this.worker = thread;
        thread.start();
        log.info("大屏 Kafka 消费已启动：task={} topic={} partition={} batchSize={}",
                taskConfig.getTaskCode(), topic, KafkaStatsConsumerEngine.PARTITION,
                taskConfig.getBatchSize());
    }

    private void runLoop(KafkaStatsConsumerEngine target) {
        while (!stopRequested && !Thread.currentThread().isInterrupted()) {
            try {
                target.processOnce();
            } catch (RuntimeException e) {
                if (stopRequested || Thread.currentThread().isInterrupted()) {
                    return;
                }
                log.error("大屏 Kafka 消费处理失败，退避 {}ms 后重试：{}",
                        properties.getRetryBackoffMs(), e.toString());
                if (!sleepBackoff()) {
                    return;
                }
            } catch (Throwable e) {
                log.error("大屏 Kafka 消费线程异常终止", e);
                return;
            }
        }
    }

    private boolean sleepBackoff() {
        try {
            Thread.sleep(properties.getRetryBackoffMs());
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
}
