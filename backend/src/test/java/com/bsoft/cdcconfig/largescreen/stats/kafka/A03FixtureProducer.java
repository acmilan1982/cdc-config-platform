package com.bsoft.cdcconfig.largescreen.stats.kafka;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.DescribeClusterResult;
import org.apache.kafka.clients.admin.DescribeTopicsResult;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.clients.producer.KafkaProducer;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.TopicPartitionInfo;
import org.apache.kafka.common.errors.UnknownTopicOrPartitionException;
import org.apache.kafka.common.serialization.StringSerializer;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * 测试侧真实 KafkaProducer：SASL 配置仅来自受限文件，acks=all、
 * max.in.flight.requests.per.connection=1、enable.idempotence=true、每次同步 send().get()；
 * 发送前校验集群、Topic 白名单、单分区与单副本；返回完整发送回执。
 * 不打印、不落盘任何口令或 JAAS。
 */
public class A03FixtureProducer implements AutoCloseable {

    private static final long CLUSTER_TIMEOUT_SECONDS = 15L;
    private static final long TOPIC_TIMEOUT_SECONDS = 15L;
    private static final long SEND_TIMEOUT_SECONDS = 30L;
    private static final long CLOSE_TIMEOUT_SECONDS = 5L;

    public static final class Receipt {
        private final A03TestMessages.Message message;
        private final String topic;
        private final int partition;
        private final long offset;
        private final long timestamp;

        private Receipt(A03TestMessages.Message message,
                        String topic,
                        int partition,
                        long offset,
                        long timestamp) {
            this.message = message;
            this.topic = topic;
            this.partition = partition;
            this.offset = offset;
            this.timestamp = timestamp;
        }

        public A03TestMessages.Message getMessage() { return message; }

        public String getTopic() { return topic; }

        public int getPartition() { return partition; }

        public long getOffset() { return offset; }

        public long getTimestamp() { return timestamp; }

        @Override
        public String toString() {
            return "Receipt{topic='" + topic + "', partition=" + partition
                    + ", offset=" + offset + ", timestamp=" + timestamp
                    + ", businessOffset=" + message.getBusinessOffset() + "}";
        }
    }

    private final KafkaProducer<String, String> producer;
    private final Map<String, Object> adminProperties;
    private boolean clusterVerified;
    private String verifiedClusterId;
    private final List<Receipt> receipts = new ArrayList<>();
    private Admin adminClient;
    private final A03KafkaTopicOwnership ownership;
    private boolean closed;

