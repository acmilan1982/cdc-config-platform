package com.bsoft.cdcconfig.largescreen.stats.kafka;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.apache.kafka.clients.admin.Config;
import org.apache.kafka.clients.admin.ConfigEntry;
import org.apache.kafka.clients.admin.CreateTopicsResult;
import org.apache.kafka.clients.admin.DeleteTopicsResult;
import org.apache.kafka.clients.admin.DescribeClusterResult;
import org.apache.kafka.clients.admin.DescribeConfigsResult;
import org.apache.kafka.clients.admin.DescribeTopicsResult;
import org.apache.kafka.clients.admin.ListTopicsResult;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.common.TopicCollection;
import org.apache.kafka.common.TopicPartitionInfo;
import org.apache.kafka.common.Uuid;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.errors.UnknownTopicOrPartitionException;
import org.apache.kafka.common.errors.UnsupportedVersionException;
import org.apache.kafka.common.KafkaFuture;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Kafka 管理辅助类：仅对 8 个精确专用 Topic 白名单执行 describe/create/delete。
 * 校验集群 ID 与 Broker 数、单分区/单副本、无自定义 Topic 配置；
 * 拒绝任何非白名单、通配符或已存在冲突对象；输出仅包含脱敏元数据。
 */
public class A03KafkaTopicAdmin implements AutoCloseable {

    private static final long CLUSTER_TIMEOUT_SECONDS = 15L;
    private static final long DESCRIBE_TIMEOUT_SECONDS = 15L;
    private static final long CONFIG_TIMEOUT_SECONDS = 15L;
    private static final long MUTATE_TIMEOUT_SECONDS = 30L;
    private static final long LIST_TIMEOUT_SECONDS = 15L;
    private static final long CLOSE_TIMEOUT_SECONDS = 5L;
    private static final int EXPECTED_PARTITIONS = 1;
    private static final short EXPECTED_REPLICATION = 1;
    private static final int EXPECTED_BROKERS = 1;

    public static final class AdminOperationException extends RuntimeException {
        private final String sanitizedDetails;

        AdminOperationException(String message, String sanitizedDetails) {
            super(message);
            this.sanitizedDetails = sanitizedDetails == null ? "" : sanitizedDetails;
        }

        public String getSanitizedDetails() {
            return sanitizedDetails;
        }
    }

    public static final class ClusterInfo {
        private final String clusterId;
        private final int brokerCount;

        private ClusterInfo(String clusterId, int brokerCount) {
            this.clusterId = clusterId;
            this.brokerCount = brokerCount;
        }

        public String getClusterId() { return clusterId; }

        public int getBrokerCount() { return brokerCount; }

        public String describeLine() {
            return "clusterId=" + clusterId + " brokerCount=" + brokerCount;
        }
    }

    public static final class TopicMeta {
        private final String name;
        private final boolean exists;
        private final int partitionCount;
        private final int replicationFactor;
        private final boolean partitionZeroPresent;
        private final List<String> customConfigNames;
        private final String topicId;

        private TopicMeta(String name,
                          boolean exists,
                          int partitionCount,
                          int replicationFactor,
                          boolean partitionZeroPresent,
                          List<String> customConfigNames,
                          String topicId) {
            this.name = name;
            this.exists = exists;
            this.partitionCount = partitionCount;
            this.replicationFactor = replicationFactor;
            this.partitionZeroPresent = partitionZeroPresent;
            this.customConfigNames = Collections.unmodifiableList(
                    new ArrayList<>(customConfigNames));
            this.topicId = topicId;
        }

        public String getName() { return name; }

        public boolean isExists() { return exists; }

        public int getPartitionCount() { return partitionCount; }

        public int getReplicationFactor() { return replicationFactor; }

        public boolean isPartitionZeroPresent() { return partitionZeroPresent; }

        public List<String> getCustomConfigNames() { return customConfigNames; }

        public String getTopicId() { return topicId; }

        public boolean isExpectedShape() {
            return exists
                    && partitionCount == EXPECTED_PARTITIONS
                    && replicationFactor == EXPECTED_REPLICATION
                    && partitionZeroPresent
                    && customConfigNames.isEmpty();
        }

        public String describeLine() {
            return "topic=" + name
                    + " exists=" + exists
                    + " partitions=" + partitionCount
                    + " replicationFactor=" + replicationFactor
                    + " partition0=" + partitionZeroPresent
                    + " customConfigs=" + customConfigNames
                    + " topicId=" + topicId;
        }
    }

