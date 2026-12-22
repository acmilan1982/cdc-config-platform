package com.bsoft.cdcconfig.largescreen.stats.kafka;

import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.Config;
import org.apache.kafka.clients.admin.CreateTopicsResult;
import org.apache.kafka.clients.admin.DeleteTopicsResult;
import org.apache.kafka.clients.admin.DescribeClusterResult;
import org.apache.kafka.clients.admin.DescribeConfigsResult;
import org.apache.kafka.clients.admin.DescribeTopicsResult;
import org.apache.kafka.clients.admin.ListTopicsResult;
import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.admin.TopicDescription;
import org.apache.kafka.common.KafkaFuture;
import org.apache.kafka.common.Node;
import org.apache.kafka.common.TopicPartitionInfo;
import org.apache.kafka.common.Uuid;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.errors.UnknownTopicOrPartitionException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * O2-A 第 5 项离线正反例：仅用模拟管理客户端与仓库外受限目录验证
 * Topic 创建凭证、精确名称、批准集群和实际 Topic ID 绑定；
 * 同名重建、凭证缺失/损坏/伪造、零 Topic ID、错误集群均被拒绝，
 * 不连接真实 Kafka，不创建或删除真实 Topic。
 */
class A03KafkaTopicOwnershipTest {

    private static final String TOPIC = A03TestMessages.APPROVED_TOPICS.get(0);
    private static final String OTHER_TOPIC = A03TestMessages.APPROVED_TOPICS.get(1);
    private static final Uuid TOPIC_ID = new Uuid(11L, 22L);
    private static final Uuid OTHER_ID = new Uuid(33L, 44L);

    @TempDir
    Path tempDir;

    @Test
    void credentialRoundTripIsCrossInstanceVerifiableAndStrict() throws Exception {
        Path dir = tempDir.resolve("ownership-roundtrip");
        A03KafkaTopicOwnership writer = new A03KafkaTopicOwnership(
                dir, A03TestMessages.APPROVED_CLUSTER_ID);
        A03KafkaTopicOwnership.TopicCredential credential =
                writer.recordCreated(TOPIC, TOPIC_ID.toString(), "run-20261222");
        assertEquals(TOPIC, credential.getTopic());
        assertEquals(TOPIC_ID.toString(), credential.getTopicId());
        assertEquals("run-20261222", credential.getRunId());
        assertNotNull(credential.getCreatedAt());
        assertTrue(writer.hasCredential(TOPIC));
        assertTrue(writer.hasCredential(TOPIC));
        assertFalse(writer.hasCredential(OTHER_TOPIC));
        assertEquals("rw-------", PosixFilePermissions.toString(
                Files.getPosixFilePermissions(writer.credentialFile(TOPIC))));

        // 跨进程模拟：新实例从同一受限目录读取并核对实际 Topic ID
        A03KafkaTopicOwnership reader = new A03KafkaTopicOwnership(
                dir, A03TestMessages.APPROVED_CLUSTER_ID);
        A03KafkaTopicOwnership.TopicCredential verified =
                reader.requireOwned(TOPIC, A03TestMessages.APPROVED_CLUSTER_ID,
                        TOPIC_ID.toString());
        assertEquals(credential.getTopicId(), verified.getTopicId());
        assertEquals(credential.getRunId(), verified.getRunId());

        assertThrows(IllegalArgumentException.class,
                () -> writer.recordCreated(TOPIC, null, "run-1"));
        assertThrows(IllegalArgumentException.class,
                () -> writer.recordCreated(TOPIC, "not-a-uuid", "run-1"));
        assertThrows(IllegalArgumentException.class,
                () -> writer.recordCreated(TOPIC, Uuid.ZERO_UUID.toString(), "run-1"));
        assertThrows(IllegalArgumentException.class,
                () -> writer.recordCreated("not-approved-topic", TOPIC_ID.toString(), "run-1"));
        assertThrows(IllegalArgumentException.class,
                () -> writer.recordCreated(TOPIC, TOPIC_ID.toString(), "run 1"));
        assertThrows(IllegalArgumentException.class,
                () -> new A03KafkaTopicOwnership(dir, "wrong-cluster"));

        assertThrows(IllegalStateException.class,
                () -> reader.requireOwned(TOPIC, "wrong-cluster", TOPIC_ID.toString()));
        assertThrows(IllegalStateException.class,
                () -> reader.requireOwned(TOPIC, A03TestMessages.APPROVED_CLUSTER_ID,
                        OTHER_ID.toString()));
        assertThrows(IllegalStateException.class,
                () -> reader.requireOwned(OTHER_TOPIC,
                        A03TestMessages.APPROVED_CLUSTER_ID, OTHER_ID.toString()));

        writer.clearCredential(TOPIC);
        assertFalse(writer.hasCredential(TOPIC));
        assertThrows(IllegalStateException.class,
                () -> reader.requireOwned(TOPIC, A03TestMessages.APPROVED_CLUSTER_ID,
                        TOPIC_ID.toString()));
    }

