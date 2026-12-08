package com.bsoft.cdcconfig.largescreen.stats.kafka.message;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeFormatterBuilder;
import java.time.temporal.ChronoField;
import java.util.Arrays;
import java.util.List;

/**
 * 同步日志 JSON 解析器。
 * 兼容 camelCase 与数据库同名的 UPPER_SNAKE_CASE 字段。
 */
@Component
public class KafkaLogMessageParser {

    private static final ZoneId ZONE_SHANGHAI = ZoneId.of("Asia/Shanghai");

    private static final List<String> RESULT_CODE_FIELDS =
            Arrays.asList("resultCode", "RESULT_CODE");
    private static final List<String> TARGET_TIME_FIELDS =
            Arrays.asList("targetTime", "TARGET_TIME");
    private static final List<String> INSERT_TIME_FIELDS =
            Arrays.asList("insertTime", "INSERT_TIME");
    private static final List<String> SOURCE_ID_FIELDS =
            Arrays.asList("sourceDataSourceId", "SOURCE_DATA_SOURCE_ID");
    private static final List<String> TARGET_ID_FIELDS =
            Arrays.asList("targetDataSourceId", "TARGET_DATA_SOURCE_ID");

    private static final DateTimeFormatter SPACE_FORMAT = new DateTimeFormatterBuilder()
            .appendPattern("yyyy-MM-dd HH:mm:ss")
            .optionalStart()
            .appendFraction(ChronoField.NANO_OF_SECOND, 0, 9, true)
            .optionalEnd()
            .toFormatter();

    private final ObjectMapper objectMapper;

    public KafkaLogMessageParser(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public ParsedKafkaLog parse(String value) throws BadKafkaMessageException {
        if (value == null || value.trim().isEmpty()) {
            throw new BadKafkaMessageException("消息体为空");
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(value);
        } catch (Exception e) {
            throw new BadKafkaMessageException("JSON 无法解析");
        }
        if (root == null || !root.isObject()) {
            throw new BadKafkaMessageException("消息体不是 JSON 对象");
        }

        int resultCode = parseResultCode(firstPresent(root, RESULT_CODE_FIELDS));
        LocalDateTime targetTime = parseTime(firstPresent(root, TARGET_TIME_FIELDS), "targetTime");
        LocalDateTime insertTime = parseTime(firstPresent(root, INSERT_TIME_FIELDS), "insertTime");

        return new ParsedKafkaLog(resultCode, targetTime, insertTime,
                textOrNull(firstPresent(root, SOURCE_ID_FIELDS)),
                textOrNull(firstPresent(root, TARGET_ID_FIELDS)));
    }

    private int parseResultCode(JsonNode node) throws BadKafkaMessageException {
        if (node == null || node.isNull()) {
            throw new BadKafkaMessageException("缺少 resultCode");
        }
        if (node.isIntegralNumber()) {
            // 必须按原始整数判定：超出 int 范围时 intValue() 会截断，
            // 例如 2^32 截断为 0、2^32+1 截断为 1，不能误判为成功/失败。
            if (node.canConvertToInt()) {
                int code = node.intValue();
                if (code == 0 || code == 1) {
                    return code;
                }
            }
        } else if (node.isTextual()) {
            String text = node.asText().trim();
            if ("0".equals(text) || "1".equals(text)) {
                return Integer.parseInt(text);
            }
        }
        throw new BadKafkaMessageException("无法分类的 resultCode");
    }

    private LocalDateTime parseTime(JsonNode node, String fieldName)
            throws BadKafkaMessageException {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isIntegralNumber()) {
            long epoch = node.longValue();
            long millis = Math.abs(epoch) >= 100000000000L ? epoch : epoch * 1000L;
            return LocalDateTime.ofInstant(Instant.ofEpochMilli(millis), ZONE_SHANGHAI);
        }
        if (!node.isTextual()) {
            throw new BadKafkaMessageException(fieldName + " 不是有效时间");
        }
        String text = node.asText().trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return LocalDateTime.parse(text, SPACE_FORMAT);
        } catch (Exception ignored) {
            // try ISO-8601 (T separator, optional fractional seconds)
        }
        try {
            return LocalDateTime.parse(text, DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        } catch (Exception e) {
            throw new BadKafkaMessageException(fieldName + " 时间格式无法解析");
        }
    }

    private JsonNode firstPresent(JsonNode root, List<String> names) {
        for (String name : names) {
            JsonNode node = root.get(name);
            if (node != null) {
                return node;
            }
        }
        return null;
    }

    private String textOrNull(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        String text = node.asText();
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