    public static final class DescribeResult {
        private final ClusterInfo cluster;
        private final Map<String, TopicMeta> topics;
        private final Set<String> allTopics;

        private DescribeResult(ClusterInfo cluster,
                               Map<String, TopicMeta> topics,
                               Set<String> allTopics) {
            this.cluster = cluster;
            this.topics = Collections.unmodifiableMap(new LinkedHashMap<>(topics));
            this.allTopics = Collections.unmodifiableSet(new TreeSet<>(allTopics));
        }

        public ClusterInfo getCluster() { return cluster; }

        public Map<String, TopicMeta> getTopics() { return topics; }

        public Set<String> getAllTopics() { return allTopics; }

        public String toSanitizedText() {
            StringBuilder sb = new StringBuilder();
            sb.append("command=describe status=OK\n");
            sb.append(cluster.describeLine()).append('\n');
            for (TopicMeta meta : topics.values()) {
                sb.append(meta.describeLine()).append('\n');
            }
            sb.append("allTopicsCount=").append(allTopics.size()).append('\n');
            sb.append("allTopics=").append(allTopics).append('\n');
            return sb.toString();
        }
    }

    public static final class CreateResult {
        private final ClusterInfo cluster;
        private final Map<String, TopicMeta> preDescribe;
        private final Map<String, String> statuses;
        private final Map<String, TopicMeta> postDescribe;
        private final Map<String, String> createResponseTopicIds;
        private final Set<String> unconfirmedCreated;
        private final List<String> errors;

        private CreateResult(ClusterInfo cluster,
                             Map<String, TopicMeta> preDescribe,
                             Map<String, String> statuses,
                             Map<String, TopicMeta> postDescribe,
                             Map<String, String> createResponseTopicIds,
                             Set<String> unconfirmedCreated,
                             List<String> errors) {
            this.cluster = cluster;
            this.preDescribe = Collections.unmodifiableMap(new LinkedHashMap<>(preDescribe));
            this.statuses = Collections.unmodifiableMap(new LinkedHashMap<>(statuses));
            this.postDescribe = Collections.unmodifiableMap(new LinkedHashMap<>(postDescribe));
            this.createResponseTopicIds = Collections.unmodifiableMap(
                    new LinkedHashMap<>(createResponseTopicIds));
            this.unconfirmedCreated = Collections.unmodifiableSet(
                    new LinkedHashSet<>(unconfirmedCreated));
            this.errors = Collections.unmodifiableList(new ArrayList<>(errors));
        }

        public ClusterInfo getCluster() { return cluster; }

        public Map<String, TopicMeta> getPreDescribe() { return preDescribe; }

        public Map<String, String> getStatuses() { return statuses; }

        public Map<String, TopicMeta> getPostDescribe() { return postDescribe; }

        public Map<String, String> getCreateResponseTopicIds() {
            return createResponseTopicIds;
        }

        public Set<String> getUnconfirmedCreated() { return unconfirmedCreated; }

        public List<String> getErrors() { return errors; }

        public String toSanitizedText() {
            StringBuilder sb = new StringBuilder();
            sb.append("command=create status=").append(errors.isEmpty() ? "OK" : "FAILED")
                    .append('\n');
            sb.append(cluster.describeLine()).append('\n');
            sb.append("preDescribe:\n");
            for (TopicMeta meta : preDescribe.values()) {
                sb.append("  ").append(meta.describeLine()).append('\n');
            }
            sb.append("createStatus:\n");
            for (Map.Entry<String, String> entry : statuses.entrySet()) {
                sb.append("  topic=").append(entry.getKey())
                        .append(" status=").append(entry.getValue()).append('\n');
            }
            sb.append("createResponseTopicIds:\n");
            for (Map.Entry<String, String> entry : createResponseTopicIds.entrySet()) {
                sb.append("  topic=").append(entry.getKey())
                        .append(" topicId=").append(entry.getValue()).append('\n');
            }
            sb.append("postDescribe:\n");
            for (TopicMeta meta : postDescribe.values()) {
                sb.append("  ").append(meta.describeLine()).append('\n');
            }
            sb.append("unconfirmedCreated=").append(unconfirmedCreated).append('\n');
            if (!errors.isEmpty()) {
                sb.append("errors:\n");
                for (String error : errors) {
                    sb.append("  ").append(error).append('\n');
                }
            }
            return sb.toString();
        }
    }

    private static final class CreateResponseId {
        private final String canonicalId;
        private final String marker;

        private CreateResponseId(String canonicalId, String marker) {
            this.canonicalId = canonicalId;
            this.marker = marker;
        }

        private boolean isValid() {
            return canonicalId != null;
        }