    @Test
    void tamperedOrMalformedCredentialFilesAreRejected() throws Exception {
        Path dir = tempDir.resolve("ownership-tamper");
        A03KafkaTopicOwnership ownership = new A03KafkaTopicOwnership(
                dir, A03TestMessages.APPROVED_CLUSTER_ID);
        Path file = ownership.credentialFile(TOPIC);

        String[] malformed = {
                "version=A03-TOPIC-OWNERSHIP-V1\nclusterId=" + A03TestMessages.APPROVED_CLUSTER_ID
                        + "\ntopic=" + TOPIC + "\ntopicId=" + TOPIC_ID
                        + "\nrunId=run-1\ncreatedAt=2026-12-22T00:00:00Z\nextra=1\n",
                "version=A03-TOPIC-OWNERSHIP-V1\nclusterId=" + A03TestMessages.APPROVED_CLUSTER_ID
                        + "\ntopic=" + TOPIC + "\ntopicId=" + TOPIC_ID
                        + "\nrunId=run-1\nrunId=run-2\ncreatedAt=2026-12-22T00:00:00Z\n",
                "version=A03-TOPIC-OWNERSHIP-V0\nclusterId=" + A03TestMessages.APPROVED_CLUSTER_ID
                        + "\ntopic=" + TOPIC + "\ntopicId=" + TOPIC_ID
                        + "\nrunId=run-1\ncreatedAt=2026-12-22T00:00:00Z\n",
                "version=A03-TOPIC-OWNERSHIP-V1\nclusterId=OTHERCLUSTER"
                        + "\ntopic=" + TOPIC + "\ntopicId=" + TOPIC_ID
                        + "\nrunId=run-1\ncreatedAt=2026-12-22T00:00:00Z\n",
                "version=A03-TOPIC-OWNERSHIP-V1\nclusterId=" + A03TestMessages.APPROVED_CLUSTER_ID
                        + "\ntopic=" + OTHER_TOPIC + "\ntopicId=" + TOPIC_ID
                        + "\nrunId=run-1\ncreatedAt=2026-12-22T00:00:00Z\n",
                "version=A03-TOPIC-OWNERSHIP-V1\nclusterId=" + A03TestMessages.APPROVED_CLUSTER_ID
                        + "\ntopic=" + TOPIC + "\ntopicId=" + Uuid.ZERO_UUID
                        + "\nrunId=run-1\ncreatedAt=2026-12-22T00:00:00Z\n",
                "version=A03-TOPIC-OWNERSHIP-V1\nclusterId=" + A03TestMessages.APPROVED_CLUSTER_ID
                        + "\ntopic=" + TOPIC + "\ntopicId=forged"
                        + "\nrunId=run-1\ncreatedAt=2026-12-22T00:00:00Z\n",
                "version=A03-TOPIC-OWNERSHIP-V1\nclusterId=" + A03TestMessages.APPROVED_CLUSTER_ID
                        + "\ntopic=" + TOPIC + "\ntopicId=" + TOPIC_ID
                        + "\nrunId=run-1\ncreatedAt=not-a-time\n",
                "version=A03-TOPIC-OWNERSHIP-V1\nclusterId=" + A03TestMessages.APPROVED_CLUSTER_ID
                        + "\ntopic=" + TOPIC + "\ntopicId=" + TOPIC_ID
                        + "\nrunId=run-1\n",
                "version=A03-TOPIC-OWNERSHIP-V1\n\nclusterId="
                        + A03TestMessages.APPROVED_CLUSTER_ID + "\ntopic=" + TOPIC
                        + "\ntopicId=" + TOPIC_ID + "\nrunId=run-1\n"
                        + "createdAt=2026-12-22T00:00:00Z\n"
        };
        for (String content : malformed) {
            A03ExternalConfigLoader.writeRestrictedFile(file, content);
            assertThrows(RuntimeException.class,
                    () -> ownership.requireOwned(TOPIC,
                            A03TestMessages.APPROVED_CLUSTER_ID, TOPIC_ID.toString()),
                    "Tampered credential must be rejected");
        }

        // 权限过宽的凭证文件必须被拒绝
        Files.write(file, validCredentialText(TOPIC, TOPIC_ID)
                .getBytes(StandardCharsets.UTF_8));
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-r--r--"));
        assertThrows(RuntimeException.class,
                () -> ownership.readCredential(TOPIC));
    }

