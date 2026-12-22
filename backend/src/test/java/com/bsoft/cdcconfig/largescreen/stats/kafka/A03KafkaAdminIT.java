package com.bsoft.cdcconfig.largescreen.stats.kafka;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Kafka 管理辅助测试入口：仅支持 describe/create/delete，默认跳过；
 * 仅在显式传入 -Da03it.enabled=true 且对应审批包（K1/K3）单独获批后执行。
 */
public class A03KafkaAdminIT {

    @Test
    @Timeout(30)
    @EnabledIfSystemProperty(named = "a03it.enabled", matches = "true")
    void runAdminCommand() {
        String command = requireProperty("a03it.adminCommand");
        if (!"describe".equals(command) && !"create".equals(command)
                && !"delete".equals(command)) {
            throw new IllegalArgumentException(
                    "Unsupported a03it.adminCommand (describe/create/delete only): " + command);
        }
        String kafkaConfigPath = requireProperty("a03it.kafka.config");
        String evidenceDirPath = requireProperty("a03it.evidence.dir");

        A03ExternalConfigLoader.KafkaClientConfig kafkaConfig =
                A03ExternalConfigLoader.loadKafkaConfig(kafkaConfigPath);
        Path evidenceDir = A03ExternalConfigLoader.prepareRestrictedDirectory(evidenceDirPath);
        A03KafkaTopicOwnership ownership = A03KafkaTopicOwnership.resolve(evidenceDir);
        String timestamp = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS")
                .format(LocalDateTime.now());
        Path evidenceFile = evidenceDir.resolve(
                "A03KafkaAdminIT-" + command + "-" + timestamp + ".txt");
        StringBuilder content = new StringBuilder();
        content.append("command=").append(command).append('\n');
        content.append("timestamp=").append(timestamp).append('\n');
        content.append("ownership_dir=").append(ownership.getDirectory()).append('\n');
        content.append("ownership_run_id=").append(ownership.getRunId()).append('\n');

        String failure = null;
        boolean written = false;
        try (A03KafkaTopicAdmin admin = new A03KafkaTopicAdmin(kafkaConfig, ownership)) {
            try {
                if ("describe".equals(command)) {
                    A03KafkaTopicAdmin.DescribeResult result = admin.describe();
                    appendDescribeAssertions(result, content);
                } else if ("create".equals(command)) {
                    A03KafkaTopicAdmin.CreateResult result = admin.create();
                    appendCreateAssertions(result, ownership, content);
                } else {
                    A03KafkaTopicAdmin.DeleteResult result = admin.delete();
                    appendDeleteAssertions(result, ownership, content);
                }
                content.append("status=OK\n");
            } catch (A03KafkaTopicAdmin.AdminOperationException e) {
                content.append(e.getSanitizedDetails());
                content.append("status=FAILED\n");
                failure = "Kafka admin command failed: " + e.getMessage();
            } catch (RuntimeException | Error e) {
                content.append("status=FAILED\n");
                content.append("error=").append(e.getClass().getSimpleName()).append('\n');
                A03ExternalConfigLoader.writeRestrictedFile(evidenceFile, content.toString());
                written = true;
                throw e;
            }
        }
        if (!written) {
            A03ExternalConfigLoader.writeRestrictedFile(evidenceFile, content.toString());
        }
        if (failure != null) {
            fail(failure);
        }
    }

    private static void appendDescribeAssertions(A03KafkaTopicAdmin.DescribeResult result,
                                                 StringBuilder content) {
        A03KafkaTopicAdmin.ClusterInfo cluster = result.getCluster();
        assertNotNull(cluster);
        assertEquals(A03TestMessages.APPROVED_CLUSTER_ID, cluster.getClusterId());
        assertEquals(1, cluster.getBrokerCount());
        Map<String, A03KafkaTopicAdmin.TopicMeta> topics = result.getTopics();
        assertEquals(A03TestMessages.APPROVED_TOPICS.size(), topics.size());
        assertEquals(A03TestMessages.APPROVED_TOPICS, new ArrayList<>(topics.keySet()));
        for (A03KafkaTopicAdmin.TopicMeta meta : topics.values()) {
            if (meta.isExists()) {
                assertTrue(meta.isExpectedShape(),
                        "Existing approved topic has unexpected shape: " + meta.describeLine());
            }
        }
        assertNotNull(result.getAllTopics());
        content.append(result.toSanitizedText());
    }

