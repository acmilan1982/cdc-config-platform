package com.bsoft.cdcconfig.largescreen.stats.kafka;

import com.bsoft.cdcconfig.largescreen.stats.kafka.consumer.DefaultKafkaConsumerFactory;
import com.bsoft.cdcconfig.largescreen.stats.kafka.consumer.KafkaConsumerFactory;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.ConsumerRecords;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.TopicPartition;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 包装生产 DefaultKafkaConsumerFactory，返回真实 KafkaConsumer 的动态代理；
 * 记录 assign/seek/beginningOffsets/endOffsets/poll/close 顺序与每次 poll 的真实切片，
 * 并断言无 group.id、无自动提交、禁用自动建 Topic。
 */
public class A03CountingConsumerFactory implements KafkaConsumerFactory {

    private final DefaultKafkaConsumerFactory delegate = new DefaultKafkaConsumerFactory();
    private final String label;
    private final List<Session> sessions = Collections.synchronizedList(new ArrayList<>());

    public A03CountingConsumerFactory(String label) {
        if (label == null || label.trim().isEmpty()) {
            throw new IllegalArgumentException("label is blank");
        }
        this.label = label;
    }

    @Override
    public Consumer<String, String> create(Map<String, Object> configs) {
        if (configs == null) {
            throw new IllegalArgumentException("configs is null");
        }
        SanitizedConfig sanitized = validateAndSanitize(configs);
        Map<String, Object> copy = new HashMap<>(configs);
        Consumer<String, String> real = delegate.create(copy);
        Session session = new Session(label, sanitized);
        sessions.add(session);
        @SuppressWarnings("unchecked")
        Consumer<String, String> proxy = (Consumer<String, String>) Proxy.newProxyInstance(
                Consumer.class.getClassLoader(),
                new Class<?>[]{Consumer.class},
                new CountingHandler(session, real));
        return proxy;
    }

    private SanitizedConfig validateAndSanitize(Map<String, Object> configs) {
        if (configs.containsKey(ConsumerConfig.GROUP_ID_CONFIG)) {
            throw new AssertionError("Test consumer must not configure group.id");
        }
        Object bootstrap = configs.get("bootstrap.servers");
        if (!(bootstrap instanceof String)
                || !A03TestMessages.APPROVED_BOOTSTRAP.equals(((String) bootstrap).trim())) {
            throw new AssertionError("Unexpected bootstrap.servers for test consumer");
        }
        Object security = configs.get("security.protocol");
        if (!"SASL_PLAINTEXT".equals(security)) {
            throw new AssertionError("Unexpected security.protocol for test consumer");
        }
        Object mechanism = configs.get("sasl.mechanism");
        if (!"PLAIN".equals(mechanism)) {
            throw new AssertionError("Unexpected sasl.mechanism for test consumer");
        }
        Object autoCommit = configs.get(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG);
        if (!Boolean.FALSE.equals(autoCommit)) {
            throw new AssertionError("Test consumer must disable enable.auto.commit");
        }
        Object reset = configs.get(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG);
        if (!"none".equals(reset)) {
            throw new AssertionError("Test consumer must set auto.offset.reset=none");
        }
        Object allowAutoCreate = configs.get(ConsumerConfig.ALLOW_AUTO_CREATE_TOPICS_CONFIG);
        if (!Boolean.FALSE.equals(allowAutoCreate)) {
            throw new AssertionError("Test consumer must set allow.auto.create.topics=false");
        }
        Object maxPoll = configs.get(ConsumerConfig.MAX_POLL_RECORDS_CONFIG);
        if (!(maxPoll instanceof Number) || ((Number) maxPoll).intValue() <= 0) {
            throw new AssertionError("Test consumer must configure a positive max.poll.records");
        }
        Object clientId = configs.get(ConsumerConfig.CLIENT_ID_CONFIG);
        if (!(clientId instanceof String)
                || ((String) clientId).trim().isEmpty()
                || !((String) clientId).contains("A03TR01")) {
            throw new AssertionError("Test consumer client.id must contain A03TR01");
        }
        return new SanitizedConfig(
                ((String) clientId).trim(),
                ((String) bootstrap).trim(),
                (String) security,
                (String) mechanism,
                true,
                Boolean.FALSE,
                "none",
                Boolean.FALSE,
                ((Number) maxPoll).intValue());
    }

    public List<Session> getSessions() {
        synchronized (sessions) {
            return Collections.unmodifiableList(new ArrayList<>(sessions));
        }
    }

    public Session lastSession() {
        synchronized (sessions) {
            if (sessions.isEmpty()) {
                throw new IllegalStateException("No consumer session created yet");
            }
            return sessions.get(sessions.size() - 1);
        }
    }

    public int getSessionCount() {
        return sessions.size();
    }

    public static final class SanitizedConfig {
        private final String clientId;
        private final String bootstrapServers;
        private final String securityProtocol;
        private final String saslMechanism;
        private final boolean groupIdAbsent;
        private final boolean enableAutoCommit;
        private final String autoOffsetReset;
        private final boolean allowAutoCreateTopics;
        private final int maxPollRecords;