    @Test
    void mockedAdminCreateWritesOwnershipAndRejectsZeroTopicId() throws Exception {
        FakeAdmin fake = new FakeAdmin();
        A03KafkaTopicOwnership ownership = new A03KafkaTopicOwnership(
                tempDir.resolve("ownership-create"), A03TestMessages.APPROVED_CLUSTER_ID);
        A03KafkaTopicAdmin admin = new A03KafkaTopicAdmin(fake.admin(), ownership);

        A03KafkaTopicAdmin.CreateResult result = admin.create();
        assertTrue(result.getErrors().isEmpty());
        assertEquals(A03TestMessages.APPROVED_TOPICS.size(), fake.createCalls.size());
        for (Collection<NewTopic> createCall : fake.createCalls) {
            assertEquals(1, createCall.size());
            NewTopic created = createCall.iterator().next();
            assertTrue(A03TestMessages.APPROVED_TOPICS.contains(created.name()));
        }
        for (String topic : A03TestMessages.APPROVED_TOPICS) {
            assertEquals("CREATED", result.getStatuses().get(topic));
            A03KafkaTopicAdmin.TopicMeta post = result.getPostDescribe().get(topic);
            assertNotNull(post.getTopicId());
            A03KafkaTopicOwnership.canonicalTopicId(post.getTopicId(), "create-test");
            assertTrue(ownership.hasCredential(topic));
            ownership.requireOwned(topic, A03TestMessages.APPROVED_CLUSTER_ID,
                    post.getTopicId());
        }

        FakeAdmin zeroFake = new FakeAdmin();
        zeroFake.zeroUuidOnCreate = true;
        A03KafkaTopicOwnership zeroOwnership = new A03KafkaTopicOwnership(
                tempDir.resolve("ownership-create-zero"),
                A03TestMessages.APPROVED_CLUSTER_ID);
        A03KafkaTopicAdmin zeroAdmin = new A03KafkaTopicAdmin(
                zeroFake.admin(), zeroOwnership);
        A03KafkaTopicAdmin.AdminOperationException zeroError =
                assertThrows(A03KafkaTopicAdmin.AdminOperationException.class, zeroAdmin::create);
        assertTrue(zeroError.getMessage().contains("Zero/empty actual topicId"));
        for (String topic : A03TestMessages.APPROVED_TOPICS) {
            assertFalse(zeroOwnership.hasCredential(topic));
        }
    }

