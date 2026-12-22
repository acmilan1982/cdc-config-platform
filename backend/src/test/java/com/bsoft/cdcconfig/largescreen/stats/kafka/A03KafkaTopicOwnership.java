package com.bsoft.cdcconfig.largescreen.stats.kafka;

import org.apache.kafka.common.Uuid;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * O2-A 第 5 项：Topic 创建凭证与归属校验。
 * 凭证保存在仓库外受限目录（0700/0600），绑定批准集群 ID、精确 Topic 名、
 * Kafka 实际 Topic ID 与显式指定的本轮归属 ID；跨进程可复核。缺少凭证、凭证损坏、
 * 旧轮次凭证、同名重建（Topic ID 变化）、零/伪造 ID 或集群不一致均拒绝写入/删除。
 */
public final class A03KafkaTopicOwnership {

    public static final String FORMAT_VERSION = "A03-TOPIC-OWNERSHIP-V1";
    public static final String OWNERSHIP_DIR_PROPERTY = "a03it.topic.ownership.dir";
    public static final String OWNERSHIP_RUN_ID_PROPERTY = "a03it.topic.ownership.runId";
    private static final String FILE_SUFFIX = ".ownership";
    private static final List<String> REQUIRED_KEYS = Arrays.asList(
            "version", "clusterId", "topic", "topicId", "runId", "createdAt");

    private final Path directory;
    private final String clusterId;
    private final String runId;

    public A03KafkaTopicOwnership(Path directory, String clusterId, String runId) {
        if (directory == null) {
            throw new IllegalArgumentException("Ownership directory is null");
        }
        if (!A03TestMessages.APPROVED_CLUSTER_ID.equals(clusterId)) {
            throw new IllegalArgumentException(
                    "Ownership clusterId must be approved cluster: "
                            + A03TestMessages.APPROVED_CLUSTER_ID);
        }
        String safeRunId = validateRunId(runId);
        this.directory = A03ExternalConfigLoader.prepareRestrictedDirectory(
                directory.toAbsolutePath().normalize().toString());
        this.clusterId = clusterId;
        this.runId = safeRunId;
    }

    /**
     * 所有进程共用同一归属目录解析规则：优先显式 -Da03it.topic.ownership.dir，
     * 否则使用各自证据目录下的 topic-ownership。
     */
    public static Path resolveDirectory(Path evidenceDir) {
        if (evidenceDir == null) {
            throw new IllegalArgumentException("Evidence directory is null");
        }
        String configured = System.getProperty(OWNERSHIP_DIR_PROPERTY);
        Path dir = configured == null || configured.trim().isEmpty()
                ? evidenceDir.resolve("topic-ownership")
                : Paths.get(configured.trim());
        return dir.toAbsolutePath().normalize();
    }

    /**
     * 显式指定的本轮归属 ID，与各进程日志 runId 分离；禁止从旧凭证反推轮次。
     */
    public static String resolveRunId() {
        String configured = System.getProperty(OWNERSHIP_RUN_ID_PROPERTY);
        if (configured == null || configured.trim().isEmpty()) {
            throw new IllegalStateException(
                    "Explicit ownership runId is required via -D"
                            + OWNERSHIP_RUN_ID_PROPERTY);
        }
        return validateRunId(configured.trim());
    }

    public static A03KafkaTopicOwnership resolve(Path evidenceDir) {
        return new A03KafkaTopicOwnership(resolveDirectory(evidenceDir),
                A03TestMessages.APPROVED_CLUSTER_ID, resolveRunId());
    }

    public static final class TopicCredential {
        private final String clusterId;
        private final String topic;
        private final String topicId;
        private final String runId;
        private final String createdAt;

        private TopicCredential(String clusterId, String topic, String topicId,
                                String runId, String createdAt) {
            this.clusterId = clusterId;
            this.topic = topic;
            this.topicId = topicId;
            this.runId = runId;
            this.createdAt = createdAt;
        }

        public String getClusterId() { return clusterId; }

        public String getTopic() { return topic; }

        public String getTopicId() { return topicId; }

        public String getRunId() { return runId; }

        public String getCreatedAt() { return createdAt; }

        public String toText() {
            StringBuilder sb = new StringBuilder();
            sb.append("version=").append(FORMAT_VERSION).append('\n');
            sb.append("clusterId=").append(clusterId).append('\n');
            sb.append("topic=").append(topic).append('\n');
            sb.append("topicId=").append(topicId).append('\n');
            sb.append("runId=").append(runId).append('\n');
            sb.append("createdAt=").append(createdAt).append('\n');
            return sb.toString();
        }

