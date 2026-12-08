package com.bsoft.cdcconfig.largescreen.stats.kafka.message;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class KafkaLogMessageParserTest {

    private final KafkaLogMessageParser parser = new KafkaLogMessageParser(new ObjectMapper());

    @Test
    void parsesCamelCaseFields() throws Exception {
        ParsedKafkaLog log = parser.parse("{"
                + "\"resultCode\":0,"
                + "\"targetTime\":\"2026-01-02 03:04:05\","
                + "\"insertTime\":\"2026-01-02 03:04:06\","
                + "\"sourceDataSourceId\":\"DS1\","
                + "\"targetDataSourceId\":\"TD1\"}");
        assertEquals(0, log.getResultCode());
        assertEquals(LocalDateTime.of(2026, 1, 2, 3, 4, 5), log.getTargetTime());
        assertEquals(LocalDateTime.of(2026, 1, 2, 3, 4, 6), log.getInsertTime());
        assertEquals("DS1", log.getSourceDataSourceId());
        assertEquals("TD1", log.getTargetDataSourceId());
    }

    @Test
    void parsesUpperSnakeCaseAliases() throws Exception {
        ParsedKafkaLog log = parser.parse("{"
                + "\"RESULT_CODE\":1,"
                + "\"TARGET_TIME\":\"2026-01-02T03:04:05\","
                + "\"SOURCE_DATA_SOURCE_ID\":\" DS1 \","
                + "\"TARGET_DATA_SOURCE_ID\":null}");
        assertEquals(1, log.getResultCode());
        assertEquals(LocalDateTime.of(2026, 1, 2, 3, 4, 5), log.getTargetTime());
        assertNull(log.getInsertTime());
        assertEquals("DS1", log.getSourceDataSourceId());
        assertNull(log.getTargetDataSourceId());
    }

    @Test
    void acceptsTextResultCode() throws Exception {
        assertEquals(0, parser.parse("{\"resultCode\":\"0\"}").getResultCode());
        assertEquals(1, parser.parse("{\"resultCode\":\" 1 \"}").getResultCode());
    }

    @Test
    void parsesFractionalSpaceTime() throws Exception {
        ParsedKafkaLog log = parser.parse("{\"resultCode\":0,\"targetTime\":\"2026-01-02 03:04:05.123\"}");
        assertEquals(LocalDateTime.of(2026, 1, 2, 3, 4, 5, 123_000_000), log.getTargetTime());
    }

    @Test
    void parsesEpochSecondsAndMillisAsShanghaiLocal() throws Exception {
        // 2026-01-02 03:04:05 Asia/Shanghai == 2026-01-01T19:04:05Z
        long epochSeconds = 1767294245L;
        ParsedKafkaLog log = parser.parse("{\"resultCode\":0,\"targetTime\":" + epochSeconds + "}");
        assertEquals(LocalDateTime.of(2026, 1, 2, 3, 4, 5), log.getTargetTime());

        ParsedKafkaLog fromMillis = parser.parse(
                "{\"resultCode\":0,\"targetTime\":" + (epochSeconds * 1000L) + "}");
        assertEquals(LocalDateTime.of(2026, 1, 2, 3, 4, 5), fromMillis.getTargetTime());
    }

    @Test
    void treatsBlankTimesAsNull() throws Exception {
        ParsedKafkaLog log = parser.parse(
                "{\"resultCode\":0,\"targetTime\":\"  \",\"insertTime\":null}");
        assertNull(log.getTargetTime());
        assertNull(log.getInsertTime());
        assertNull(log.effectiveTime());
    }

    @Test
    void effectiveTimePrefersTargetTime() throws Exception {
        ParsedKafkaLog log = parser.parse(
                "{\"resultCode\":0,\"targetTime\":\"2026-01-02 03:04:05\","
                        + "\"insertTime\":\"2026-01-02 09:09:09\"}");
        assertEquals(LocalDateTime.of(2026, 1, 2, 3, 4, 5), log.effectiveTime());
    }

    @Test
    void rejectsEmptyMessage() {
        assertThrows(BadKafkaMessageException.class, () -> parser.parse("  "));
        assertThrows(BadKafkaMessageException.class, () -> parser.parse(null));
    }

    @Test
    void rejectsInvalidJson() {
        assertThrows(BadKafkaMessageException.class, () -> parser.parse("not-json"));
    }

    @Test
    void rejectsNonObjectJson() {
        assertThrows(BadKafkaMessageException.class, () -> parser.parse("[1,2,3]"));
    }

    @Test
    void rejectsMissingResultCode() {
        assertThrows(BadKafkaMessageException.class,
                () -> parser.parse("{\"targetTime\":\"2026-01-02 03:04:05\"}"));
    }

    @Test
    void rejectsUnclassifiableResultCode() {
        assertThrows(BadKafkaMessageException.class, () -> parser.parse("{\"resultCode\":2}"));
        assertThrows(BadKafkaMessageException.class, () -> parser.parse("{\"resultCode\":\"OK\"}"));
    }

    @Test
    void rejectsIntegralResultCodeWhoseTruncationWouldBeZeroOrOne() {
        // 2^32 截断为 0、2^32+1 截断为 1、-2^32 截断为 0；必须按原始整数拒绝。
        assertThrows(BadKafkaMessageException.class,
                () -> parser.parse("{\"resultCode\":4294967296}"));
        assertThrows(BadKafkaMessageException.class,
                () -> parser.parse("{\"resultCode\":4294967297}"));
        assertThrows(BadKafkaMessageException.class,
                () -> parser.parse("{\"resultCode\":-4294967296}"));
        assertThrows(BadKafkaMessageException.class,
                () -> parser.parse("{\"resultCode\":9999999999999}"));
    }

    @Test
    void rejectsInvalidTime() {
        assertThrows(BadKafkaMessageException.class,
                () -> parser.parse("{\"resultCode\":0,\"targetTime\":\"2026/01/02\"}"));
        assertThrows(BadKafkaMessageException.class,
                () -> parser.parse("{\"resultCode\":0,\"targetTime\":true}"));
    }
}