    @Test
    void mockedAdminDeleteRequiresMatchingCredentialAndTopicId() throws Exception {
        String id0 = TOPIC_ID.toString();
        String id1 = OTHER_ID.toString();

        // 凭证缺失：拒绝删除且不得调用 deleteTopics
        FakeAdmin missingFake = new FakeAdmin();
        missingFake.putExisting(TOPIC, TOPIC_ID);
        missingFake.putExisting(OTHER_TOPIC, OTHER_ID);
        for (int i = 2; i < A03TestMessages.APPROVED_TOPICS.size(); i++) {
            missingFake.putExisting(A03TestMessages.APPROVED_TOPICS.get(i),
                    new Uuid(100L, i));
        }
        A03KafkaTopicOwnership missingOwnership = new A03KafkaTopicOwnership(
                tempDir.resolve("ownership-delete-missing"),
                A03TestMessages.APPROVED_CLUSTER_ID);
        A03KafkaTopicAdmin missingAdmin = new A03KafkaTopicAdmin(
                missingFake.admin(), missingOwnership);
        A03KafkaTopicAdmin.AdminOperationException missingError =
                assertThrows(A03KafkaTopicAdmin.AdminOperationException.class,
                        missingAdmin::delete);
        assertTrue(missingError.getMessage().contains("ownership rejected"));
        assertTrue(missingFake.deleteCalls.isEmpty(),
                "deleteTopics must not be called when ownership credential is missing");

        // 同名重建（Topic ID 变化）：拒绝删除且不得调用 deleteTopics
        FakeAdmin recreatedFake = new FakeAdmin();
        recreatedFake.putExisting(TOPIC, TOPIC_ID);
        recreatedFake.putExisting(OTHER_TOPIC, OTHER_ID);
        for (int i = 2; i < A03TestMessages.APPROVED_TOPICS.size(); i++) {
            recreatedFake.putExisting(A03TestMessages.APPROVED_TOPICS.get(i),
                    new Uuid(100L, i));
        }
        A03KafkaTopicOwnership recreatedOwnership = new A03KafkaTopicOwnership(
                tempDir.resolve("ownership-delete-recreated"),
                A03TestMessages.APPROVED_CLUSTER_ID);
        for (String topic : A03TestMessages.APPROVED_TOPICS) {
            recreatedOwnership.recordCreated(topic,
                    recreatedFake.topics.get(topic).id.toString(), "run-1");
        }
        recreatedFake.putExisting(TOPIC, new Uuid(999L, 888L));
        A03KafkaTopicAdmin recreatedAdmin = new A03KafkaTopicAdmin(
                recreatedFake.admin(), recreatedOwnership);
        A03KafkaTopicAdmin.AdminOperationException recreatedError =
                assertThrows(A03KafkaTopicAdmin.AdminOperationException.class,
                        recreatedAdmin::delete);
        assertTrue(recreatedError.getMessage().contains("same-name recreation"));
        assertTrue(recreatedFake.deleteCalls.isEmpty(),
                "deleteTopics must not be called after same-name recreation");

        // 正确凭证与 Topic ID：允许删除并清理凭证
        FakeAdmin okFake = new FakeAdmin();
        okFake.putExisting(TOPIC, TOPIC_ID);
        okFake.putExisting(OTHER_TOPIC, OTHER_ID);
        for (int i = 2; i < A03TestMessages.APPROVED_TOPICS.size(); i++) {
            okFake.putExisting(A03TestMessages.APPROVED_TOPICS.get(i),
                    new Uuid(100L, i));
        }
        A03KafkaTopicOwnership okOwnership = new A03KafkaTopicOwnership(
                tempDir.resolve("ownership-delete-ok"),
                A03TestMessages.APPROVED_CLUSTER_ID);
        for (String topic : A03TestMessages.APPROVED_TOPICS) {
            okOwnership.recordCreated(topic, okFake.topics.get(topic).id.toString(), "run-1");
        }
        A03KafkaTopicAdmin okAdmin = new A03KafkaTopicAdmin(okFake.admin(), okOwnership);
        A03KafkaTopicAdmin.DeleteResult deleteResult = okAdmin.delete();
        assertTrue(deleteResult.getErrors().isEmpty());
        assertEquals(1, okFake.deleteCalls.size());
        for (String topic : A03TestMessages.APPROVED_TOPICS) {
            assertEquals("DELETED", deleteResult.getStatuses().get(topic));
            assertFalse(okOwnership.hasCredential(topic));
            assertFalse(okFake.topics.containsKey(topic));
        }
        assertEquals(id0, TOPIC_ID.toString());
        assertEquals(id1, OTHER_ID.toString());
    }