        private String describe() {
            return isValid() ? canonicalId : marker;
        }
    }

    public static final class DeleteResult {
        private final ClusterInfo cluster;
        private final Map<String, TopicMeta> preDescribe;
        private final Map<String, String> verifiedTopicIds;
        private final boolean deleteById;
        private final Map<String, String> statuses;
        private final Map<String, TopicMeta> postDescribe;
        private final Set<String> otherTopicsBefore;
        private final Set<String> otherTopicsAfter;
        private final boolean officialTopicBefore;
        private final boolean officialTopicAfter;
        private final List<String> errors;

        private DeleteResult(ClusterInfo cluster,
                             Map<String, TopicMeta> preDescribe,
                             Map<String, String> verifiedTopicIds,
                             boolean deleteById,
                             Map<String, String> statuses,
                             Map<String, TopicMeta> postDescribe,
                             Set<String> otherTopicsBefore,
                             Set<String> otherTopicsAfter,
                             boolean officialTopicBefore,
                             boolean officialTopicAfter,
                             List<String> errors) {
            this.cluster = cluster;
            this.preDescribe = Collections.unmodifiableMap(new LinkedHashMap<>(preDescribe));
            this.verifiedTopicIds = Collections.unmodifiableMap(
                    new LinkedHashMap<>(verifiedTopicIds));
            this.deleteById = deleteById;
            this.statuses = Collections.unmodifiableMap(new LinkedHashMap<>(statuses));
            this.postDescribe = Collections.unmodifiableMap(new LinkedHashMap<>(postDescribe));
            this.otherTopicsBefore = Collections.unmodifiableSet(new TreeSet<>(otherTopicsBefore));
            this.otherTopicsAfter = Collections.unmodifiableSet(new TreeSet<>(otherTopicsAfter));
            this.officialTopicBefore = officialTopicBefore;
            this.officialTopicAfter = officialTopicAfter;
            this.errors = Collections.unmodifiableList(new ArrayList<>(errors));
        }

        public ClusterInfo getCluster() { return cluster; }

        public Map<String, TopicMeta> getPreDescribe() { return preDescribe; }

        public Map<String, String> getVerifiedTopicIds() { return verifiedTopicIds; }

        public boolean isDeleteById() { return deleteById; }

        public Map<String, String> getStatuses() { return statuses; }

        public Map<String, TopicMeta> getPostDescribe() { return postDescribe; }

        public Set<String> getOtherTopicsBefore() { return otherTopicsBefore; }

        public Set<String> getOtherTopicsAfter() { return otherTopicsAfter; }

        public boolean isOfficialTopicBefore() { return officialTopicBefore; }

        public boolean isOfficialTopicAfter() { return officialTopicAfter; }

        public List<String> getErrors() { return errors; }

        public String toSanitizedText() {
            StringBuilder sb = new StringBuilder();
            sb.append("command=delete status=").append(errors.isEmpty() ? "OK" : "FAILED")
                    .append('\n');
            sb.append(cluster.describeLine()).append('\n');
            sb.append("deleteMode=").append(deleteById ? "by-topic-id" : "none")
                    .append('\n');
            sb.append("preDescribe:\n");
            for (TopicMeta meta : preDescribe.values()) {
                sb.append("  ").append(meta.describeLine()).append('\n');
            }
            sb.append("verifiedTopicIds:\n");
            for (Map.Entry<String, String> entry : verifiedTopicIds.entrySet()) {
                sb.append("  topic=").append(entry.getKey())
                        .append(" topicId=").append(entry.getValue()).append('\n');
            }
            sb.append("deleteStatus:\n");
            for (Map.Entry<String, String> entry : statuses.entrySet()) {
                sb.append("  topic=").append(entry.getKey())
                        .append(" status=").append(entry.getValue()).append('\n');
            }
            sb.append("postDescribe:\n");
            for (TopicMeta meta : postDescribe.values()) {
                sb.append("  ").append(meta.describeLine()).append('\n');
            }
            sb.append("otherTopicsBefore=").append(otherTopicsBefore).append('\n');
            sb.append("otherTopicsAfter=").append(otherTopicsAfter).append('\n');
            sb.append("officialTopicBefore=").append(officialTopicBefore)
                    .append(" officialTopicAfter=").append(officialTopicAfter).append('\n');
            if (!errors.isEmpty()) {
                sb.append("errors:\n");
                for (String error : errors) {
                    sb.append("  ").append(error).append('\n');
                }
            }
            return sb.toString();
        }
    }

