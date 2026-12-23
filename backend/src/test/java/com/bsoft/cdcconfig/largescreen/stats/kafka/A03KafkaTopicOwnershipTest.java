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
import org.apache.kafka.common.TopicCollection;
import org.apache.kafka.common.TopicPartitionInfo;
import org.apache.kafka.common.Uuid;
import org.apache.kafka.common.config.ConfigResource;
import org.apache.kafka.common.errors.UnknownTopicOrPartitionException;
import org.apache.kafka.common.errors.UnsupportedVersionException;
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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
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
 * Topic 创建凭证、精确名称、批准集群、显式本轮归属 ID 与实际 Topic ID 绑定；
 * 同名重建、凭证缺失/冲突/损坏/伪造、旧轮次、错误集群、替换对象与
 * 不支持按 ID 删除均被拒绝，且不降级为按名删除、不连接真实 Kafka。
 */
class A03KafkaTopicOwnershipTest {

    private static final String TOPIC = A03TestMessages.APPROVED_TOPICS.get(0);
    private static final String OTHER_TOPIC = A03TestMessages.APPROVED_TOPICS.get(1);
    private static final Uuid TOPIC_ID = new Uuid(11L, 22L);
    private static final Uuid OTHER_ID = new Uuid(33L, 44L);
    private static final String RUN_ID = "run-20261222";

    @TempDir
    Path tempDir;

    @Test
    void credentialRoundTripIsCrossInstanceVerifiableAndStrict() throws Exception {
        Path dir = tempDir.resolve("ownership-roundtrip");
        A03KafkaTopicOwnership writer = new A03KafkaTopicOwnership(
                dir, A03TestMessages.APPROVED_CLUSTER_ID, RUN_ID);
        A03KafkaTopicOwnership.TopicCredential credential =
                writer.recordCreated(TOPIC, TOPIC_ID.toString());
        assertEquals(TOPIC, credential.getTopic());
        assertEquals(TOPIC_ID.toString(), credential.getTopicId());
        assertEquals(RUN_ID, credential.getRunId());
        assertNotNull(credential.getCreatedAt());
        assertTrue(writer.hasCredential(TOPIC));
        assertTrue(writer.hasCredential(TOPIC));
        assertFalse(writer.hasCredential(OTHER_TOPIC));
        assertEquals("rw-------", PosixFilePermissions.toString(
                Files.getPosixFilePermissions(writer.credentialFile(TOPIC))));

        // 跨进程模拟：新实例从同一受限目录与同一显式轮次读取并核对实际 Topic ID
        A03KafkaTopicOwnership reader = new A03KafkaTopicOwnership(
                dir, A03TestMessages.APPROVED_CLUSTER_ID, RUN_ID);
        A03KafkaTopicOwnership.TopicCredential verified =
                reader.requireOwned(TOPIC, A03TestMessages.APPROVED_CLUSTER_ID,
                        TOPIC_ID.toString());
        assertEquals(credential.getTopicId(), verified.getTopicId());
        assertEquals(credential.getRunId(), verified.getRunId());

        // 已存在凭证时登记创建必须拒绝冲突且不覆盖原凭证
        IllegalStateException conflict = assertThrows(IllegalStateException.class,
                () -> writer.recordCreated(TOPIC, OTHER_ID.toString()));
        assertTrue(conflict.getMessage().contains("conflict"));
        assertEquals(TOPIC_ID.toString(), reader.readCredential(TOPIC).getTopicId());

        assertThrows(IllegalArgumentException.class,
                () -> writer.recordCreated(TOPIC, null));
        assertThrows(IllegalArgumentException.class,
                () -> writer.recordCreated(TOPIC, "not-a-uuid"));
        assertThrows(IllegalArgumentException.class,
                () -> writer.recordCreated(TOPIC, Uuid.ZERO_UUID.toString()));
        assertThrows(IllegalArgumentException.class,
                () -> writer.recordCreated("not-approved-topic", TOPIC_ID.toString()));
        assertThrows(IllegalArgumentException.class,
                () -> new A03KafkaTopicOwnership(dir, "wrong-cluster", RUN_ID));
        assertThrows(IllegalArgumentException.class,
                () -> new A03KafkaTopicOwnership(dir, A03TestMessages.APPROVED_CLUSTER_ID,
                        "run 1"));
        assertThrows(IllegalArgumentException.class,
                () -> new A03KafkaTopicOwnership(dir, A03TestMessages.APPROVED_CLUSTER_ID,
                        ""));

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
        assertThrows(IllegalStateException.class, () -> writer.clearCredential(TOPIC));
    }