        public static TopicCredential parse(String text) {
            if (text == null) {
                throw new IllegalArgumentException("Topic ownership credential is null");
            }
            String[] lines = text.split("\\r?\\n", -1);
            Map<String, String> values = new LinkedHashMap<>();
            for (int i = 0; i < lines.length; i++) {
                String line = lines[i];
                if (line.isEmpty()) {
                    if (i == lines.length - 1) {
                        continue;
                    }
                    throw new IllegalArgumentException(
                            "Topic ownership credential contains blank line");
                }
                int idx = line.indexOf('=');
                if (idx <= 0) {
                    throw new IllegalArgumentException(
                            "Malformed topic ownership credential line");
                }
                String key = line.substring(0, idx);
                String value = line.substring(idx + 1);
                if (!REQUIRED_KEYS.contains(key)) {
                    throw new IllegalArgumentException(
                            "Unknown topic ownership credential key: " + key);
                }
                if (values.put(key, value) != null) {
                    throw new IllegalArgumentException(
                            "Duplicate topic ownership credential key: " + key);
                }
            }
            for (String key : REQUIRED_KEYS) {
                String value = values.get(key);
                if (value == null || value.trim().isEmpty()) {
                    throw new IllegalArgumentException(
                            "Missing topic ownership credential field: " + key);
                }
            }
            if (!FORMAT_VERSION.equals(values.get("version"))) {
                throw new IllegalArgumentException(
                        "Unsupported topic ownership credential version");
            }
            String recordClusterId = values.get("clusterId");
            if (!A03TestMessages.APPROVED_CLUSTER_ID.equals(recordClusterId)) {
                throw new IllegalArgumentException(
                        "Topic ownership credential cluster is not approved");
            }
            String recordTopic = values.get("topic");
            if (!A03TestMessages.isApprovedTopic(recordTopic)) {
                throw new IllegalArgumentException(
                        "Topic ownership credential topic is not in whitelist");
            }
            String recordTopicId = canonicalTopicId(values.get("topicId"), "credential");
            String recordRunId = validateRunId(values.get("runId"));
            String recordCreatedAt = values.get("createdAt");
            try {
                Instant.parse(recordCreatedAt);
            } catch (RuntimeException e) {
                throw new IllegalArgumentException(
                        "Invalid topic ownership credential createdAt");
            }
            return new TopicCredential(recordClusterId, recordTopic, recordTopicId,
                    recordRunId, recordCreatedAt);
        }

        @Override
        public String toString() {
            return "TopicCredential{clusterId='" + clusterId + "', topic='" + topic
                    + "', topicId='" + topicId + "', runId='" + runId
                    + "', createdAt='" + createdAt + "'}";
        }
    }

    public Path getDirectory() {
        return directory;
    }

    public String getClusterId() {
        return clusterId;
    }

    public String getRunId() {
        return runId;
    }

    public Path credentialFile(String topic) {
        requireApprovedTopic(topic);
        return directory.resolve(topic + FILE_SUFFIX);
    }

    /**
     * 记录本轮创建凭证：仅接受批准白名单 Topic 与合法非零实际 Topic ID，
     * 写入后立即按受限文件规则回读核对。
     */
    public TopicCredential recordCreated(String topic, String actualTopicId) {
        requireApprovedTopic(topic);
        String canonicalId = canonicalTopicId(actualTopicId, "create");
        Path file = credentialFile(topic);
        if (Files.exists(file)) {
            throw new IllegalStateException(
                    "Topic ownership credential conflict: already exists for " + topic);
        }
        String createdAt = DateTimeFormatter.ISO_INSTANT.format(Instant.now());
        TopicCredential credential = new TopicCredential(clusterId, topic, canonicalId,
                runId, createdAt);
        A03ExternalConfigLoader.writeRestrictedFile(file, credential.toText());
        TopicCredential readBack = readCredential(topic);
        if (!credential.getTopicId().equals(readBack.getTopicId())
                || !credential.getTopic().equals(readBack.getTopic())
                || !credential.getRunId().equals(readBack.getRunId())
                || !credential.getClusterId().equals(readBack.getClusterId())) {
            throw new IllegalStateException(
                    "Topic ownership credential read-back mismatch for " + topic);
        }
        return readBack;
    }