    public A03FixtureProducer(A03ExternalConfigLoader.KafkaClientConfig kafkaConfig, String runTag,
                              A03KafkaTopicOwnership ownership) {
        if (kafkaConfig == null) {
            throw new IllegalArgumentException("kafkaConfig is null");
        }
        if (runTag == null || runTag.trim().isEmpty()) {
            throw new IllegalArgumentException("runTag is blank");
        }
        if (ownership == null) {
            throw new IllegalArgumentException("ownership is null");
        }
        String tag = runTag.trim();
        for (int i = 0; i < tag.length(); i++) {
            char c = tag.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '-' || c == '_')) {
                throw new IllegalArgumentException("runTag contains unsupported character");
            }
        }
        Map<String, Object> base = kafkaConfig.copyClientProperties();
        validateBaseProperties(base, kafkaConfig);

        Map<String, Object> producerProps = new HashMap<>(base);
        producerProps.put(ProducerConfig.CLIENT_ID_CONFIG, "A03TR01-producer-" + tag);
        producerProps.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        producerProps.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class.getName());
        producerProps.put(ProducerConfig.ACKS_CONFIG, "all");
        producerProps.put(ProducerConfig.MAX_IN_FLIGHT_REQUESTS_PER_CONNECTION, 1);
        producerProps.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true);
        this.producer = new KafkaProducer<>(producerProps);

        Map<String, Object> adminProps = new HashMap<>(base);
        adminProps.put(AdminClientConfig.CLIENT_ID_CONFIG, "A03TR01-producer-admin-" + tag);
        this.adminProperties = Collections.unmodifiableMap(adminProps);
        this.ownership = ownership;
    }

    /**
     * 离线测试注入入口：仅模拟管理客户端与归属凭证校验，不连接真实 Kafka、不创建生产者。
     */
    A03FixtureProducer(Admin adminClient, A03KafkaTopicOwnership ownership) {
        if (adminClient == null) {
            throw new IllegalArgumentException("adminClient is null");
        }
        if (ownership == null) {
            throw new IllegalArgumentException("ownership is null");
        }
        this.producer = null;
        this.adminProperties = Collections.emptyMap();
        this.adminClient = adminClient;
        this.ownership = ownership;
    }

    private static void validateBaseProperties(Map<String, Object> properties,
                                               A03ExternalConfigLoader.KafkaClientConfig config) {
        if (properties.containsKey("group.id")) {
            throw new IllegalStateException("Producer/admin properties must not contain group.id");
        }
        Object bootstrap = properties.get("bootstrap.servers");
        if (!(bootstrap instanceof String)
                || !A03TestMessages.APPROVED_BOOTSTRAP.equals(((String) bootstrap).trim())) {
            throw new IllegalStateException("Producer bootstrap.servers mismatch");
        }
        if (!"SASL_PLAINTEXT".equals(properties.get("security.protocol"))) {
            throw new IllegalStateException("Producer security.protocol mismatch");
        }
        if (!"PLAIN".equals(properties.get("sasl.mechanism"))) {
            throw new IllegalStateException("Producer sasl.mechanism mismatch");
        }
        Object jaas = properties.get("sasl.jaas.config");
        if (!(jaas instanceof String) || !((String) jaas)
                .startsWith("org.apache.kafka.common.security.plain.PlainLoginModule")) {
            throw new IllegalStateException("Producer JAAS config has unexpected format");
        }
        if (!A03TestMessages.APPROVED_BOOTSTRAP.equals(config.getBootstrapServers())) {
            throw new IllegalStateException("Kafka config bootstrap mismatch");
        }
    }

    private synchronized Admin admin() {
        if (closed) {
            throw new IllegalStateException("FixtureProducer is closed");
        }
        if (adminClient == null) {
            adminClient = AdminClient.create(adminProperties);
        }
        return adminClient;
    }

    public void verifyTopicReady(String topic) {
        if (!A03TestMessages.isApprovedTopic(topic)) {
            throw new IllegalArgumentException("Topic is not in approved whitelist: " + topic);
        }
        Admin client = admin();
        String clusterId = verifyCluster(client);
        DescribeTopicsResult described = client.describeTopics(Collections.singletonList(topic));
        TopicDescription description;
        try {
            description = described.topicNameValues().get(topic)
                    .get(TOPIC_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while describing topic " + topic);
        } catch (TimeoutException e) {
            throw new IllegalStateException("Timed out describing topic " + topic);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof UnknownTopicOrPartitionException) {
                throw new IllegalStateException("Approved topic does not exist: " + topic);
            }
            throw new IllegalStateException("Failed to describe topic " + topic + ": "
                    + (cause == null ? "unknown" : cause.getClass().getSimpleName()));
        }
        if (description == null) {
            throw new IllegalStateException("Topic description is null for " + topic);
        }
        List<TopicPartitionInfo> partitions = description.partitions();
        if (partitions == null || partitions.size() != 1) {
            throw new IllegalStateException("Approved topic must have exactly 1 partition: "
                    + topic + ", actual=" + (partitions == null ? 0 : partitions.size()));
        }
        TopicPartitionInfo info = partitions.get(0);
        if (info.partition() != 0) {
            throw new IllegalStateException("Approved topic partition must be 0: " + topic);
        }
        if (info.replicas() == null || info.replicas().size() != 1) {
            throw new IllegalStateException("Approved topic must have replication factor 1: " + topic
                    + ", actual=" + (info.replicas() == null ? 0 : info.replicas().size()));
        }
        String actualTopicId = description.topicId() == null
                ? null : description.topicId().toString();
        ownership.requireOwned(topic, clusterId, actualTopicId);
    }

    private synchronized String verifyCluster(Admin client) {
        if (clusterVerified) {
            return verifiedClusterId;
        }
        DescribeClusterResult described = client.describeCluster();
        String clusterId;
        int brokerCount;
        try {
            clusterId = described.clusterId().get(CLUSTER_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            brokerCount = described.nodes().get(CLUSTER_TIMEOUT_SECONDS, TimeUnit.SECONDS).size();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while describing Kafka cluster");
        } catch (TimeoutException e) {
            throw new IllegalStateException("Timed out describing Kafka cluster");
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            throw new IllegalStateException("Failed to describe Kafka cluster: "
                    + (cause == null ? "unknown" : cause.getClass().getSimpleName()));
        }
        if (!A03TestMessages.APPROVED_CLUSTER_ID.equals(clusterId)) {
            throw new IllegalStateException("Kafka cluster id mismatch");
        }
        if (brokerCount != 1) {
            throw new IllegalStateException("Kafka cluster broker count mismatch: " + brokerCount);
        }
        verifiedClusterId = clusterId;
        clusterVerified = true;
        return clusterId;
    }

    public Receipt send(A03TestMessages.Message message) {
        if (message == null) {
            throw new IllegalArgumentException("message is null");
        }
        String topic = message.getTopic();
        if (!A03TestMessages.isApprovedTopic(topic)) {
            throw new IllegalArgumentException("Message topic is not approved: " + topic);
        }
        verifyTopicReady(topic);
        RecordMetadata metadata;
        try {
            metadata = producer.send(
                    new ProducerRecord<>(topic, (String) null, message.getJson()))
                    .get(SEND_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while sending test message to " + topic);
        } catch (TimeoutException e) {
            throw new IllegalStateException("Timed out sending test message to " + topic);
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            throw new IllegalStateException("Failed to send test message to " + topic + ": "
                    + (cause == null ? "unknown" : cause.getClass().getSimpleName()));
        }
        if (metadata == null) {
            throw new IllegalStateException("Producer returned null metadata for " + topic);
        }
        if (!topic.equals(metadata.topic()) || metadata.partition() != 0) {
            throw new IllegalStateException("Unexpected receipt topic/partition: "
                    + metadata.topic() + "/" + metadata.partition());
        }
        Receipt receipt = new Receipt(message, topic, metadata.partition(),
                metadata.offset(), metadata.timestamp());
        synchronized (this) {
            receipts.add(receipt);
        }
        return receipt;
    }

    public List<Receipt> sendBatch(List<A03TestMessages.Message> messages) {
        if (messages == null || messages.isEmpty()) {
            throw new IllegalArgumentException("messages is empty");
        }
        List<Receipt> sent = new ArrayList<>();
        for (A03TestMessages.Message message : messages) {
            sent.add(send(message));
        }
        return sent;
    }

    public synchronized List<Receipt> getReceipts() {
        return Collections.unmodifiableList(new ArrayList<>(receipts));
    }

    public synchronized int getReceiptCount() {
        return receipts.size();
    }

    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        try {
            producer.close(Duration.ofSeconds(CLOSE_TIMEOUT_SECONDS));
        } catch (RuntimeException ignored) {
            // 关闭期间异常仅影响测试清理，不覆盖主断言结果
        }
        if (adminClient != null) {
            try {
                adminClient.close(Duration.ofSeconds(CLOSE_TIMEOUT_SECONDS));
            } catch (RuntimeException ignored) {
                // 同上
            }
            adminClient = null;
        }
    }
}