    @Test
    void staleRoundAndDifferentDirectoryCredentialsAreRejected() throws Exception {
        Path dirA = tempDir.resolve("ownership-stale-a");
        Path dirB = tempDir.resolve("ownership-stale-b");
        A03KafkaTopicOwnership writer = new A03KafkaTopicOwnership(
                dirA, A03TestMessages.APPROVED_CLUSTER_ID, "round-2");
        writer.recordCreated(TOPIC, TOPIC_ID.toString());

        // 旧轮次凭证：使用、清理均拒绝，且凭证不会被删除
        A03KafkaTopicOwnership stale = new A03KafkaTopicOwnership(
                dirA, A03TestMessages.APPROVED_CLUSTER_ID, "round-1");
        IllegalStateException staleRead = assertThrows(IllegalStateException.class,
                () -> stale.requireOwned(TOPIC, A03TestMessages.APPROVED_CLUSTER_ID,
                        TOPIC_ID.toString()));
        assertTrue(staleRead.getMessage().contains("another run"));
        IllegalStateException staleCleanup = assertThrows(IllegalStateException.class,
                () -> stale.clearCredential(TOPIC));
        assertTrue(staleCleanup.getMessage().contains("another run"));
        assertTrue(writer.hasCredential(TOPIC));
        assertEquals("round-2", writer.readCredential(TOPIC).getRunId());

        // 不同目录：同一显式轮次也不能使用另一目录的凭证
        A03KafkaTopicOwnership otherDir = new A03KafkaTopicOwnership(
                dirB, A03TestMessages.APPROVED_CLUSTER_ID, "round-2");
        IllegalStateException missing = assertThrows(IllegalStateException.class,
                () -> otherDir.requireOwned(TOPIC, A03TestMessages.APPROVED_CLUSTER_ID,
                        TOPIC_ID.toString()));
        assertTrue(missing.getMessage().contains("credential missing"));
        assertFalse(otherDir.hasCredential(TOPIC));
        assertThrows(IllegalStateException.class, () -> otherDir.clearCredential(TOPIC));
    }

    @Test
    void ownershipResolutionSharesDirectoryAndExplicitRunIdAcrossProcesses() throws Exception {
        String oldDir = System.getProperty(A03KafkaTopicOwnership.OWNERSHIP_DIR_PROPERTY);
        String oldRun = System.getProperty(A03KafkaTopicOwnership.OWNERSHIP_RUN_ID_PROPERTY);
        try {
            System.clearProperty(A03KafkaTopicOwnership.OWNERSHIP_DIR_PROPERTY);
            System.clearProperty(A03KafkaTopicOwnership.OWNERSHIP_RUN_ID_PROPERTY);
            Path evidenceA = tempDir.resolve("evidence-process-a");
            Path evidenceB = tempDir.resolve("evidence-process-b");
            Files.createDirectories(evidenceA);
            Files.createDirectories(evidenceB);

            assertEquals(evidenceA.resolve("topic-ownership").toAbsolutePath().normalize(),
                    A03KafkaTopicOwnership.resolveDirectory(evidenceA));
            assertNotEquals(A03KafkaTopicOwnership.resolveDirectory(evidenceA),
                    A03KafkaTopicOwnership.resolveDirectory(evidenceB));
            assertThrows(IllegalStateException.class, A03KafkaTopicOwnership::resolveRunId);
            assertThrows(IllegalStateException.class,
                    () -> A03KafkaTopicOwnership.resolve(evidenceA));

            Path shared = tempDir.resolve("shared-ownership");
            System.setProperty(A03KafkaTopicOwnership.OWNERSHIP_DIR_PROPERTY,
                    " " + shared + " ");
            System.setProperty(A03KafkaTopicOwnership.OWNERSHIP_RUN_ID_PROPERTY,
                    " shared-round-1 ");
            assertEquals(shared.toAbsolutePath().normalize(),
                    A03KafkaTopicOwnership.resolveDirectory(evidenceA));
            assertEquals(shared.toAbsolutePath().normalize(),
                    A03KafkaTopicOwnership.resolveDirectory(evidenceB));

            A03KafkaTopicOwnership processA = A03KafkaTopicOwnership.resolve(evidenceA);
            A03KafkaTopicOwnership processB = A03KafkaTopicOwnership.resolve(evidenceB);
            assertEquals("shared-round-1", processA.getRunId());
            assertEquals(processA.getDirectory(), processB.getDirectory());
            assertEquals(processA.getRunId(), processB.getRunId());

            processA.recordCreated(TOPIC, TOPIC_ID.toString());
            A03KafkaTopicOwnership.TopicCredential sharedCredential =
                    processB.requireOwned(TOPIC, A03TestMessages.APPROVED_CLUSTER_ID,
                            TOPIC_ID.toString());
            assertEquals("shared-round-1", sharedCredential.getRunId());

            System.setProperty(A03KafkaTopicOwnership.OWNERSHIP_RUN_ID_PROPERTY, "bad round!");
            assertThrows(IllegalArgumentException.class,
                    A03KafkaTopicOwnership::resolveRunId);
        } finally {
            restoreProperty(A03KafkaTopicOwnership.OWNERSHIP_DIR_PROPERTY, oldDir);
            restoreProperty(A03KafkaTopicOwnership.OWNERSHIP_RUN_ID_PROPERTY, oldRun);
        }
    }

    @Test
    void tamperedOrMalformedCredentialFilesAreRejected() throws Exception {
        Path dir = tempDir.resolve("ownership-tamper");
        A03KafkaTopicOwnership ownership = new A03KafkaTopicOwnership(
                dir, A03TestMessages.APPROVED_CLUSTER_ID, "run-1");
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

        // 格式正确但属于旧轮次的凭证文件也必须拒绝
        A03ExternalConfigLoader.writeRestrictedFile(file,
                validCredentialText(TOPIC, TOPIC_ID, "old-run"));
        IllegalStateException oldRound = assertThrows(IllegalStateException.class,
                () -> ownership.requireOwned(TOPIC,
                        A03TestMessages.APPROVED_CLUSTER_ID, TOPIC_ID.toString()));
        assertTrue(oldRound.getMessage().contains("another run"));

        // 权限过宽的凭证文件必须被拒绝
        Files.write(file, validCredentialText(TOPIC, TOPIC_ID, "run-1")
                .getBytes(StandardCharsets.UTF_8));
        Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rw-r--r--"));
        assertThrows(RuntimeException.class,
                () -> ownership.readCredential(TOPIC));
    }