    @Test
    void fixtureProducerVerifiesClusterActualTopicIdAndCredential() throws Exception {
        FakeAdmin fake = new FakeAdmin();
        fake.putExisting(TOPIC, TOPIC_ID);
        A03KafkaTopicOwnership ownership = new A03KafkaTopicOwnership(
                tempDir.resolve("ownership-producer"), A03TestMessages.APPROVED_CLUSTER_ID);
        ownership.recordCreated(TOPIC, TOPIC_ID.toString(), "run-1");
        A03FixtureProducer producer = new A03FixtureProducer(fake.admin(), ownership);
        producer.verifyTopicReady(TOPIC);

        // 同名重建后的 Topic ID 不匹配：发送前必须拒绝
        fake.putExisting(TOPIC, OTHER_ID);
        IllegalStateException recreated = assertThrows(IllegalStateException.class,
                () -> producer.verifyTopicReady(TOPIC));
        assertTrue(recreated.getMessage().contains("same-name recreation"));

        // 零 Topic ID：拒绝
        fake.putExisting(TOPIC, Uuid.ZERO_UUID);
        IllegalArgumentException zero = assertThrows(IllegalArgumentException.class,
                () -> producer.verifyTopicReady(TOPIC));
        assertTrue(zero.getMessage().contains("Zero/empty actual topicId"));

        // 凭证缺失：即使集群与形状正确也拒绝
        fake.putExisting(TOPIC, TOPIC_ID);
        A03KafkaTopicOwnership emptyOwnership = new A03KafkaTopicOwnership(
                tempDir.resolve("ownership-producer-empty"),
                A03TestMessages.APPROVED_CLUSTER_ID);
        A03FixtureProducer missingProducer = new A03FixtureProducer(
                fake.admin(), emptyOwnership);
        IllegalStateException missing = assertThrows(IllegalStateException.class,
                () -> missingProducer.verifyTopicReady(TOPIC));
        assertTrue(missing.getMessage().contains("credential missing"));

        // 错误集群：拒绝
        FakeAdmin wrongClusterFake = new FakeAdmin();
        wrongClusterFake.clusterId = "WrongClusterId123";
        wrongClusterFake.putExisting(TOPIC, TOPIC_ID);
        A03FixtureProducer wrongClusterProducer = new A03FixtureProducer(
                wrongClusterFake.admin(), ownership);
        IllegalStateException wrongCluster = assertThrows(IllegalStateException.class,
                () -> wrongClusterProducer.verifyTopicReady(TOPIC));
        assertTrue(wrongCluster.getMessage().contains("cluster id mismatch"));

        assertThrows(IllegalArgumentException.class,
                () -> producer.verifyTopicReady("not-approved-topic"));
    }

    private static String validCredentialText(String topic, Uuid topicId) {
        return "version=" + A03KafkaTopicOwnership.FORMAT_VERSION + "\n"
                + "clusterId=" + A03TestMessages.APPROVED_CLUSTER_ID + "\n"
                + "topic=" + topic + "\n"
                + "topicId=" + topicId + "\n"
                + "runId=run-1\n"
                + "createdAt=2026-12-22T00:00:00Z\n";
    }

    private static final class TopicState {
        private final String name;
        private Uuid id;

        private TopicState(String name, Uuid id) {
            this.name = name;
            this.id = id;
        }
    }

    private static final class FakeAdmin {
        private final Map<String, TopicState> topics = new LinkedHashMap<>();
        private final List<Collection<NewTopic>> createCalls = new ArrayList<>();
        private final List<Collection<String>> deleteCalls = new ArrayList<>();
        private final Admin mock = mock(Admin.class);
        private String clusterId = A03TestMessages.APPROVED_CLUSTER_ID;
        private int brokerCount = 1;
        private boolean zeroUuidOnCreate;
        private int uuidCounter;