        private SanitizedConfig(String clientId,
                                String bootstrapServers,
                                String securityProtocol,
                                String saslMechanism,
                                boolean groupIdAbsent,
                                boolean enableAutoCommit,
                                String autoOffsetReset,
                                boolean allowAutoCreateTopics,
                                int maxPollRecords) {
            this.clientId = clientId;
            this.bootstrapServers = bootstrapServers;
            this.securityProtocol = securityProtocol;
            this.saslMechanism = saslMechanism;
            this.groupIdAbsent = groupIdAbsent;
            this.enableAutoCommit = enableAutoCommit;
            this.autoOffsetReset = autoOffsetReset;
            this.allowAutoCreateTopics = allowAutoCreateTopics;
            this.maxPollRecords = maxPollRecords;
        }

        public String getClientId() { return clientId; }

        public String getBootstrapServers() { return bootstrapServers; }

        public String getSecurityProtocol() { return securityProtocol; }

        public String getSaslMechanism() { return saslMechanism; }

        public boolean isGroupIdAbsent() { return groupIdAbsent; }

        public boolean isEnableAutoCommit() { return enableAutoCommit; }

        public String getAutoOffsetReset() { return autoOffsetReset; }

        public boolean isAllowAutoCreateTopics() { return allowAutoCreateTopics; }

        public int getMaxPollRecords() { return maxPollRecords; }

        @Override
        public String toString() {
            return "SanitizedConfig{clientId='" + clientId + "', bootstrapServers='"
                    + bootstrapServers + "', securityProtocol='" + securityProtocol
                    + "', saslMechanism='" + saslMechanism + "', groupIdAbsent=" + groupIdAbsent
                    + ", enableAutoCommit=" + enableAutoCommit + ", autoOffsetReset='"
                    + autoOffsetReset + "', allowAutoCreateTopics=" + allowAutoCreateTopics
                    + ", maxPollRecords=" + maxPollRecords + "}";
        }
    }

    public static final class PollRecord {
        private final String topic;
        private final int partition;
        private final long offset;
        private final String value;
        private final long timestamp;

        private PollRecord(String topic, int partition, long offset, String value, long timestamp) {
            this.topic = topic;
            this.partition = partition;
            this.offset = offset;
            this.value = value;
            this.timestamp = timestamp;
        }

        public String getTopic() { return topic; }

        public int getPartition() { return partition; }

        public long getOffset() { return offset; }

        public String getValue() { return value; }

        public long getTimestamp() { return timestamp; }

        @Override
        public String toString() {
            return "PollRecord{topic='" + topic + "', partition=" + partition
                    + ", offset=" + offset + ", valueLength="
                    + (value == null ? 0 : value.length()) + "}";
        }
    }

    public static final class PollEvent {
        private final List<PollRecord> records;

        private PollEvent(List<PollRecord> records) {
            this.records = Collections.unmodifiableList(new ArrayList<>(records));
        }

        public List<PollRecord> getRecords() { return records; }

        public int size() { return records.size(); }

        public boolean isEmpty() { return records.isEmpty(); }

        public List<Long> getOffsets() {
            List<Long> offsets = new ArrayList<>();
            for (PollRecord record : records) {
                offsets.add(record.getOffset());
            }
            return offsets;
        }

        public List<String> getValues() {
            List<String> values = new ArrayList<>();
            for (PollRecord record : records) {
                values.add(record.getValue());
            }
            return values;
        }

        @Override
        public String toString() {
            return "PollEvent{records=" + records + "}";
        }
    }

    public static final class SeekRecord {
        private final TopicPartition topicPartition;
        private final long offset;

        private SeekRecord(TopicPartition topicPartition, long offset) {
            this.topicPartition = topicPartition;
            this.offset = offset;
        }

        public String getTopic() { return topicPartition.topic(); }

        public int getPartition() { return topicPartition.partition(); }

        public long getOffset() { return offset; }

        @Override
        public String toString() {
            return "SeekRecord{topic='" + topicPartition.topic() + "', partition="
                    + topicPartition.partition() + ", offset=" + offset + "}";
        }
    }

    public static final class Session {
        private final String label;
        private final SanitizedConfig config;
        private final List<String> operations = new ArrayList<>();
        private final List<PollEvent> polls = new ArrayList<>();
        private final List<SeekRecord> seeks = new ArrayList<>();
        private final List<TopicPartition> assigned = new ArrayList<>();
        private final Map<TopicPartition, Long> beginningOffsets = new LinkedHashMap<>();
        private final Map<TopicPartition, Long> endOffsets = new LinkedHashMap<>();
        private boolean closed;

        private Session(String label, SanitizedConfig config) {
            this.label = label;
            this.config = config;
        }

        public String getLabel() { return label; }

        public SanitizedConfig getConfig() { return config; }

        public synchronized List<String> getOperations() {
            return Collections.unmodifiableList(new ArrayList<>(operations));
        }

        public synchronized List<PollEvent> getPolls() {
            return Collections.unmodifiableList(new ArrayList<>(polls));
        }

        public synchronized PollEvent lastPoll() {
            if (polls.isEmpty()) {
                throw new IllegalStateException("No poll recorded for session " + label);
            }
            return polls.get(polls.size() - 1);
        }