    public boolean hasCredential(String topic) {
        requireApprovedTopic(topic);
        return Files.isRegularFile(credentialFile(topic));
    }

    public TopicCredential readCredential(String topic) {
        requireApprovedTopic(topic);
        Path file = credentialFile(topic);
        if (!Files.isRegularFile(file)) {
            throw new IllegalStateException(
                    "Topic ownership credential missing for " + topic);
        }
        String text = A03ExternalConfigLoader.readRestrictedFile(file);
        TopicCredential credential;
        try {
            credential = TopicCredential.parse(text);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException(
                    "Topic ownership credential is invalid for " + topic + ": "
                            + e.getMessage());
        }
        if (!clusterId.equals(credential.getClusterId())) {
            throw new IllegalStateException(
                    "Topic ownership credential cluster mismatch for " + topic);
        }
        if (!topic.equals(credential.getTopic())) {
            throw new IllegalStateException(
                    "Topic ownership credential name mismatch for " + topic);
        }
        if (!runId.equals(credential.getRunId())) {
            throw new IllegalStateException(
                    "Topic ownership credential is from another run (stale or mismatched runId) for "
                            + topic);
        }
        return credential;
    }

    /**
     * 写入/删除前核对：批准集群、精确 Topic 名、凭证存在且实际 Topic ID 与凭证一致。
     */
    public TopicCredential requireOwned(String topic, String actualClusterId,
                                        String actualTopicId) {
        requireApprovedTopic(topic);
        if (!A03TestMessages.APPROVED_CLUSTER_ID.equals(actualClusterId)
                || !clusterId.equals(actualClusterId)) {
            throw new IllegalStateException(
                    "Cluster is not the approved Kafka cluster for topic " + topic);
        }
        String canonicalActualId = canonicalTopicId(actualTopicId, "verify");
        TopicCredential credential = readCredential(topic);
        if (!canonicalActualId.equals(credential.getTopicId())) {
            throw new IllegalStateException(
                    "Topic ownership mismatch (possible same-name recreation) for " + topic);
        }
        return credential;
    }

    public void clearCredential(String topic) {
        requireApprovedTopic(topic);
        readCredential(topic);
        deleteCredentialFile(topic);
    }

    public void clearCredential(String topic, String expectedTopicId) {
        requireApprovedTopic(topic);
        String canonicalExpected = canonicalTopicId(expectedTopicId, "cleanup");
        TopicCredential credential = readCredential(topic);
        if (!canonicalExpected.equals(credential.getTopicId())) {
            throw new IllegalStateException(
                    "Topic ownership credential topicId mismatch during cleanup for " + topic);
        }
        deleteCredentialFile(topic);
    }

    private void deleteCredentialFile(String topic) {
        try {
            Files.deleteIfExists(credentialFile(topic));
        } catch (IOException e) {
            throw new IllegalStateException(
                    "Failed to clear topic ownership credential for " + topic + ": "
                            + e.getClass().getSimpleName());
        }
    }

    public static String canonicalTopicId(String rawTopicId, String phase) {
        if (rawTopicId == null || rawTopicId.trim().isEmpty()) {
            throw new IllegalArgumentException(
                    "Missing actual topicId during " + phase);
        }
        Uuid uuid;
        try {
            uuid = Uuid.fromString(rawTopicId);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException(
                    "Invalid actual topicId during " + phase);
        }
        if (uuid == null || Uuid.ZERO_UUID.equals(uuid)) {
            throw new IllegalArgumentException(
                    "Zero/empty actual topicId rejected during " + phase);
        }
        String canonical = uuid.toString();
        if (!canonical.equals(rawTopicId)) {
            throw new IllegalArgumentException(
                    "Non-canonical actual topicId rejected during " + phase);
        }
        return canonical;
    }

    private static String validateRunId(String runId) {
        if (runId == null || runId.isEmpty()) {
            throw new IllegalArgumentException("Ownership runId is blank");
        }
        for (int i = 0; i < runId.length(); i++) {
            char c = runId.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '-' || c == '_')) {
                throw new IllegalArgumentException(
                        "Ownership runId contains unsupported character");
            }
        }
        return runId;
    }

    private static void requireApprovedTopic(String topic) {
        if (topic == null || topic.trim().isEmpty()) {
            throw new IllegalArgumentException("Topic name is blank");
        }
        if (!A03TestMessages.isApprovedTopic(topic)) {
            throw new IllegalArgumentException(
                    "Topic is not in approved whitelist: " + topic);
        }
    }
}