    private static void appendCreateAssertions(A03KafkaTopicAdmin.CreateResult result,
                                               A03KafkaTopicOwnership ownership,
                                               StringBuilder content) {
        A03KafkaTopicAdmin.ClusterInfo cluster = result.getCluster();
        assertEquals(A03TestMessages.APPROVED_CLUSTER_ID, cluster.getClusterId());
        assertEquals(1, cluster.getBrokerCount());
        assertTrue(result.getErrors().isEmpty(),
                "Create reported errors: " + result.getErrors());
        List<String> missingStatuses = new ArrayList<>();
        List<String> topicIds = new ArrayList<>();
        for (String topic : A03TestMessages.APPROVED_TOPICS) {
            A03KafkaTopicAdmin.TopicMeta pre = result.getPreDescribe().get(topic);
            assertNotNull(pre, "Missing pre-create describe for " + topic);
            assertFalse(pre.isExists(), "Topic already existed before create: " + topic);
            assertEquals("CREATED", result.getStatuses().get(topic),
                    "Unexpected create status for " + topic);
            A03KafkaTopicAdmin.TopicMeta post = result.getPostDescribe().get(topic);
            assertNotNull(post, "Missing post-create describe for " + topic);
            assertTrue(post.isExists(), "Topic missing after create: " + topic);
            assertTrue(post.isExpectedShape(),
                    "Post-create shape mismatch: " + post.describeLine());
            assertNotNull(post.getTopicId(), "Missing actual topicId after create: " + topic);
            String canonicalId =
                    A03KafkaTopicOwnership.canonicalTopicId(post.getTopicId(), "create-assert");
            assertFalse(topicIds.contains(canonicalId),
                    "Duplicate actual topicId after create: " + canonicalId);
            topicIds.add(canonicalId);
            A03KafkaTopicOwnership.TopicCredential credential = ownership.requireOwned(
                    topic, A03TestMessages.APPROVED_CLUSTER_ID, canonicalId);
            assertEquals(ownership.getRunId(), credential.getRunId(),
                    "Ownership credential must use explicit current round ID for " + topic);
            assertEquals(1, post.getPartitionCount());
            assertEquals(1, post.getReplicationFactor());
            assertTrue(post.getCustomConfigNames().isEmpty());
            if (result.getStatuses().get(topic) == null) {
                missingStatuses.add(topic);
            }
        }
        assertTrue(missingStatuses.isEmpty());
        content.append(result.toSanitizedText());
    }

    private static void appendDeleteAssertions(A03KafkaTopicAdmin.DeleteResult result,
                                               A03KafkaTopicOwnership ownership,
                                               StringBuilder content) {
        A03KafkaTopicAdmin.ClusterInfo cluster = result.getCluster();
        assertEquals(A03TestMessages.APPROVED_CLUSTER_ID, cluster.getClusterId());
        assertEquals(1, cluster.getBrokerCount());
        assertTrue(result.getErrors().isEmpty(),
                "Delete reported errors: " + result.getErrors());
        assertTrue(result.isDeleteById(), "Delete must be bound to verified topic IDs");
        List<String> topicIds = new ArrayList<>();
        for (String topic : A03TestMessages.APPROVED_TOPICS) {
            A03KafkaTopicAdmin.TopicMeta pre = result.getPreDescribe().get(topic);
            assertNotNull(pre, "Missing pre-delete describe for " + topic);
            assertTrue(pre.isExists(), "Topic missing before delete: " + topic);
            assertTrue(pre.isExpectedShape(),
                    "Pre-delete shape mismatch: " + pre.describeLine());
            String canonicalId =
                    A03KafkaTopicOwnership.canonicalTopicId(pre.getTopicId(), "delete-assert");
            assertEquals(canonicalId, result.getVerifiedTopicIds().get(topic),
                    "Delete request must use pre-verified topicId for " + topic);
            assertFalse(topicIds.contains(canonicalId),
                    "Duplicate verified topicId before delete: " + canonicalId);
            topicIds.add(canonicalId);
            assertEquals("DELETED", result.getStatuses().get(topic),
                    "Unexpected delete status for " + topic);
            A03KafkaTopicAdmin.TopicMeta post = result.getPostDescribe().get(topic);
            assertNotNull(post, "Missing post-delete describe for " + topic);
            assertFalse(post.isExists(), "Topic still exists after delete: " + topic);
        }
        assertEquals(result.getOtherTopicsBefore(), result.getOtherTopicsAfter(),
                "Non-whitelist topics changed during delete");
        assertEquals(result.isOfficialTopicBefore(), result.isOfficialTopicAfter(),
                "Official topic presence changed during delete");
        content.append(result.toSanitizedText());
    }

    private static String requireProperty(String name) {
        String value = System.getProperty(name);
        if (value == null || value.trim().isEmpty()) {
            throw new IllegalStateException("Required system property is missing: " + name);
        }
        return value.trim();
    }
}