    private final Admin adminClient;
    private final A03KafkaTopicOwnership ownership;
    private boolean closed;

    public A03KafkaTopicAdmin(A03ExternalConfigLoader.KafkaClientConfig kafkaConfig,
                              A03KafkaTopicOwnership ownership) {
        if (kafkaConfig == null) {
            throw new IllegalArgumentException("kafkaConfig is null");
        }
        if (ownership == null) {
            throw new IllegalArgumentException("ownership is null");
        }
        Map<String, Object> properties = kafkaConfig.copyClientProperties();
        if (properties.containsKey("group.id")) {
            throw new IllegalStateException("Admin properties must not contain group.id");
        }
        Object bootstrap = properties.get("bootstrap.servers");
        if (!(bootstrap instanceof String)
                || !A03TestMessages.APPROVED_BOOTSTRAP.equals(((String) bootstrap).trim())) {
            throw new IllegalStateException("Admin bootstrap.servers mismatch");
        }
        if (!"SASL_PLAINTEXT".equals(properties.get("security.protocol"))
                || !"PLAIN".equals(properties.get("sasl.mechanism"))) {
            throw new IllegalStateException("Admin SASL configuration mismatch");
        }
        Object jaas = properties.get("sasl.jaas.config");
        if (!(jaas instanceof String) || !((String) jaas)
                .startsWith("org.apache.kafka.common.security.plain.PlainLoginModule")) {
            throw new IllegalStateException("Admin JAAS config has unexpected format");
        }
        String suffix = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS").format(LocalDateTime.now());
        properties.put(AdminClientConfig.CLIENT_ID_CONFIG, "A03TR01-admin-" + suffix);
        this.adminClient = AdminClient.create(properties);
        this.ownership = ownership;
    }

    /**
     * 离线测试注入入口：管理客户端与归属凭证均由替身/受限目录提供，不连接真实 Kafka。
     */
    A03KafkaTopicAdmin(Admin adminClient, A03KafkaTopicOwnership ownership) {
        if (adminClient == null) {
            throw new IllegalArgumentException("adminClient is null");
        }
        if (ownership == null) {
            throw new IllegalArgumentException("ownership is null");
        }
        this.adminClient = adminClient;
        this.ownership = ownership;
    }

    private static void requireApprovedTopic(String name) {
        if (name == null || name.trim().isEmpty()) {
            throw new IllegalArgumentException("Topic name is blank");
        }
        if (name.indexOf('*') >= 0 || name.indexOf('?') >= 0) {
            throw new IllegalArgumentException("Wildcard topic pattern is forbidden: " + name);
        }
        if (!A03TestMessages.isApprovedTopic(name)) {
            throw new IllegalArgumentException("Topic is not in approved whitelist: " + name);
        }
    }

