package com.bsoft.cdcconfig.monitor.zookeeper.support;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;

/**
 * 平台展示与事件时间统一使用 Asia/Shanghai，格式 yyyy-MM-dd HH:mm:ss。
 */
public final class MonitorTime {

    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    public static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    public static final DateTimeFormatter STRICT_FORMATTER =
            DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss").withResolverStyle(ResolverStyle.STRICT);

    private MonitorTime() {
    }

    public static LocalDateTime now() {
        return LocalDateTime.now(ZONE);
    }

    public static String format(LocalDateTime time) {
        return time == null ? null : time.format(FORMATTER);
    }

    public static String maskId(String id) {
        if (id == null) {
            return "***";
        }
        String value = id.trim();
        if (value.length() <= 2) {
            return "***";
        }
        return value.substring(0, 2) + "***";
    }
}