        private FakeAdmin() {
            when(mock.describeCluster()).thenAnswer(invocation -> describeClusterResult());
            when(mock.describeTopics(anyCollection())).thenAnswer(invocation -> {
                Collection<String> names = invocation.getArgument(0);
                Map<String, KafkaFuture<TopicDescription>> map = new LinkedHashMap<>();
                for (String name : names) {
                    map.put(name, describeFuture(name));
                }
                DescribeTopicsResult result = mock(DescribeTopicsResult.class);
                when(result.topicNameValues()).thenReturn(map);
                return result;
            });
            when(mock.describeConfigs(anyCollection())).thenAnswer(invocation -> {
                Collection<ConfigResource> resources = invocation.getArgument(0);
                Map<ConfigResource, KafkaFuture<Config>> map = new LinkedHashMap<>();
                for (ConfigResource resource : resources) {
                    Config config = mock(Config.class);
                    when(config.entries()).thenReturn(Collections.emptyList());
                    map.put(resource, KafkaFuture.completedFuture(config));
                }
                DescribeConfigsResult result = mock(DescribeConfigsResult.class);
                when(result.values()).thenReturn(map);
                return result;
            });
            when(mock.listTopics()).thenAnswer(invocation -> {
                ListTopicsResult result = mock(ListTopicsResult.class);
                when(result.names()).thenReturn(
                        KafkaFuture.completedFuture(new TreeSet<>(topics.keySet())));
                return result;
            });
            when(mock.createTopics(anyCollection())).thenAnswer(invocation -> {
                Collection<NewTopic> requested = invocation.getArgument(0);
                createCalls.add(new ArrayList<>(requested));
                Map<String, KafkaFuture<Void>> values = new LinkedHashMap<>();
                for (NewTopic newTopic : requested) {
                    Uuid id = zeroUuidOnCreate
                            ? Uuid.ZERO_UUID : new Uuid(1L, ++uuidCounter);
                    topics.put(newTopic.name(), new TopicState(newTopic.name(), id));
                    values.put(newTopic.name(), KafkaFuture.completedFuture(null));
                }
                CreateTopicsResult result = mock(CreateTopicsResult.class);
                when(result.values()).thenReturn(values);
                return result;
            });
            when(mock.deleteTopics(anyCollection())).thenAnswer(invocation -> {
                Collection<String> names = invocation.getArgument(0);
                deleteCalls.add(new ArrayList<>(names));
                Map<String, KafkaFuture<Void>> values = new LinkedHashMap<>();
                for (String name : names) {
                    topics.remove(name);
                    values.put(name, KafkaFuture.completedFuture(null));
                }
                DeleteTopicsResult result = mock(DeleteTopicsResult.class);
                when(result.topicNameValues()).thenReturn(values);
                return result;
            });
        }

        private Admin admin() {
            return mock;
        }

        private void putExisting(String topic, Uuid id) {
            topics.put(topic, new TopicState(topic, id));
        }

        private DescribeClusterResult describeClusterResult() {
            DescribeClusterResult result = mock(DescribeClusterResult.class);
            when(result.clusterId()).thenReturn(KafkaFuture.completedFuture(clusterId));
            List<Node> nodes = new ArrayList<>();
            for (int i = 1; i <= brokerCount; i++) {
                nodes.add(new Node(i, "localhost", 9092));
            }
            when(result.nodes()).thenReturn(KafkaFuture.completedFuture(nodes));
            return result;
        }

        private KafkaFuture<TopicDescription> describeFuture(String name) {
            TopicState state = topics.get(name);
            if (state == null) {
                KafkaFuture<TopicDescription> failed = mock(KafkaFuture.class);
                try {
                    when(failed.get(anyLong(), any(TimeUnit.class)))
                            .thenThrow(new ExecutionException(
                                    new UnknownTopicOrPartitionException("missing")));
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
                return failed;
            }
            Node node = new Node(1, "localhost", 9092);
            TopicPartitionInfo partition = new TopicPartitionInfo(0, node,
                    Collections.singletonList(node), Collections.singletonList(node));
            TopicDescription description = new TopicDescription(name, false,
                    Collections.singletonList(partition), Collections.emptySet(), state.id);
            return KafkaFuture.completedFuture(description);
        }
    }
}
