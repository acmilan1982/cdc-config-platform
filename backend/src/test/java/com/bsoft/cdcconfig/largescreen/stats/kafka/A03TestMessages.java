package com.bsoft.cdcconfig.largescreen.stats.kafka;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 集中定义 LARGE-SCREEN-A03-TRANSACTION-RECOVERY-001 的有限合成消息文本与元数据。
 * 仅测试代码使用；不得包含任何凭据。
 */
public final class A03TestMessages {

    public static final String TOPIC_T01 = "cdc.a03tr01.t01";
    public static final String TOPIC_T02 = "cdc.a03tr01.t02";
    public static final String TOPIC_T03 = "cdc.a03tr01.t03";
    public static final String TOPIC_T04 = "cdc.a03tr01.t04";
    public static final String TOPIC_T05 = "cdc.a03tr01.t05";
    public static final String TOPIC_T06 = "cdc.a03tr01.t06";
    public static final String TOPIC_T07 = "cdc.a03tr01.t07";
    public static final String TOPIC_T08 = "cdc.a03tr01.t08";

    public static final List<String> APPROVED_TOPICS = Collections.unmodifiableList(Arrays.asList(
            TOPIC_T01, TOPIC_T02, TOPIC_T03, TOPIC_T04,
            TOPIC_T05, TOPIC_T06, TOPIC_T07, TOPIC_T08));

    public static final String TASK_T01 = "LSA03TR01_T01";
    public static final String TASK_T02 = "LSA03TR01_T02";
    public static final String TASK_T03 = "LSA03TR01_T03";
    public static final String TASK_T04 = "LSA03TR01_T04";
    public static final String TASK_T05 = "LSA03TR01_T05";
    public static final String TASK_T06 = "LSA03TR01_T06";
    public static final String TASK_T07 = "LSA03TR01_T07";
    public static final String TASK_T08A = "LSA03TR01_T08A";
    public static final String TASK_T08B = "LSA03TR01_T08B";

    public static final String APPROVED_BOOTSTRAP = "10.19.16.111:9092";
    public static final String APPROVED_CLUSTER_ID = "SlUPye50Q9i7z5QndLMe9A";
    public static final String FORBIDDEN_OFFICIAL_TOPIC = "cdc.sync.server.logs.v1";

    public static final DateTimeFormatter TIME_FORMAT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private A03TestMessages() {
    }

    public static boolean isApprovedTopic(String name) {
        return name != null && APPROVED_TOPICS.contains(name);
    }

    public static final class Message {
        private final String topic;
        private final boolean valid;
        private final int resultCode;
        private final LocalDateTime targetTime;
        private final LocalDateTime insertTime;
        private final String sourceDataSourceId;
        private final String targetDataSourceId;
        private final long businessOffset;
        private final String json;

        private Message(String topic,
                        boolean valid,
                        int resultCode,
                        LocalDateTime targetTime,
                        LocalDateTime insertTime,
                        String sourceDataSourceId,
                        String targetDataSourceId,
                        long businessOffset,
                        String json) {
            this.topic = topic;
            this.valid = valid;
            this.resultCode = resultCode;
            this.targetTime = targetTime;
            this.insertTime = insertTime;
            this.sourceDataSourceId = sourceDataSourceId;
            this.targetDataSourceId = targetDataSourceId;
            this.businessOffset = businessOffset;
            this.json = json;
        }

        public String getTopic() { return topic; }

        public boolean isValid() { return valid; }

        public int getResultCode() { return resultCode; }

        public LocalDateTime getTargetTime() { return targetTime; }

        public LocalDateTime getInsertTime() { return insertTime; }

        public String getSourceDataSourceId() { return sourceDataSourceId; }

        public String getTargetDataSourceId() { return targetDataSourceId; }

        public long getBusinessOffset() { return businessOffset; }

        public String getJson() { return json; }

        public LocalDateTime effectiveTime() {
            return targetTime != null ? targetTime : insertTime;
        }

        @Override
        public String toString() {
            return "Message{topic='" + topic + "', valid=" + valid
                    + ", businessOffset=" + businessOffset + "}";
        }
    }

    public static List<Message> t01Messages() {
        return t01Messages(TOPIC_T01);
    }

    public static List<Message> t01Messages(String topic) {
        if (topic == null || topic.trim().isEmpty()) {
            throw new IllegalArgumentException("topic is blank");
        }
        List<Message> list = new ArrayList<>();
        list.add(valid(topic, 0,
                "2026-12-16 09:15:00", null,
                "A03TR01-SRC-A", "A03TR01-TGT-A", 900001L));
        list.add(valid(topic, 1,
                "2026-12-16 10:05:00", null,
                "A03TR01-SRC-A", "A03TR01-TGT-B", 900002L));
        list.add(valid(topic, 0,
                null, "2026-12-16 10:20:00",
                "A03TR01-SRC-B", "A03TR01-TGT-A", 900003L));
        list.add(valid(topic, 1,
                "2026-12-16 11:00:00", null,
                "A03TR01-SRC-B", "A03TR01-TGT-A", 900004L));
        list.add(invalid(topic, 900005L));
        return Collections.unmodifiableList(list);
    }

    public static List<Message> compactMessages(String topic,
                                                long businessOffset1,
                                                long businessOffset2,
                                                long businessOffset3) {
        List<Message> list = new ArrayList<>();
        list.add(valid(topic, 0,
                "2026-12-17 09:10:00", null,
                "A03TR01-SRC-F", "A03TR01-TGT-F", businessOffset1));
        list.add(valid(topic, 1,
                "2026-12-17 09:25:00", null,
                "A03TR01-SRC-F", "A03TR01-TGT-F", businessOffset2));
        list.add(invalid(topic, businessOffset3));
        return Collections.unmodifiableList(list);
    }

    public static Message fuMessage(String topic, long businessOffset) {
        return valid(topic, 0,
                "2026-12-17 11:05:00", null,
                "A03TR01-SRC-FU", "A03TR01-TGT-FU", businessOffset);
    }

    private static Message valid(String topic,
                                 int resultCode,
                                 String targetTime,
                                 String insertTime,
                                 String source,
                                 String target,
                                 long businessOffset) {
        StringBuilder json = new StringBuilder();
        json.append("{\"resultCode\":").append(resultCode);
        if (targetTime != null) {
            json.append(",\"targetTime\":\"").append(targetTime).append("\"");
        }
        if (insertTime != null) {
            json.append(",\"insertTime\":\"").append(insertTime).append("\"");
        }
        json.append(",\"sourceDataSourceId\":\"").append(source).append("\"");
        json.append(",\"targetDataSourceId\":\"").append(target).append("\"");
        json.append(",\"businessOffset\":").append(businessOffset).append("}");
        return new Message(topic,
                true,
                resultCode,
                targetTime != null ? LocalDateTime.parse(targetTime, TIME_FORMAT) : null,
                insertTime != null ? LocalDateTime.parse(insertTime, TIME_FORMAT) : null,
                source,
                target,
                businessOffset,
                json.toString());
    }

    private static Message invalid(String topic, long businessOffset) {
        String json = "{\"businessOffset\":" + businessOffset
                + ",\"note\":\"A03TR01 invalid missing resultCode\"}";
        return new Message(topic, false, -1, null, null, null, null, businessOffset, json);
    }
}