    public ClusterInfo validateCluster() {
        ensureOpen();
        DescribeClusterResult described = adminClient.describeCluster();
        String clusterId;
        int brokerCount;
        try {
            clusterId = described.clusterId().get(CLUSTER_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            brokerCount = described.nodes().get(CLUSTER_TIMEOUT_SECONDS, TimeUnit.SECONDS).size();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AdminOperationException("Interrupted while describing Kafka cluster", "");
        } catch (TimeoutException e) {
            throw new AdminOperationException("Timed out describing Kafka cluster", "");
        } catch (ExecutionException e) {
            throw new AdminOperationException("Failed to describe Kafka cluster: "
                    + simpleName(e.getCause()), "");
        }
        if (!A03TestMessages.APPROVED_CLUSTER_ID.equals(clusterId)) {
            throw new AdminOperationException(
                    "Kafka cluster id mismatch: expected=" + A03TestMessages.APPROVED_CLUSTER_ID
                            + ", actual=" + clusterId, "");
        }
        if (brokerCount != EXPECTED_BROKERS) {
            throw new AdminOperationException(
                    "Kafka broker count mismatch: expected=" + EXPECTED_BROKERS
                            + ", actual=" + brokerCount, "");
        }
        return new ClusterInfo(clusterId, brokerCount);
    }

    public TopicMeta describeTopicRaw(String name) {
        requireApprovedTopic(name);
        ensureOpen();
        DescribeTopicsResult described =
                adminClient.describeTopics(Collections.singletonList(name));
        KafkaFuture<TopicDescription> future = described.topicNameValues().get(name);
        if (future == null) {
            throw new AdminOperationException("Describe topics returned no future for " + name, "");
        }
        TopicDescription description;
        try {
            description = future.get(DESCRIBE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AdminOperationException("Interrupted while describing topic " + name, "");
        } catch (TimeoutException e) {
            throw new AdminOperationException("Timed out describing topic " + name, "");
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof UnknownTopicOrPartitionException) {
                return new TopicMeta(name, false, 0, 0, false,
                        Collections.<String>emptyList(), null);
            }
            throw new AdminOperationException("Failed to describe topic " + name + ": "
                    + simpleName(cause), "");
        }
        if (description == null) {
            throw new AdminOperationException("Topic description is null for " + name, "");
        }
        int partitionCount = 0;
        int replicationFactor = 0;
        boolean partitionZeroPresent = false;
        if (description.partitions() != null) {
            partitionCount = description.partitions().size();
            for (TopicPartitionInfo info : description.partitions()) {
                if (info.partition() == 0) {
                    partitionZeroPresent = true;
                }
                if (info.replicas() != null) {
                    replicationFactor = Math.max(replicationFactor, info.replicas().size());
                }
            }
        }
        List<String> customConfigs = readCustomTopicConfigNames(name);
        String topicId = description.topicId() == null ? null : description.topicId().toString();
        return new TopicMeta(name, true, partitionCount, replicationFactor,
                partitionZeroPresent, customConfigs, topicId);
    }

    private List<String> readCustomTopicConfigNames(String name) {
        ConfigResource resource = new ConfigResource(ConfigResource.Type.TOPIC, name);
        DescribeConfigsResult described =
                adminClient.describeConfigs(Collections.singletonList(resource));
        KafkaFuture<Config> future = described.values().get(resource);
        if (future == null) {
            throw new AdminOperationException("Describe configs returned no future for " + name, "");
        }
        Config config;
        try {
            config = future.get(CONFIG_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AdminOperationException("Interrupted while describing configs of " + name, "");
        } catch (TimeoutException e) {
            throw new AdminOperationException("Timed out describing configs of " + name, "");
        } catch (ExecutionException e) {
            throw new AdminOperationException("Failed to describe configs of " + name + ": "
                    + simpleName(e.getCause()), "");
        }
        List<String> names = new ArrayList<>();
        if (config != null) {
            for (ConfigEntry entry : config.entries()) {
                if (entry.source() == ConfigEntry.ConfigSource.DYNAMIC_TOPIC_CONFIG) {
                    names.add(entry.name());
                }
            }
        }
        Collections.sort(names);
        return names;
    }

    private Set<String> listAllTopicNames() {
        ListTopicsResult result = adminClient.listTopics();
        try {
            Set<String> names = result.names().get(LIST_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            return names == null ? new TreeSet<String>() : new TreeSet<>(names);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AdminOperationException("Interrupted while listing Kafka topics", "");
        } catch (TimeoutException e) {
            throw new AdminOperationException("Timed out listing Kafka topics", "");
        } catch (ExecutionException e) {
            throw new AdminOperationException("Failed to list Kafka topics: "
                    + simpleName(e.getCause()), "");
        }
    }

    public DescribeResult describe() {
        ClusterInfo cluster = validateCluster();
        Map<String, TopicMeta> topics = new LinkedHashMap<>();
        for (String name : A03TestMessages.APPROVED_TOPICS) {
            topics.put(name, describeTopicRaw(name));
        }
        Set<String> allTopics = listAllTopicNames();
        return new DescribeResult(cluster, topics, allTopics);
    }

    public CreateResult create() {
        ClusterInfo cluster = validateCluster();
        Map<String, TopicMeta> pre = new LinkedHashMap<>();
        List<String> preExisting = new ArrayList<>();
        List<String> credentialConflicts = new ArrayList<>();
        for (String name : A03TestMessages.APPROVED_TOPICS) {
            TopicMeta meta = describeTopicRaw(name);
            pre.put(name, meta);
            if (meta.isExists()) {
                preExisting.add(name);
            }
            if (ownership.hasCredential(name)) {
                credentialConflicts.add(name);
            }
        }
        if (!preExisting.isEmpty() || !credentialConflicts.isEmpty()) {
            List<String> errors = new ArrayList<>();
            if (!preExisting.isEmpty()) {
                errors.add("pre-create conflict, existing topics=" + preExisting);
            }
            if (!credentialConflicts.isEmpty()) {
                errors.add("pre-create conflict, existing ownership credentials="
                        + credentialConflicts);
            }
            CreateResult partial = new CreateResult(cluster, pre,
                    Collections.<String, String>emptyMap(),
                    Collections.<String, TopicMeta>emptyMap(),
                    Collections.<String, String>emptyMap(),
                    Collections.<String>emptySet(),
                    errors);
            throw new AdminOperationException(
                    "Pre-create validation found existing topics or ownership credentials: "
                            + errors, partial.toSanitizedText());
        }

        Map<String, String> statuses = new LinkedHashMap<>();
        Map<String, TopicMeta> post = new LinkedHashMap<>();
        Map<String, String> responseIdTexts = new LinkedHashMap<>();
        Set<String> unconfirmedCreated = new LinkedHashSet<>();
        List<String> errors = new ArrayList<>();
        boolean stopped = false;
        for (String name : A03TestMessages.APPROVED_TOPICS) {
            if (stopped) {
                statuses.put(name, "NOT_ATTEMPTED");
                continue;
            }
            NewTopic newTopic = new NewTopic(name, EXPECTED_PARTITIONS, EXPECTED_REPLICATION);
            CreateTopicsResult result;
            try {
                result = adminClient.createTopics(Collections.singletonList(newTopic));
            } catch (RuntimeException e) {
                statuses.put(name, "FAILED:" + simpleName(e));
                errors.add(name + ": createTopics failed: " + simpleName(e));
                unconfirmedCreated.add(name);
                stopped = true;
                continue;
            }
            KafkaFuture<Void> future = result.values().get(name);
            if (future == null) {
                statuses.put(name, "FAILED:NoFuture");
                errors.add(name + ": createTopics returned no future");
                unconfirmedCreated.add(name);
                stopped = true;
                continue;
            }
            try {
                future.get(MUTATE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                statuses.put(name, "CREATED");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                statuses.put(name, "FAILED:InterruptedException");
                errors.add(name + ": interrupted");
                unconfirmedCreated.add(name);
                stopped = true;
                continue;
            } catch (TimeoutException e) {
                statuses.put(name, "FAILED:TimeoutException");
                errors.add(name + ": timeout");
                unconfirmedCreated.add(name);
                stopped = true;
                continue;
            } catch (ExecutionException e) {
                Throwable cause = e.getCause();
                statuses.put(name, "FAILED:" + simpleName(cause));
                errors.add(name + ": " + simpleName(cause));
                unconfirmedCreated.add(name);
                stopped = true;
                continue;
            } catch (RuntimeException e) {
                statuses.put(name, "FAILED:" + simpleName(e));
                errors.add(name + ": create result failed: " + simpleName(e));
                unconfirmedCreated.add(name);
                stopped = true;
                continue;
            }

            CreateResponseId responseId = readCreateResponseTopicId(name, result);
            responseIdTexts.put(name, responseId.describe());
            if (!responseId.isValid()) {
                errors.add(name + ": create response topicId rejected ("
                        + responseId.describe()
                        + "); ownership credential not recorded; created object requires "
                        + "manual handling");
                unconfirmedCreated.add(name);
                stopped = true;
                continue;
            }

            TopicMeta meta;
            try {
                meta = describeTopicRaw(name);
            } catch (RuntimeException e) {
                errors.add(name + ": post-create describe failed: " + e.getMessage());
                unconfirmedCreated.add(name);
                stopped = true;
                continue;
            }
            post.put(name, meta);
            if (!meta.isExpectedShape()) {
                errors.add(name + ": post-create shape mismatch: " + meta.describeLine());
                unconfirmedCreated.add(name);
                stopped = true;
                continue;
            }
            String actualTopicId;
            try {
                actualTopicId = A03KafkaTopicOwnership.canonicalTopicId(
                        meta.getTopicId(), "create");
            } catch (IllegalArgumentException e) {
                errors.add(name + ": " + e.getMessage());
                unconfirmedCreated.add(name);
                stopped = true;
                continue;
            }
            if (!responseId.canonicalId.equals(actualTopicId)) {
                errors.add(name + ": create response topicId=" + responseId.canonicalId
                        + " does not match described topicId=" + actualTopicId
                        + " (possible same-name replacement); ownership credential not "
                        + "recorded; object must not be operated on");
                unconfirmedCreated.add(name);
                stopped = true;
                continue;
            }
            if (!A03TestMessages.APPROVED_CLUSTER_ID.equals(cluster.getClusterId())) {
                errors.add(name + ": cluster is not approved");
                unconfirmedCreated.add(name);
                stopped = true;
                continue;
            }
            try {
                ownership.recordCreated(name, actualTopicId);
                ownership.requireOwned(name, cluster.getClusterId(), actualTopicId);
            } catch (RuntimeException e) {
                errors.add(name + ": ownership credential failed: " + e.getMessage());
                unconfirmedCreated.add(name);
                stopped = true;
            }
        }
        CreateResult result = new CreateResult(cluster, pre, statuses, post,
                responseIdTexts, unconfirmedCreated, errors);
        if (!errors.isEmpty()) {
            throw new AdminOperationException(
                    "Create topics did not complete as expected: " + errors,
                    result.toSanitizedText());
        }
        return result;
    }

    private CreateResponseId readCreateResponseTopicId(String name,
                                                       CreateTopicsResult result) {
        KafkaFuture<Uuid> idFuture;
        try {
            idFuture = result.topicId(name);
        } catch (UnsupportedVersionException e) {
            return new CreateResponseId(null, "UNSUPPORTED");
        } catch (RuntimeException e) {
            return new CreateResponseId(null, "UNREADABLE:" + simpleName(e));
        }
        if (idFuture == null) {
            return new CreateResponseId(null, "MISSING");
        }
        Uuid uuid;
        try {
            uuid = idFuture.get(MUTATE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new CreateResponseId(null, "UNREADABLE:InterruptedException");
        } catch (TimeoutException e) {
            return new CreateResponseId(null, "UNREADABLE:TimeoutException");
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof UnsupportedVersionException) {
                return new CreateResponseId(null, "UNSUPPORTED");
            }
            return new CreateResponseId(null, "UNREADABLE:" + simpleName(cause));
        } catch (RuntimeException e) {
            if (e instanceof UnsupportedVersionException) {
                return new CreateResponseId(null, "UNSUPPORTED");
            }
            return new CreateResponseId(null, "UNREADABLE:" + simpleName(e));
        }
        if (uuid == null) {
            return new CreateResponseId(null, "MISSING");
        }
        try {
            return new CreateResponseId(
                    A03KafkaTopicOwnership.canonicalTopicId(uuid.toString(), "create-response"),
                    null);
        } catch (IllegalArgumentException e) {
            return new CreateResponseId(null, "INVALID: " + e.getMessage());
        }
    }

    public DeleteResult delete() {
        ClusterInfo cluster = validateCluster();
        Map<String, TopicMeta> pre = new LinkedHashMap<>();
        Map<String, String> verifiedTopicIds = new LinkedHashMap<>();
        List<String> preProblems = new ArrayList<>();
        for (String name : A03TestMessages.APPROVED_TOPICS) {
            TopicMeta meta = describeTopicRaw(name);
            pre.put(name, meta);
            if (!meta.isExists()) {
                preProblems.add(name + ": missing");
            } else if (!meta.isExpectedShape()) {
                preProblems.add(name + ": unexpected shape " + meta.describeLine());
            } else {
                try {
                    A03KafkaTopicOwnership.TopicCredential verified =
                            ownership.requireOwned(name, cluster.getClusterId(), meta.getTopicId());
                    if (verifiedTopicIds.containsValue(verified.getTopicId())) {
                        preProblems.add(name + ": duplicate topicId " + verified.getTopicId());
                    } else {
                        verifiedTopicIds.put(name, verified.getTopicId());
                    }
                } catch (RuntimeException e) {
                    preProblems.add(name + ": ownership rejected: " + e.getMessage());
                }
            }
        }
        if (!preProblems.isEmpty()) {
            DeleteResult partial = new DeleteResult(cluster, pre, verifiedTopicIds,
                    false,
                    Collections.<String, String>emptyMap(),
                    Collections.<String, TopicMeta>emptyMap(),
                    Collections.<String>emptySet(),
                    Collections.<String>emptySet(),
                    false, false,
                    new ArrayList<>(preProblems));
            throw new AdminOperationException(
                    "Pre-delete describe validation failed: " + preProblems,
                    partial.toSanitizedText());
        }

        Set<String> allBefore = listAllTopicNames();
        Set<String> otherBefore = new TreeSet<>(allBefore);
        otherBefore.removeAll(A03TestMessages.APPROVED_TOPICS);
        boolean officialBefore = allBefore.contains(A03TestMessages.FORBIDDEN_OFFICIAL_TOPIC);

        List<Uuid> requestedIds = new ArrayList<>();
        for (String name : A03TestMessages.APPROVED_TOPICS) {
            requestedIds.add(Uuid.fromString(verifiedTopicIds.get(name)));
        }

        Map<String, String> statuses = new LinkedHashMap<>();
        List<String> errors = new ArrayList<>();
        DeleteTopicsResult deleted;
        try {
            deleted = adminClient.deleteTopics(TopicCollection.ofTopicIds(requestedIds));
        } catch (RuntimeException e) {
            if (exceptionChainContains(e, UnsupportedVersionException.class)) {
                DeleteResult unsupported = new DeleteResult(cluster, pre, verifiedTopicIds,
                        true,
                        Collections.<String, String>emptyMap(),
                        Collections.<String, TopicMeta>emptyMap(),
                        otherBefore, otherBefore, officialBefore, officialBefore,
                        Collections.singletonList(
                                "delete by topic ID is not supported; no name-based fallback attempted"));
                throw new AdminOperationException(
                        "Delete by topic ID is not supported by Kafka client/server; refusing fallback to delete-by-name",
                        unsupported.toSanitizedText());
            }
            throw e;
        }
        Map<Uuid, KafkaFuture<Void>> futures = deleted.topicIdValues();
        if (futures == null) {
            futures = Collections.emptyMap();
        }
        Set<Uuid> requestedSet = new LinkedHashSet<>(requestedIds);
        for (Uuid returnedId : futures.keySet()) {
            if (!requestedSet.contains(returnedId)) {
                errors.add("deleteTopics returned unexpected topicId " + returnedId);
            }
        }
        for (String name : A03TestMessages.APPROVED_TOPICS) {
            Uuid expectedId = Uuid.fromString(verifiedTopicIds.get(name));
            KafkaFuture<Void> future = futures.get(expectedId);
            if (future == null) {
                statuses.put(name, "FAILED:NoFuture");
                errors.add(name + ": deleteTopics returned no future for topicId=" + expectedId);
                continue;
            }
            try {
                future.get(MUTATE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
                statuses.put(name, "DELETED");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                statuses.put(name, "FAILED:InterruptedException");
                errors.add(name + ": interrupted");
            } catch (TimeoutException e) {
                statuses.put(name, "FAILED:TimeoutException");
                errors.add(name + ": timeout");
            } catch (ExecutionException e) {
                Throwable cause = e.getCause();
                if (cause instanceof UnsupportedVersionException) {
                    statuses.put(name, "FAILED:UnsupportedVersionException");
                    errors.add(name
                            + ": delete by topic ID is not supported; no name-based fallback attempted");
                } else {
                    statuses.put(name, "FAILED:" + simpleName(cause));
                    errors.add(name + ": " + simpleName(cause));
                }
            }
        }

        Map<String, TopicMeta> post = new LinkedHashMap<>();
        for (String name : A03TestMessages.APPROVED_TOPICS) {
            TopicMeta meta = describeTopicRaw(name);
            post.put(name, meta);
            String expectedId = verifiedTopicIds.get(name);
            if (meta.isExists()) {
                boolean replaced = meta.getTopicId() == null
                        || !expectedId.equals(meta.getTopicId());
                errors.add(name + ": still exists after delete"
                        + (replaced
                        ? " with different topicId (possible replacement; delete did not target replacement object)"
                        : ""));
                continue;
            }
            if ("DELETED".equals(statuses.get(name))) {
                try {
                    ownership.clearCredential(name, expectedId);
                } catch (RuntimeException e) {
                    errors.add(name + ": credential cleanup failed: " + e.getMessage());
                }
            }
        }
        Set<String> allAfter = listAllTopicNames();
        Set<String> otherAfter = new TreeSet<>(allAfter);
        otherAfter.removeAll(A03TestMessages.APPROVED_TOPICS);
        boolean officialAfter = allAfter.contains(A03TestMessages.FORBIDDEN_OFFICIAL_TOPIC);
        if (!otherBefore.equals(otherAfter)) {
            errors.add("non-whitelist topics changed during delete");
        }
        if (officialBefore != officialAfter) {
            errors.add("official topic presence changed during delete");
        }
        DeleteResult result = new DeleteResult(cluster, pre, verifiedTopicIds, true,
                statuses, post, otherBefore, otherAfter, officialBefore, officialAfter, errors);
        if (!errors.isEmpty()) {
            throw new AdminOperationException(
                    "Delete topics did not complete as expected: " + errors,
                    result.toSanitizedText());
        }
        return result;
    }

    private static boolean exceptionChainContains(Throwable error, Class<? extends Throwable> type) {
        Throwable current = error;
        while (current != null) {
            if (type.isInstance(current)) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("A03KafkaTopicAdmin is closed");
        }
    }

    private static String simpleName(Throwable cause) {
        return cause == null ? "unknown" : cause.getClass().getSimpleName();
    }

    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        try {
            adminClient.close(Duration.ofSeconds(CLOSE_TIMEOUT_SECONDS));
        } catch (RuntimeException ignored) {
            // 关闭异常不覆盖主断言结果
        }
    }
}