    @Test
    void mockedAdminCreateWritesOwnershipAndRejectsZeroTopicId() throws Exception {
        FakeAdmin fake = new FakeAdmin();
        A03KafkaTopicOwnership ownership = new A03KafkaTopicOwnership(
                tempDir.resolve("ownership-create"), A03TestMessages.APPROVED_CLUSTER_ID,
                "round-create");
        A03KafkaTopicAdmin admin = new A03KafkaTopicAdmin(fake.admin(), ownership);

        A03KafkaTopicAdmin.CreateResult result = admin.create();
        assertTrue(result.getErrors().isEmpty());
        assertTrue(result.getUnconfirmedCreated().isEmpty(),
                "confirmed create must not report unconfirmed objects");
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
            assertEquals(post.getTopicId(), result.getCreateResponseTopicIds().get(topic),
                    "create response topicId must match described topicId for " + topic);
            assertTrue(ownership.hasCredential(topic));
            A03KafkaTopicOwnership.TopicCredential credential =
                    ownership.requireOwned(topic, A03TestMessages.APPROVED_CLUSTER_ID,
                            post.getTopicId());
            assertEquals("round-create", credential.getRunId());
        }

        // 存在旧凭证时的创建冲突：拒绝且不调用 createTopics
        FakeAdmin conflictFake = new FakeAdmin();
        A03KafkaTopicOwnership conflictOwnership = new A03KafkaTopicOwnership(
                tempDir.resolve("ownership-create-conflict"),
                A03TestMessages.APPROVED_CLUSTER_ID, "round-create");
        conflictOwnership.recordCreated(TOPIC, TOPIC_ID.toString());
        A03KafkaTopicAdmin conflictAdmin = new A03KafkaTopicAdmin(
                conflictFake.admin(), conflictOwnership);
        A03KafkaTopicAdmin.AdminOperationException conflictError =
                assertThrows(A03KafkaTopicAdmin.AdminOperationException.class,
                        conflictAdmin::create);
        assertTrue(conflictError.getMessage().contains("ownership credentials"));
        assertTrue(conflictFake.createCalls.isEmpty());
        assertEquals(TOPIC_ID.toString(), conflictOwnership.readCredential(TOPIC).getTopicId());

        // 已存在 Topic 时同样拒绝且不创建任何 Topic
        FakeAdmin existingFake = new FakeAdmin();
        existingFake.putExisting(TOPIC, TOPIC_ID);
        A03KafkaTopicOwnership existingOwnership = new A03KafkaTopicOwnership(
                tempDir.resolve("ownership-create-existing"),
                A03TestMessages.APPROVED_CLUSTER_ID, "round-create");
        A03KafkaTopicAdmin existingAdmin = new A03KafkaTopicAdmin(
                existingFake.admin(), existingOwnership);
        A03KafkaTopicAdmin.AdminOperationException existingError =
                assertThrows(A03KafkaTopicAdmin.AdminOperationException.class,
                        existingAdmin::create);
        assertTrue(existingError.getMessage().contains("existing topics"));
        assertTrue(existingFake.createCalls.isEmpty());