        public synchronized int pollCount() {
            return polls.size();
        }

        public synchronized List<SeekRecord> getSeeks() {
            return Collections.unmodifiableList(new ArrayList<>(seeks));
        }

        public synchronized List<TopicPartition> getAssigned() {
            return Collections.unmodifiableList(new ArrayList<>(assigned));
        }

        public synchronized Map<TopicPartition, Long> getBeginningOffsets() {
            return Collections.unmodifiableMap(new LinkedHashMap<>(beginningOffsets));
        }

        public synchronized Map<TopicPartition, Long> getEndOffsets() {
            return Collections.unmodifiableMap(new LinkedHashMap<>(endOffsets));
        }

        public synchronized boolean isClosed() { return closed; }

        synchronized void recordOperation(String operation) {
            operations.add(operation);
        }

        synchronized void recordAssign(Collection<TopicPartition> partitions) {
            assigned.clear();
            if (partitions != null) {
                assigned.addAll(partitions);
            }
            operations.add("assign:" + partitions);
        }

        synchronized void recordSeek(TopicPartition partition, long offset) {
            seeks.add(new SeekRecord(partition, offset));
            operations.add("seek:" + partition + "@" + offset);
        }

        synchronized void recordOffsets(String kind, Map<TopicPartition, Long> offsets) {
            Map<TopicPartition, Long> target = "beginningOffsets".equals(kind)
                    ? beginningOffsets : endOffsets;
            target.clear();
            if (offsets != null) {
                target.putAll(offsets);
            }
            operations.add(kind + ":" + offsets);
        }

        synchronized void recordPoll(ConsumerRecords<String, String> fetched) {
            List<PollRecord> records = new ArrayList<>();
            if (fetched != null) {
                for (ConsumerRecord<String, String> record : fetched) {
                    records.add(new PollRecord(record.topic(), record.partition(),
                            record.offset(), record.value(), record.timestamp()));
                }
            }
            PollEvent event = new PollEvent(records);
            polls.add(event);
            operations.add("poll:records=" + event.size() + ",offsets=" + event.getOffsets());
        }

        synchronized void recordClosed() {
            closed = true;
            operations.add("close");
        }
    }

    private static final class CountingHandler implements InvocationHandler {
        private final Session session;
        private final Consumer<String, String> delegate;

        private CountingHandler(Session session, Consumer<String, String> delegate) {
            this.session = session;
            this.delegate = delegate;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            String name = method.getName();
            if (method.getDeclaringClass() == Object.class) {
                if ("equals".equals(name)) {
                    return proxy == (args == null ? null : args[0]);
                }
                if ("hashCode".equals(name)) {
                    return System.identityHashCode(proxy);
                }
                if ("toString".equals(name)) {
                    return "A03CountingConsumer[" + session.getLabel() + "]";
                }
                return invokeDelegate(method, args);
            }
            if ("commitSync".equals(name) || "commitAsync".equals(name)) {
                session.recordOperation("forbidden:" + name);
                throw new AssertionError("Test consumer must not call " + name);
            }
            if ("subscribe".equals(name) || "unsubscribe".equals(name)) {
                session.recordOperation("forbidden:" + name);
                throw new AssertionError("Test consumer must not call " + name);
            }
            if ("assign".equals(name)) {
                @SuppressWarnings("unchecked")
                Collection<TopicPartition> partitions =
                        (Collection<TopicPartition>) (args == null ? null : args[0]);
                Object result = invokeDelegate(method, args);
                session.recordAssign(partitions);
                return result;
            }
            if ("seek".equals(name)) {
                TopicPartition partition = (TopicPartition) args[0];
                long offset = ((Number) args[1]).longValue();
                Object result = invokeDelegate(method, args);
                session.recordSeek(partition, offset);
                return result;
            }
            if ("beginningOffsets".equals(name) || "endOffsets".equals(name)) {
                Object result = invokeDelegate(method, args);
                if (result instanceof Map) {
                    Map<?, ?> raw = (Map<?, ?>) result;
                    Map<TopicPartition, Long> offsets = new LinkedHashMap<>();
                    for (Map.Entry<?, ?> entry : raw.entrySet()) {
                        if (entry.getKey() instanceof TopicPartition && entry.getValue() != null) {
                            offsets.put((TopicPartition) entry.getKey(),
                                    ((Number) entry.getValue()).longValue());
                        }
                    }
                    session.recordOffsets(name, offsets);
                }
                return result;
            }
            if ("poll".equals(name)) {
                Object result = invokeDelegate(method, args);
                @SuppressWarnings("unchecked")
                ConsumerRecords<String, String> records =
                        (ConsumerRecords<String, String>) result;
                session.recordPoll(records);
                return result;
            }
            if ("close".equals(name)) {
                Object result = invokeDelegate(method, args);
                session.recordClosed();
                return result;
            }
            return invokeDelegate(method, args);
        }

        private Object invokeDelegate(Method method, Object[] args) throws Throwable {
            try {
                return method.invoke(delegate, args);
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        }
    }
}