        FakeAdmin zeroFake = new FakeAdmin();
        zeroFake.zeroUuidOnCreate = true;
        A03KafkaTopicOwnership zeroOwnership = new A03KafkaTopicOwnership(
                tempDir.resolve("ownership-create-zero"),
                A03TestMessages.APPROVED_CLUSTER_ID, "round-create");
        A03KafkaTopicAdmin zeroAdmin = new A03KafkaTopicAdmin(
                zeroFake.admin(), zeroOwnership);
        A03KafkaTopicAdmin.AdminOperationException zeroError =
                assertThrows(A03KafkaTopicAdmin.AdminOperationException.class, zeroAdmin::create);
        assertTrue(zeroError.getMessage().contains("Zero/empty actual topicId"));
        assertTrue(zeroError.getSanitizedDetails().contains("unconfirmedCreated=["));
        assertTrue(zeroFake.deleteCalls.isEmpty(), "zero topicId must not trigger delete-by-name");
        assertTrue(zeroFake.deleteByIdCalls.isEmpty(),
                "zero topicId must not trigger delete-by-id");
        for (String topic : A03TestMessages.APPROVED_TOPICS) {
            assertFalse(zeroOwnership.hasCredential(topic));
        }
    }

    @Test
    void mockedAdminCreateRequiresResponseTopicIdAndRejectsUnconfirmedObjects()
            throws Exception {
        // 创建响应 topicId 不可取（访问器返回 null）：失败、不登记凭证、不自动清理
        FakeAdmin missingFake = new FakeAdmin();
        missingFake.missingTopicIdAccessor = true;
        A03KafkaTopicOwnership missingOwnership = new A03KafkaTopicOwnership(
                tempDir.resolve("ownership-create-missing"),
                A03TestMessages.APPROVED_CLUSTER_ID, "round-create");
        A03KafkaTopicAdmin missingAdmin = new A03KafkaTopicAdmin(
                missingFake.admin(), missingOwnership);
        A03KafkaTopicAdmin.AdminOperationException missingError =
                assertThrows(A03KafkaTopicAdmin.AdminOperationException.class,
                        missingAdmin::create);
        assertTrue(missingError.getMessage().contains(
                "create response topicId rejected (MISSING)"), missingError.getMessage());
        assertTrue(missingError.getSanitizedDetails().contains("topicId=MISSING"));
        assertTrue(missingError.getSanitizedDetails().contains("unconfirmedCreated=["));
        assertEquals(A03TestMessages.APPROVED_TOPICS.size(), missingFake.topics.size(),
                "created objects must remain for manual handling");
        assertTrue(missingFake.deleteCalls.isEmpty(),
                "missing response topicId must not trigger delete-by-name");
        assertTrue(missingFake.deleteByIdCalls.isEmpty(),
                "missing response topicId must not trigger automatic cleanup");
        for (String topic : A03TestMessages.APPROVED_TOPICS) {
            assertFalse(missingOwnership.hasCredential(topic),
                    "unconfirmed topic must not get credential: " + topic);
        }

        // 创建响应 topicId 值为 null：同样视作缺失并失败
        FakeAdmin nullIdFake = new FakeAdmin();
        nullIdFake.nullTopicIdOnCreate = true;
        A03KafkaTopicOwnership nullIdOwnership = new A03KafkaTopicOwnership(
                tempDir.resolve("ownership-create-null-id"),
                A03TestMessages.APPROVED_CLUSTER_ID, "round-create");
        A03KafkaTopicAdmin nullIdAdmin = new A03KafkaTopicAdmin(
                nullIdFake.admin(), nullIdOwnership);
        A03KafkaTopicAdmin.AdminOperationException nullIdError =
                assertThrows(A03KafkaTopicAdmin.AdminOperationException.class,
                        nullIdAdmin::create);
        assertTrue(nullIdError.getMessage().contains(
                "create response topicId rejected (MISSING)"), nullIdError.getMessage());
        assertTrue(nullIdFake.deleteByIdCalls.isEmpty());
        for (String topic : A03TestMessages.APPROVED_TOPICS) {
            assertFalse(nullIdOwnership.hasCredential(topic));
        }

        // 创建响应 topicId 无法读取：失败且不登记凭证
        FakeAdmin unreadableFake = new FakeAdmin();
        unreadableFake.unreadableTopicId = true;
        A03KafkaTopicOwnership unreadableOwnership = new A03KafkaTopicOwnership(
                tempDir.resolve("ownership-create-unreadable"),
                A03TestMessages.APPROVED_CLUSTER_ID, "round-create");
        A03KafkaTopicAdmin unreadableAdmin = new A03KafkaTopicAdmin(
                unreadableFake.admin(), unreadableOwnership);
        A03KafkaTopicAdmin.AdminOperationException unreadableError =
                assertThrows(A03KafkaTopicAdmin.AdminOperationException.class,
                        unreadableAdmin::create);
        assertTrue(unreadableError.getMessage().contains(
                "create response topicId rejected (UNREADABLE:IllegalStateException)"),
                unreadableError.getMessage());
        assertTrue(unreadableFake.deleteByIdCalls.isEmpty());
        for (String topic : A03TestMessages.APPROVED_TOPICS) {
            assertFalse(unreadableOwnership.hasCredential(topic));
        }

        // 创建响应 topicId 不受支持：失败且不登记凭证
        FakeAdmin unsupportedFake = new FakeAdmin();
        unsupportedFake.failedTopicIdFuture = true;
        A03KafkaTopicOwnership unsupportedOwnership = new A03KafkaTopicOwnership(
                tempDir.resolve("ownership-create-unsupported"),
                A03TestMessages.APPROVED_CLUSTER_ID, "round-create");
        A03KafkaTopicAdmin unsupportedAdmin = new A03KafkaTopicAdmin(
                unsupportedFake.admin(), unsupportedOwnership);
        A03KafkaTopicAdmin.AdminOperationException unsupportedError =
                assertThrows(A03KafkaTopicAdmin.AdminOperationException.class,
                        unsupportedAdmin::create);
        assertTrue(unsupportedError.getMessage().contains(
                "create response topicId rejected (UNSUPPORTED)"),
                unsupportedError.getMessage());
        assertTrue(unsupportedFake.deleteByIdCalls.isEmpty());
        for (String topic : A03TestMessages.APPROVED_TOPICS) {
            assertFalse(unsupportedOwnership.hasCredential(topic));
        }

        // 创建后同名替换：查询到的 ID 与创建响应 ID 不一致，错误对象不得获得凭证
        // 也不得被按名称或按 ID 删除，其他匹配对象仍按响应 ID 登记
        FakeAdmin replaceFake = new FakeAdmin();
        replaceFake.postCreateReplaceTopic = TOPIC;
        Uuid replacementId = new Uuid(777L, 888L);
        replaceFake.postCreateReplacementId = replacementId;
        A03KafkaTopicOwnership replaceOwnership = new A03KafkaTopicOwnership(
                tempDir.resolve("ownership-create-replaced"),
                A03TestMessages.APPROVED_CLUSTER_ID, "round-create");
        A03KafkaTopicAdmin replaceAdmin = new A03KafkaTopicAdmin(
                replaceFake.admin(), replaceOwnership);
        A03KafkaTopicAdmin.AdminOperationException replaceError =
                assertThrows(A03KafkaTopicAdmin.AdminOperationException.class,
                        replaceAdmin::create);
        assertTrue(replaceError.getMessage().contains("possible same-name replacement"),
                replaceError.getMessage());
        assertTrue(replaceError.getSanitizedDetails().contains("unconfirmedCreated=[" + TOPIC + "]"));
        assertTrue(replaceFake.deleteCalls.isEmpty(),
                "unconfirmed object must not be deleted by name");
        assertTrue(replaceFake.deleteByIdCalls.isEmpty(),
                "unconfirmed object must not be deleted by id during create");
        assertEquals(replacementId, replaceFake.topics.get(TOPIC).id,
                "replacement object must remain for manual handling");
        assertFalse(replaceOwnership.hasCredential(TOPIC),
                "replacement object must not get credential");
        assertThrows(RuntimeException.class,
                () -> replaceOwnership.requireOwned(TOPIC,
                        A03TestMessages.APPROVED_CLUSTER_ID, replacementId.toString()));
        for (int i = 1; i < A03TestMessages.APPROVED_TOPICS.size(); i++) {
            String topic = A03TestMessages.APPROVED_TOPICS.get(i);
            assertTrue(replaceOwnership.hasCredential(topic),
                    "confirmed matching topic must be registered: " + topic);
            assertEquals(replaceFake.topics.get(topic).id.toString(),
                    replaceOwnership.readCredential(topic).getTopicId());
        }

        // 无凭证的替换对象不能被后续 delete 操作波及
        replaceError = assertThrows(A03KafkaTopicAdmin.AdminOperationException.class,
                replaceAdmin::delete);
        assertTrue(replaceError.getMessage().contains("ownership rejected"));
        assertTrue(replaceFake.deleteCalls.isEmpty(),
                "delete by name must not be attempted for unconfirmed object");
        assertTrue(replaceFake.deleteByIdCalls.isEmpty(),
                "delete by id must not be attempted when an object lacks credential");
        assertEquals(replacementId, replaceFake.topics.get(TOPIC).id);
        for (String topic : A03TestMessages.APPROVED_TOPICS) {
            assertTrue(replaceFake.topics.containsKey(topic),
                    "no object may be removed during failed delete");
        }
    }

    @Test
    void mockedAdminDeleteRequiresMatchingCredentialAndTopicId() throws Exception {
        // 凭证缺失：拒绝删除且不得调用任何 deleteTopics
        FakeAdmin missingFake = populatedFake();
        A03KafkaTopicOwnership missingOwnership = new A03KafkaTopicOwnership(
                tempDir.resolve("ownership-delete-missing"),
                A03TestMessages.APPROVED_CLUSTER_ID, "run-1");
        A03KafkaTopicAdmin missingAdmin = new A03KafkaTopicAdmin(
                missingFake.admin(), missingOwnership);
        A03KafkaTopicAdmin.AdminOperationException missingError =
                assertThrows(A03KafkaTopicAdmin.AdminOperationException.class,
                        missingAdmin::delete);
        assertTrue(missingError.getMessage().contains("ownership rejected"));
        assertTrue(missingFake.deleteCalls.isEmpty(),
                "deleteTopics by name must not be called when credential is missing");
        assertTrue(missingFake.deleteByIdCalls.isEmpty(),
                "deleteTopics by topic ID must not be called when credential is missing");

        // 同名重建（Topic ID 变化）：拒绝删除且不得调用任何 deleteTopics
        FakeAdmin recreatedFake = populatedFake();
        A03KafkaTopicOwnership recreatedOwnership = new A03KafkaTopicOwnership(
                tempDir.resolve("ownership-delete-recreated"),
                A03TestMessages.APPROVED_CLUSTER_ID, "run-1");
        recordAllCredentials(recreatedOwnership, recreatedFake);
        recreatedFake.putExisting(TOPIC, new Uuid(999L, 888L));
        A03KafkaTopicAdmin recreatedAdmin = new A03KafkaTopicAdmin(
                recreatedFake.admin(), recreatedOwnership);
        A03KafkaTopicAdmin.AdminOperationException recreatedError =
                assertThrows(A03KafkaTopicAdmin.AdminOperationException.class,
                        recreatedAdmin::delete);
        assertTrue(recreatedError.getMessage().contains("same-name recreation"));
        assertTrue(recreatedFake.deleteCalls.isEmpty(),
                "deleteTopics by name must not be called after same-name recreation");
        assertTrue(recreatedFake.deleteByIdCalls.isEmpty(),
                "deleteTopics by topic ID must not be called after same-name recreation");

        // 正确凭证与 Topic ID：按核验后的 Topic ID 删除并清理本轮凭证
        FakeAdmin okFake = populatedFake();
        A03KafkaTopicOwnership okOwnership = new A03KafkaTopicOwnership(
                tempDir.resolve("ownership-delete-ok"),
                A03TestMessages.APPROVED_CLUSTER_ID, "run-1");
        recordAllCredentials(okOwnership, okFake);
        Map<String, String> expectedIds = new LinkedHashMap<>();
        for (String topic : A03TestMessages.APPROVED_TOPICS) {
            expectedIds.put(topic, okFake.topics.get(topic).id.toString());
        }
        A03KafkaTopicAdmin okAdmin = new A03KafkaTopicAdmin(okFake.admin(), okOwnership);
        A03KafkaTopicAdmin.DeleteResult deleteResult = okAdmin.delete();
        assertTrue(deleteResult.getErrors().isEmpty());
        assertTrue(deleteResult.isDeleteById());
        assertEquals(expectedIds, deleteResult.getVerifiedTopicIds());
        assertTrue(okFake.deleteCalls.isEmpty(),
                "deleteTopics by name must never be used");
        assertEquals(1, okFake.deleteByIdCalls.size());
        List<Uuid> requested = okFake.deleteByIdCalls.get(0);
        assertEquals(A03TestMessages.APPROVED_TOPICS.size(), requested.size());
        for (String topic : A03TestMessages.APPROVED_TOPICS) {
            assertEquals("DELETED", deleteResult.getStatuses().get(topic));
            assertTrue(requested.contains(Uuid.fromString(expectedIds.get(topic))),
                    "Delete request must target verified topicId for " + topic);
            assertFalse(okOwnership.hasCredential(topic));
            assertFalse(okFake.topics.containsKey(topic));
        }
    }

    @Test
    void mockedAdminDeleteRejectsStaleWrongClusterReplacementAndUnsupportedById() throws Exception {
        // 旧轮次凭证：即使集群/名称/形状正确也拒绝，无任何删除调用
        FakeAdmin staleFake = populatedFake();
        Path staleDir = tempDir.resolve("ownership-delete-stale");
        A03KafkaTopicOwnership oldRound = new A03KafkaTopicOwnership(
                staleDir, A03TestMessages.APPROVED_CLUSTER_ID, "run-old");
        recordAllCredentials(oldRound, staleFake);
        A03KafkaTopicOwnership newRound = new A03KafkaTopicOwnership(
                staleDir, A03TestMessages.APPROVED_CLUSTER_ID, "run-new");
        A03KafkaTopicAdmin staleAdmin = new A03KafkaTopicAdmin(
                staleFake.admin(), newRound);
        A03KafkaTopicAdmin.AdminOperationException staleError =
                assertThrows(A03KafkaTopicAdmin.AdminOperationException.class,
                        staleAdmin::delete);
        assertTrue(staleError.getMessage().contains("ownership rejected"));
        assertTrue(staleError.getSanitizedDetails().contains("another run"));
        assertTrue(staleFake.deleteCalls.isEmpty());
        assertTrue(staleFake.deleteByIdCalls.isEmpty());
        for (String topic : A03TestMessages.APPROVED_TOPICS) {
            assertTrue(staleFake.topics.containsKey(topic));
            assertTrue(newRound.hasCredential(topic));
        }

        // 错误集群：拒绝且无删除调用
        FakeAdmin wrongClusterFake = populatedFake();
        wrongClusterFake.clusterId = "WrongClusterId123";
        A03KafkaTopicOwnership wrongClusterOwnership = new A03KafkaTopicOwnership(
                tempDir.resolve("ownership-delete-wrong-cluster"),
                A03TestMessages.APPROVED_CLUSTER_ID, "run-1");
        recordAllCredentials(wrongClusterOwnership, wrongClusterFake);
        A03KafkaTopicAdmin wrongClusterAdmin = new A03KafkaTopicAdmin(
                wrongClusterFake.admin(), wrongClusterOwnership);
        A03KafkaTopicAdmin.AdminOperationException clusterError =
                assertThrows(A03KafkaTopicAdmin.AdminOperationException.class,
                        wrongClusterAdmin::delete);
        assertTrue(clusterError.getMessage().contains("cluster id mismatch"));
        assertTrue(wrongClusterFake.deleteCalls.isEmpty());
        assertTrue(wrongClusterFake.deleteByIdCalls.isEmpty());
        for (String topic : A03TestMessages.APPROVED_TOPICS) {
            assertTrue(wrongClusterFake.topics.containsKey(topic));
            assertTrue(wrongClusterOwnership.hasCredential(topic));
        }

        // 核验后同名换对象：删除请求只含核验过的旧 ID，不得指向替换对象
        FakeAdmin replaceFake = populatedFake();
        A03KafkaTopicOwnership replaceOwnership = new A03KafkaTopicOwnership(
                tempDir.resolve("ownership-delete-replace"),
                A03TestMessages.APPROVED_CLUSTER_ID, "run-1");
        recordAllCredentials(replaceOwnership, replaceFake);
        Map<String, Uuid> verifiedOldIds = new LinkedHashMap<>();
        for (String topic : A03TestMessages.APPROVED_TOPICS) {
            verifiedOldIds.put(topic, replaceFake.topics.get(topic).id);
        }
        Uuid replacementId = new Uuid(777L, 888L);
        replaceFake.beforeDeleteById = () -> replaceFake.putExisting(TOPIC, replacementId);
        A03KafkaTopicAdmin replaceAdmin = new A03KafkaTopicAdmin(
                replaceFake.admin(), replaceOwnership);
        A03KafkaTopicAdmin.AdminOperationException replaceError =
                assertThrows(A03KafkaTopicAdmin.AdminOperationException.class,
                        replaceAdmin::delete);
        assertTrue(replaceError.getMessage().contains("did not complete"));
        assertTrue(replaceError.getSanitizedDetails().contains("possible replacement"));
        assertTrue(replaceFake.deleteCalls.isEmpty(),
                "deleteTopics by name must not be called for replacement scenario");
        assertEquals(1, replaceFake.deleteByIdCalls.size());
        List<Uuid> requestedIds = replaceFake.deleteByIdCalls.get(0);
        assertEquals(A03TestMessages.APPROVED_TOPICS.size(), requestedIds.size());
        assertFalse(requestedIds.contains(replacementId),
                "Delete request must never target the replacement object");
        for (String topic : A03TestMessages.APPROVED_TOPICS) {
            assertTrue(requestedIds.contains(verifiedOldIds.get(topic)),
                    "Delete request must target verified old topicId for " + topic);
        }
        assertEquals(replacementId, replaceFake.topics.get(TOPIC).id);
        assertTrue(replaceOwnership.hasCredential(TOPIC),
                "Replacement object must not lose its ownership guard");
        assertThrows(IllegalStateException.class,
                () -> replaceOwnership.requireOwned(TOPIC,
                        A03TestMessages.APPROVED_CLUSTER_ID, replacementId.toString()));
        for (int i = 1; i < A03TestMessages.APPROVED_TOPICS.size(); i++) {
            String topic = A03TestMessages.APPROVED_TOPICS.get(i);
            assertFalse(replaceFake.topics.containsKey(topic));
            assertFalse(replaceOwnership.hasCredential(topic));
        }

        // 客户端/服务端不支持按 Topic ID 删除：停止并说明，不降级按名删除
        FakeAdmin unsupportedSyncFake = populatedFake();
        A03KafkaTopicOwnership unsupportedSyncOwnership = new A03KafkaTopicOwnership(
                tempDir.resolve("ownership-delete-unsupported-sync"),
                A03TestMessages.APPROVED_CLUSTER_ID, "run-1");
        recordAllCredentials(unsupportedSyncOwnership, unsupportedSyncFake);
        unsupportedSyncFake.unsupportedDeleteById = true;
        A03KafkaTopicAdmin unsupportedSyncAdmin = new A03KafkaTopicAdmin(
                unsupportedSyncFake.admin(), unsupportedSyncOwnership);
        A03KafkaTopicAdmin.AdminOperationException syncError =
                assertThrows(A03KafkaTopicAdmin.AdminOperationException.class,
                        unsupportedSyncAdmin::delete);
        assertTrue(syncError.getMessage().contains("not supported"));
        assertTrue(syncError.getSanitizedDetails().contains("no name-based fallback"));
        assertTrue(unsupportedSyncFake.deleteCalls.isEmpty());
        assertTrue(unsupportedSyncFake.deleteByIdCalls.size() <= 1);
        for (String topic : A03TestMessages.APPROVED_TOPICS) {
            assertTrue(unsupportedSyncFake.topics.containsKey(topic));
            assertTrue(unsupportedSyncOwnership.hasCredential(topic));
        }

        FakeAdmin unsupportedFutureFake = populatedFake();
        A03KafkaTopicOwnership unsupportedFutureOwnership = new A03KafkaTopicOwnership(
                tempDir.resolve("ownership-delete-unsupported-future"),
                A03TestMessages.APPROVED_CLUSTER_ID, "run-1");
        recordAllCredentials(unsupportedFutureOwnership, unsupportedFutureFake);
        unsupportedFutureFake.unsupportedDeleteByIdFuture = true;
        A03KafkaTopicAdmin unsupportedFutureAdmin = new A03KafkaTopicAdmin(
                unsupportedFutureFake.admin(), unsupportedFutureOwnership);
        A03KafkaTopicAdmin.AdminOperationException futureError =
                assertThrows(A03KafkaTopicAdmin.AdminOperationException.class,
                        unsupportedFutureAdmin::delete);
        assertTrue(futureError.getSanitizedDetails().contains("no name-based fallback"));
        assertTrue(unsupportedFutureFake.deleteCalls.isEmpty());
        assertEquals(1, unsupportedFutureFake.deleteByIdCalls.size());
        for (String topic : A03TestMessages.APPROVED_TOPICS) {
            assertTrue(unsupportedFutureFake.topics.containsKey(topic));
            assertTrue(unsupportedFutureOwnership.hasCredential(topic));
        }
    }

    @Test
    void fixtureProducerVerifiesClusterActualTopicIdAndCredential() throws Exception {
        FakeAdmin fake = new FakeAdmin();
        fake.putExisting(TOPIC, TOPIC_ID);
        Path dir = tempDir.resolve("ownership-producer");
        A03KafkaTopicOwnership ownership = new A03KafkaTopicOwnership(
                dir, A03TestMessages.APPROVED_CLUSTER_ID, "run-1");
        ownership.recordCreated(TOPIC, TOPIC_ID.toString());
        A03FixtureProducer producer = new A03FixtureProducer(fake.admin(), ownership);
        producer.verifyTopicReady(TOPIC);

        // 同名重建后的 Topic ID 不匹配：发送前必须拒绝
        fake.putExisting(TOPIC, OTHER_ID);
        IllegalStateException recreated = assertThrows(IllegalStateException.class,
                () -> producer.verifyTopicReady(TOPIC));
        assertTrue(recreated.getMessage().contains("same-name recreation"));

        // 旧轮次凭证：拒绝
        A03KafkaTopicOwnership staleOwnership = new A03KafkaTopicOwnership(
                dir, A03TestMessages.APPROVED_CLUSTER_ID, "run-2");
        A03FixtureProducer staleProducer = new A03FixtureProducer(
                fake.admin(), staleOwnership);
        fake.putExisting(TOPIC, TOPIC_ID);
        IllegalStateException stale = assertThrows(IllegalStateException.class,
                () -> staleProducer.verifyTopicReady(TOPIC));
        assertTrue(stale.getMessage().contains("another run"));

        // 零 Topic ID：拒绝
        fake.putExisting(TOPIC, Uuid.ZERO_UUID);
        IllegalArgumentException zero = assertThrows(IllegalArgumentException.class,
                () -> producer.verifyTopicReady(TOPIC));
        assertTrue(zero.getMessage().contains("Zero/empty actual topicId"));

        // 凭证缺失：即使集群与形状正确也拒绝
        fake.putExisting(TOPIC, TOPIC_ID);
        A03KafkaTopicOwnership emptyOwnership = new A03KafkaTopicOwnership(
                tempDir.resolve("ownership-producer-empty"),
                A03TestMessages.APPROVED_CLUSTER_ID, "run-1");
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

    private static FakeAdmin populatedFake() {
        FakeAdmin fake = new FakeAdmin();
        fake.putExisting(TOPIC, TOPIC_ID);
        fake.putExisting(OTHER_TOPIC, OTHER_ID);
        for (int i = 2; i < A03TestMessages.APPROVED_TOPICS.size(); i++) {
            fake.putExisting(A03TestMessages.APPROVED_TOPICS.get(i), new Uuid(100L, i));
        }
        return fake;
    }

    private static void recordAllCredentials(A03KafkaTopicOwnership ownership,
                                             FakeAdmin fake) {
        for (String topic : A03TestMessages.APPROVED_TOPICS) {
            ownership.recordCreated(topic, fake.topics.get(topic).id.toString());
        }
    }

    private static String validCredentialText(String topic, Uuid topicId, String runId) {
        return "version=" + A03KafkaTopicOwnership.FORMAT_VERSION + "\n"
                + "clusterId=" + A03TestMessages.APPROVED_CLUSTER_ID + "\n"
                + "topic=" + topic + "\n"
                + "topicId=" + topicId + "\n"
                + "runId=" + runId + "\n"
                + "createdAt=2026-12-22T00:00:00Z\n";
    }

    private static void restoreProperty(String key, String value) {
        if (value == null) {
            System.clearProperty(key);
        } else {
            System.setProperty(key, value);
        }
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
        private final List<List<Uuid>> deleteByIdCalls = new ArrayList<>();
        private final Admin mock = mock(Admin.class);
        private String clusterId = A03TestMessages.APPROVED_CLUSTER_ID;
        private int brokerCount = 1;
        private boolean zeroUuidOnCreate;
        private boolean missingTopicIdAccessor;
        private boolean nullTopicIdOnCreate;
        private boolean unreadableTopicId;
        private boolean failedTopicIdFuture;
        private String postCreateReplaceTopic;
        private Uuid postCreateReplacementId;
        private boolean unsupportedDeleteById;
        private boolean unsupportedDeleteByIdFuture;
        private Runnable beforeDeleteById;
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
                Map<String, Uuid> responseIds = new LinkedHashMap<>();
                for (NewTopic newTopic : requested) {
                    Uuid id = zeroUuidOnCreate
                            ? Uuid.ZERO_UUID : new Uuid(1L, ++uuidCounter);
                    Uuid describedId = newTopic.name().equals(postCreateReplaceTopic)
                            && postCreateReplacementId != null
                            ? postCreateReplacementId : id;
                    topics.put(newTopic.name(), new TopicState(newTopic.name(), describedId));
                    values.put(newTopic.name(), KafkaFuture.completedFuture(null));
                    responseIds.put(newTopic.name(),
                            nullTopicIdOnCreate ? null : id);
                }
                CreateTopicsResult result = mock(CreateTopicsResult.class);
                when(result.values()).thenReturn(values);
                when(result.topicId(any())).thenAnswer(topicIdInvocation -> {
                    String name = topicIdInvocation.getArgument(0);
                    if (missingTopicIdAccessor) {
                        return null;
                    }
                    if (unreadableTopicId) {
                        throw new IllegalStateException("topicId unreadable");
                    }
                    if (failedTopicIdFuture) {
                        return FakeAdmin.<Uuid>failedFuture(
                                new UnsupportedVersionException("topic id unsupported"));
                    }
                    return KafkaFuture.completedFuture(responseIds.get(name));
                });
                return result;
            });
            when(mock.deleteTopics(anyCollection())).thenAnswer(invocation -> {
                Collection<String> names = invocation.getArgument(0);
                deleteCalls.add(new ArrayList<>(names));
                throw new AssertionError(
                        "deleteTopics by name is forbidden: " + names);
            });
            when(mock.deleteTopics(any(TopicCollection.class))).thenAnswer(invocation -> {
                TopicCollection collection = invocation.getArgument(0);
                if (!(collection instanceof TopicCollection.TopicIdCollection)) {
                    throw new AssertionError(
                            "deleteTopics must bind verified TopicIdCollection");
                }
                List<Uuid> requested = new ArrayList<>(
                        ((TopicCollection.TopicIdCollection) collection).topicIds());
                deleteByIdCalls.add(requested);
                if (beforeDeleteById != null) {
                    beforeDeleteById.run();
                }
                if (unsupportedDeleteById) {
                    throw new UnsupportedVersionException("delete by topic id unsupported");
                }
                Map<Uuid, KafkaFuture<Void>> values = new LinkedHashMap<>();
                for (Uuid id : requested) {
                    if (unsupportedDeleteByIdFuture) {
                        values.put(id, failedFuture(new UnsupportedVersionException(
                                "delete by topic id unsupported on server")));
                        continue;
                    }
                    String matchedName = null;
                    for (Map.Entry<String, TopicState> entry : topics.entrySet()) {
                        if (entry.getValue().id.equals(id)) {
                            matchedName = entry.getKey();
                            break;
                        }
                    }
                    if (matchedName == null) {
                        values.put(id, failedFuture(new UnknownTopicOrPartitionException(
                                "no topic with topicId " + id)));
                    } else {
                        topics.remove(matchedName);
                        values.put(id, KafkaFuture.completedFuture(null));
                    }
                }
                DeleteTopicsResult result = mock(DeleteTopicsResult.class);
                when(result.topicIdValues()).thenReturn(values);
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
                return failedFuture(new UnknownTopicOrPartitionException("missing"));
            }
            Node node = new Node(1, "localhost", 9092);
            TopicPartitionInfo partition = new TopicPartitionInfo(0, node,
                    Collections.singletonList(node), Collections.singletonList(node));
            TopicDescription description = new TopicDescription(name, false,
                    Collections.singletonList(partition), Collections.emptySet(), state.id);
            return KafkaFuture.completedFuture(description);
        }

        private static <T> KafkaFuture<T> failedFuture(Throwable cause) {
            KafkaFuture<T> failed = mock(KafkaFuture.class);
            try {
                when(failed.get(anyLong(), any(TimeUnit.class)))
                        .thenThrow(new ExecutionException(cause));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return failed;
        }
    }
}
